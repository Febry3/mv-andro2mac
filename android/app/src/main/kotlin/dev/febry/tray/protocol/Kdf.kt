package dev.febry.tray.protocol

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * HMAC seam. Production uses [JceHmac]; the Android app passes a Keystore-backed
 * [SecretKey] and this same implementation calls Mac.init(key) with it, so the
 * raw pairing key never has to be exported from the keystore outside pairing.
 */
fun interface HmacSha256 {
    fun mac(key: SecretKey, data: ByteArray): ByteArray
}

object JceHmac : HmacSha256 {
    override fun mac(key: SecretKey, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(data)
    }
}

object Kdf {
    private val C2S = "tray/v1/c2s".toByteArray(Protocol.UTF_8)
    private val S2C = "tray/v1/s2c".toByteArray(Protocol.UTF_8)

    fun c2sKey(
        key: SecretKey,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        hmac: HmacSha256 = JceHmac,
    ): ByteArray = derive(key, C2S, serverNonce, clientNonce, hmac)

    fun s2cKey(
        key: SecretKey,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        hmac: HmacSha256 = JceHmac,
    ): ByteArray = derive(key, S2C, serverNonce, clientNonce, hmac)

    private fun derive(
        key: SecretKey,
        label: ByteArray,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        hmac: HmacSha256,
    ): ByteArray {
        require(serverNonce.size == Protocol.NONCE_BYTES) { "server nonce size" }
        require(clientNonce.size == Protocol.NONCE_BYTES) { "client nonce size" }
        val message = ByteArray(label.size + serverNonce.size + clientNonce.size)
        label.copyInto(message, 0)
        serverNonce.copyInto(message, label.size)
        clientNonce.copyInto(message, label.size + serverNonce.size)
        val derived = hmac.mac(key, message)
        require(derived.size == Protocol.AES_KEY_BYTES) { "derived key size" }
        message.fill(0)
        return derived
    }
}

object AesGcm {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun seal(key: ByteArray, iv: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray {
        require(key.size == Protocol.AES_KEY_BYTES) { "AES key size" }
        require(iv.size == Protocol.IV_BYTES) { "IV size" }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(Protocol.TAG_BYTES * 8, iv),
            )
            cipher.updateAAD(aad)
            cipher.doFinal(plaintext)
        } catch (e: GeneralSecurityException) {
            throw ProtocolException(FailureReason.REJECTED, "encrypt_failed")
        }
    }

    /**
     * Decrypts ciphertext+tag. Any authentication or key failure is collapsed into
     * [FailureReason.REJECTED]: the server intentionally gives no detail, and the
     * phone must not learn anything from a forged/tampered packet either.
     */
    fun open(key: ByteArray, iv: ByteArray, aad: ByteArray, ciphertextAndTag: ByteArray): ByteArray {
        require(key.size == Protocol.AES_KEY_BYTES) { "AES key size" }
        require(iv.size == Protocol.IV_BYTES) { "IV size" }
        if (ciphertextAndTag.size < Protocol.TAG_BYTES) {
            throw ProtocolException(FailureReason.REJECTED, "ciphertext_short")
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(Protocol.TAG_BYTES * 8, iv),
            )
            cipher.updateAAD(aad)
            cipher.doFinal(ciphertextAndTag)
        } catch (e: GeneralSecurityException) {
            throw ProtocolException(FailureReason.REJECTED, "decrypt_failed")
        }
    }

    fun aad(vararg parts: ByteArray): ByteArray {
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var offset = 0
        for (part in parts) {
            part.copyInto(out, offset)
            offset += part.size
        }
        return out
    }
}

object Randoms {
    private val secureRandom = SecureRandom()

    fun bytes(count: Int): ByteArray = ByteArray(count).also { secureRandom.nextBytes(it) }

    fun nonce(): ByteArray = bytes(Protocol.NONCE_BYTES)

    fun iv(): ByteArray = bytes(Protocol.IV_BYTES)
}
