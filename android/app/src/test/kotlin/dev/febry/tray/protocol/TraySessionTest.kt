package dev.febry.tray.protocol

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end framing test over a duplex pipe: a tiny fake Mac greets, decrypts the
 * request and returns one sealed response. No real sockets and no Android.
 */
class TraySessionTest {
    private val keyBytes = ByteArray(32) { (it * 5).toByte() }
    private val key: SecretKey = SecretKeySpec(keyBytes, "HmacSHA256")
    private val serverNonce = ByteArray(32) { it.toByte() }
    private val pairingId = ByteArray(16) { (0x70 + it).toByte() }

    @Test(timeout = 5000)
    fun `one authenticated request and response succeeds`() {
        val seen = AtomicReference<DecodedRequest>()
        val result = exchange(
            type = "text",
            mime = "text/plain",
            payload = "hello over the pipe".toByteArray(Protocol.UTF_8),
        ) { input, output ->
            output.write(greeting())
            output.flush()
            val prefix = readExact(input, Protocol.REQUEST_PREFIX_BYTES)
            val ctLen = RequestCodec.readUInt32(prefix, 64)
            val ciphertext = readExact(input, ctLen)
            val clientNonce = prefix.copyOfRange(20, 52)
            val c2s = Kdf.c2sKey(key, serverNonce, clientNonce)
            val s2c = Kdf.s2cKey(key, serverNonce, clientNonce)
            seen.set(RequestCodec.open(c2s, serverNonce, prefix, ciphertext))
            val response = ResponseCodec.seal(
                s2c,
                serverNonce,
                clientNonce,
                Randoms.iv(),
                ResponseCodec.encodeOk(),
            )
            output.write(response.wireBytes())
            output.flush()
        }
        assertEquals(SendResult.Ok, result)
        assertEquals("text", seen.get().header.type)
        assertEquals("hello over the pipe", seen.get().payload.toString(Protocol.UTF_8))
    }

    @Test(timeout = 5000)
    fun `an authenticated error response maps to a readable reason`() {
        val result = exchange(type = "text", mime = "text/plain", payload = "x".toByteArray()) { input, output ->
            output.write(greeting())
            output.flush()
            val prefix = readExact(input, Protocol.REQUEST_PREFIX_BYTES)
            val ctLen = RequestCodec.readUInt32(prefix, 64)
            readExact(input, ctLen)
            val clientNonce = prefix.copyOfRange(20, 52)
            val s2c = Kdf.s2cKey(key, serverNonce, clientNonce)
            val response = ResponseCodec.seal(
                s2c,
                serverNonce,
                clientNonce,
                Randoms.iv(),
                ResponseCodec.encodeError("unsupported_type"),
            )
            output.write(response.wireBytes())
            output.flush()
        }
        assertEquals(SendResult.Failed(FailureReason.UNSUPPORTED_TYPE, "mac_error"), result)
    }

    @Test(timeout = 5000)
    fun `a server that closes after authenticating produces rejected`() {
        val result = exchange(type = "text", mime = "text/plain", payload = "x".toByteArray()) { input, output ->
            output.write(greeting())
            output.flush()
            val prefix = readExact(input, Protocol.REQUEST_PREFIX_BYTES)
            val ctLen = RequestCodec.readUInt32(prefix, 64)
            readExact(input, ctLen)
            // Close without a response, as the Mac does for unknown ids / bad keys.
        }
        assertEquals(FailureReason.REJECTED, (result as SendResult.Failed).reason)
    }

    @Test(timeout = 5000)
    fun `a missing greeting is mac not found`() {
        val result = exchange(type = "text", mime = "text/plain", payload = "x".toByteArray()) { _, _ ->
            // Close immediately.
        }
        assertEquals(FailureReason.MAC_NOT_FOUND, (result as SendResult.Failed).reason)
    }

    @Test(timeout = 5000)
    fun `an oversized response length is rejected before allocating`() {
        val result = exchange(type = "text", mime = "text/plain", payload = "x".toByteArray()) { input, output ->
            output.write(greeting())
            output.flush()
            val prefix = readExact(input, Protocol.REQUEST_PREFIX_BYTES)
            val ctLen = RequestCodec.readUInt32(prefix, 64)
            readExact(input, ctLen)
            val length = ByteArray(4)
            RequestCodec.writeUInt32(length, 0, Protocol.MAX_RESPONSE_CIPHERTEXT_BYTES + 1)
            output.write(length)
            output.flush()
        }
        assertEquals(FailureReason.INVALID_RESPONSE, (result as SendResult.Failed).reason)
    }

    private fun exchange(
        type: String,
        mime: String,
        payload: ByteArray,
        server: (InputStream, OutputStream) -> Unit,
    ): SendResult {
        val clientInput = PipedInputStream(8192)
        val serverOutput = PipedOutputStream(clientInput)
        val serverInput = PipedInputStream(8192)
        val clientOutput = PipedOutputStream(serverInput)
        val serverError = AtomicReference<Throwable>()

        val thread = Thread {
            try {
                serverOutput.use {
                    server(serverInput, it)
                }
            } catch (t: Throwable) {
                serverError.set(t)
            } finally {
                try {
                    serverInput.close()
                } catch (_: Exception) {
                    // Ignore.
                }
            }
        }
        thread.start()
        val result = try {
            TraySession().exchange(
                input = clientInput,
                output = clientOutput,
                pairingId = pairingId,
                key = key,
                type = type,
                mime = mime,
                payload = payload,
            )
        } finally {
            try {
                clientOutput.close()
            } catch (_: Exception) {
                // Ignore.
            }
            thread.join(2000)
            try {
                clientInput.close()
            } catch (_: Exception) {
                // Ignore.
            }
        }
        assertNull(serverError.get())
        assertTrue(!thread.isAlive)
        return result
    }

    private fun greeting(): ByteArray = Protocol.MAGIC + serverNonce

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read < 0) throw EOFException()
            offset += read
        }
        return out
    }
}
