package dev.febry.tray.protocol

sealed interface ResponseMessage {
    data object Ok : ResponseMessage
    data class Error(val code: String, val reason: FailureReason) : ResponseMessage
}

data class SealedResponse(
    val prefix: ByteArray,
    val ciphertextAndTag: ByteArray,
) {
    fun wireBytes(): ByteArray = AesGcm.aad(prefix, ciphertextAndTag)
}

/** Canonical response JSON, byte-for-byte, plus sealing/opening for the phone. */
object ResponseCodec {
    private const val OK_JSON = "{\"status\":\"ok\"}"
    private const val ERROR_PREFIX = "{\"status\":\"error\",\"code\":\""
    private const val ERROR_SUFFIX = "\"}"

    fun encodeOk(): ByteArray = OK_JSON.toByteArray(Protocol.UTF_8)

    fun encodeError(code: String): ByteArray {
        if (FailureReason.fromProtocolCode(code) == null) {
            throw IllegalArgumentException("unknown protocol error code")
        }
        return "$ERROR_PREFIX$code$ERROR_SUFFIX".toByteArray(Protocol.UTF_8)
    }

    fun decode(plaintext: ByteArray): ResponseMessage {
        // The wire cap is on ciphertext+tag; the plaintext budget is the same cap
        // minus the tag, so a response that fits the protocol is never rejected
        // early by the phone.
        if (plaintext.size > Protocol.MAX_RESPONSE_CIPHERTEXT_BYTES - Protocol.TAG_BYTES) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_size")
        }
        val text = try {
            Protocol.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(plaintext)).toString()
        } catch (_: Exception) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_utf8")
        }
        if (text == OK_JSON) return ResponseMessage.Ok
        if (text.startsWith(ERROR_PREFIX) && text.endsWith(ERROR_SUFFIX)) {
            val code = text.substring(ERROR_PREFIX.length, text.length - ERROR_SUFFIX.length)
            if (code.isNotEmpty() && code.all { it in 'a'..'z' || it == '_' }) {
                val reason = FailureReason.fromProtocolCode(code)
                    ?: throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_code")
                return ResponseMessage.Error(code, reason)
            }
        }
        throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_json")
    }

    fun seal(
        s2cKey: ByteArray,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
    ): SealedResponse {
        require(serverNonce.size == Protocol.NONCE_BYTES) { "server nonce size" }
        require(clientNonce.size == Protocol.NONCE_BYTES) { "client nonce size" }
        require(iv.size == Protocol.IV_BYTES) { "iv size" }
        val ctLen = plaintext.size + Protocol.TAG_BYTES
        validateCtLen(ctLen)
        val prefix = ByteArray(Protocol.RESPONSE_PREFIX_BYTES)
        RequestCodec.writeUInt32(prefix, 0, ctLen)
        iv.copyInto(prefix, 4)
        val aad = AesGcm.aad(serverNonce, clientNonce)
        val ciphertext = AesGcm.seal(s2cKey, iv, aad, plaintext)
        check(ciphertext.size == ctLen)
        return SealedResponse(prefix, ciphertext)
    }

    fun open(
        s2cKey: ByteArray,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        prefix16: ByteArray,
        ciphertextAndTag: ByteArray,
    ): ResponseMessage {
        if (prefix16.size != Protocol.RESPONSE_PREFIX_BYTES) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_prefix")
        }
        val ctLen = try {
            RequestCodec.readUInt32(prefix16, 0)
        } catch (_: ProtocolException) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_length")
        }
        validateCtLen(ctLen)
        if (ctLen != ciphertextAndTag.size) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_length_mismatch")
        }
        val iv = prefix16.copyOfRange(4, Protocol.RESPONSE_PREFIX_BYTES)
        val aad = AesGcm.aad(serverNonce, clientNonce)
        val plaintext = AesGcm.open(s2cKey, iv, aad, ciphertextAndTag)
        return try {
            decode(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    fun validateCtLen(ctLen: Int) {
        if (ctLen < Protocol.TAG_BYTES || ctLen > Protocol.MAX_RESPONSE_CIPHERTEXT_BYTES) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_ct_length")
        }
    }
}
