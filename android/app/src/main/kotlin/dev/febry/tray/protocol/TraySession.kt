package dev.febry.tray.protocol

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import javax.crypto.SecretKey

sealed interface SendResult {
    data object Ok : SendResult
    data class Failed(val reason: FailureReason, val detail: String? = null) : SendResult
}

sealed interface PullResult {
    data class Text(val text: String) : PullResult
    data class Image(val bytes: ByteArray, val mime: String) : PullResult
    data object Empty : PullResult
    data class Failed(val reason: FailureReason, val detail: String? = null) : PullResult
}

/**
 * Called before every blocking read. The Android transport uses it to enforce both
 * the 10-second idle timeout and the 60-second whole-connection budget.
 */
fun interface ReadClock {
    fun beforeRead()
}

object NoReadClock : ReadClock {
    override fun beforeRead() = Unit
}

/**
 * One request/response exchange over an already-connected byte stream.
 *
 * This class deliberately has no Android imports: the socket setup and timeout
 * policy live in the app, while the framing/crypto path stays unit-testable.
 */
class TraySession(private val readClock: ReadClock = NoReadClock) {

    fun exchange(
        input: InputStream,
        output: OutputStream,
        pairingId: ByteArray,
        key: SecretKey,
        type: String,
        mime: String,
        payload: ByteArray,
        nonceSource: () -> ByteArray = Randoms::nonce,
        ivSource: () -> ByteArray = Randoms::iv,
    ): SendResult {
        var c2sKey: ByteArray? = null
        var s2cKey: ByteArray? = null
        try {
            val greeting = ByteArray(Protocol.GREETING_BYTES)
            try {
                readFully(input, greeting)
            } catch (_: EOFException) {
                return SendResult.Failed(FailureReason.MAC_NOT_FOUND, "greeting_eof")
            }
            val magic = greeting.copyOfRange(0, Protocol.MAGIC_SIZE)
            if (!magic.contentEquals(Protocol.MAGIC)) {
                return SendResult.Failed(FailureReason.INVALID_RESPONSE, "greeting_magic")
            }
            val serverNonce = greeting.copyOfRange(Protocol.MAGIC_SIZE, Protocol.GREETING_BYTES)

            val clientNonce = nonceSource()
            val iv = ivSource()
            if (clientNonce.size != Protocol.NONCE_BYTES || iv.size != Protocol.IV_BYTES) {
                return SendResult.Failed(FailureReason.INVALID_RESPONSE, "random_size")
            }

            val c2s = Kdf.c2sKey(key, serverNonce, clientNonce)
            val s2c = Kdf.s2cKey(key, serverNonce, clientNonce)
            c2sKey = c2s
            s2cKey = s2c

            val sealed = RequestCodec.seal(
                c2sKey = c2s,
                pairingId = pairingId,
                serverNonce = serverNonce,
                clientNonce = clientNonce,
                iv = iv,
                type = type,
                mime = mime,
                payload = payload,
            )
            val wire = sealed.wireBytes()
            try {
                output.write(wire)
                output.flush()
            } finally {
                wire.fill(0)
            }

            val responsePrefix = ByteArray(4)
            try {
                readFully(input, responsePrefix)
            } catch (_: EOFException) {
                // The Mac closes without a response for unknown pairing IDs, wrong
                // keys and every authentication/tamper failure.
                return SendResult.Failed(FailureReason.REJECTED, "response_eof")
            }
            val responseLen = try {
                RequestCodec.readUInt32(responsePrefix, 0)
            } catch (_: ProtocolException) {
                return SendResult.Failed(FailureReason.INVALID_RESPONSE, "response_length")
            }
            try {
                ResponseCodec.validateCtLen(responseLen)
            } catch (e: ProtocolException) {
                return SendResult.Failed(e.reason, "response_length")
            }

            val responsePrefix16 = ByteArray(Protocol.RESPONSE_PREFIX_BYTES)
            responsePrefix.copyInto(responsePrefix16, 0)
            val responseIv = ByteArray(Protocol.IV_BYTES)
            readFully(input, responseIv)
            responseIv.copyInto(responsePrefix16, 4)
            val ciphertext = ByteArray(responseLen)
            readFully(input, ciphertext)

            return when (val response = ResponseCodec.open(s2c, serverNonce, clientNonce, responsePrefix16, ciphertext)) {
                ResponseMessage.Ok -> SendResult.Ok
                is ResponseMessage.Error -> SendResult.Failed(response.reason, "mac_error")
            }
        } catch (e: SocketTimeoutException) {
            return SendResult.Failed(FailureReason.TIMEOUT, "socket_timeout")
        } catch (e: EOFException) {
            return SendResult.Failed(FailureReason.REJECTED, "truncated")
        } catch (e: SecurityException) {
            return SendResult.Failed(FailureReason.PERMISSION_DENIED, "security")
        } catch (e: ProtocolException) {
            return SendResult.Failed(e.reason, e.message)
        } catch (e: IOException) {
            return SendResult.Failed(FailureReason.MAC_NOT_FOUND, "io")
        } catch (e: IllegalArgumentException) {
            return SendResult.Failed(FailureReason.REJECTED, "argument")
        } finally {
            c2sKey?.fill(0)
            s2cKey?.fill(0)
        }
    }

    fun pull(
        input: InputStream,
        output: OutputStream,
        pairingId: ByteArray,
        key: SecretKey,
        nonceSource: () -> ByteArray = Randoms::nonce,
        ivSource: () -> ByteArray = Randoms::iv,
    ): PullResult {
        var c2sKey: ByteArray? = null
        var s2cKey: ByteArray? = null
        try {
            val greeting = ByteArray(Protocol.GREETING_BYTES)
            try {
                readFully(input, greeting)
            } catch (_: EOFException) {
                return PullResult.Failed(FailureReason.MAC_NOT_FOUND, "greeting_eof")
            }
            val magic = greeting.copyOfRange(0, Protocol.MAGIC_SIZE)
            if (!magic.contentEquals(Protocol.MAGIC)) {
                return PullResult.Failed(FailureReason.INVALID_RESPONSE, "greeting_magic")
            }
            val serverNonce = greeting.copyOfRange(Protocol.MAGIC_SIZE, Protocol.GREETING_BYTES)

            val clientNonce = nonceSource()
            val iv = ivSource()
            if (clientNonce.size != Protocol.NONCE_BYTES || iv.size != Protocol.IV_BYTES) {
                return PullResult.Failed(FailureReason.INVALID_RESPONSE, "random_size")
            }

            val c2s = Kdf.c2sKey(key, serverNonce, clientNonce)
            val s2c = Kdf.s2cKey(key, serverNonce, clientNonce)
            c2sKey = c2s
            s2cKey = s2c

            val sealed = RequestCodec.seal(
                c2sKey = c2s,
                pairingId = pairingId,
                serverNonce = serverNonce,
                clientNonce = clientNonce,
                iv = iv,
                type = RequestRules.TYPE_PULL,
                mime = RequestRules.MIME_TEXT,
                payload = ByteArray(0),
            )
            val wire = sealed.wireBytes()
            try {
                output.write(wire)
                output.flush()
            } finally {
                wire.fill(0)
            }

            val responsePrefix = ByteArray(4)
            try {
                readFully(input, responsePrefix)
            } catch (_: EOFException) {
                return PullResult.Failed(FailureReason.REJECTED, "response_eof")
            }
            val responseLen = try {
                RequestCodec.readUInt32(responsePrefix, 0)
            } catch (_: ProtocolException) {
                return PullResult.Failed(FailureReason.INVALID_RESPONSE, "pull_response_length")
            }
            try {
                PullResponseCodec.validateCtLen(responseLen)
            } catch (e: ProtocolException) {
                return PullResult.Failed(e.reason, "pull_response_length")
            }

            val responsePrefix16 = ByteArray(Protocol.RESPONSE_PREFIX_BYTES)
            responsePrefix.copyInto(responsePrefix16, 0)
            val responseIv = ByteArray(Protocol.IV_BYTES)
            readFully(input, responseIv)
            responseIv.copyInto(responsePrefix16, 4)
            val ciphertext = ByteArray(responseLen)
            readFully(input, ciphertext)

            return when (val response = PullResponseCodec.open(s2c, serverNonce, clientNonce, responsePrefix16, ciphertext)) {
                is PullResponseMessage.Text -> PullResult.Text(response.text)
                is PullResponseMessage.Image -> PullResult.Image(response.bytes, response.mime)
                PullResponseMessage.Empty -> PullResult.Empty
                is PullResponseMessage.Error -> PullResult.Failed(response.reason, "mac_error")
            }
        } catch (e: SocketTimeoutException) {
            return PullResult.Failed(FailureReason.TIMEOUT, "socket_timeout")
        } catch (e: EOFException) {
            return PullResult.Failed(FailureReason.REJECTED, "truncated")
        } catch (e: SecurityException) {
            return PullResult.Failed(FailureReason.PERMISSION_DENIED, "security")
        } catch (e: ProtocolException) {
            return PullResult.Failed(e.reason, e.message)
        } catch (e: IOException) {
            return PullResult.Failed(FailureReason.MAC_NOT_FOUND, "io")
        } catch (e: IllegalArgumentException) {
            return PullResult.Failed(FailureReason.REJECTED, "argument")
        } finally {
            c2sKey?.fill(0)
            s2cKey?.fill(0)
        }
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            readClock.beforeRead()
            val read = input.read(target, offset, target.size - offset)
            if (read < 0) throw EOFException("short read")
            if (read == 0) continue
            offset += read
        }
    }
}
