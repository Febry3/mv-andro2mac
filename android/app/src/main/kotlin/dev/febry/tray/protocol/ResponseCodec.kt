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

sealed interface PullResponseMessage {
    data class Text(val text: String) : PullResponseMessage
    data class Image(val bytes: ByteArray, val mime: String) : PullResponseMessage
    data object Empty : PullResponseMessage
    data class Error(val code: String, val reason: FailureReason) : PullResponseMessage
}

/**
 * Framed, encrypted response codec for `pull` requests (Mac -> Android).
 * Plaintext layout matches requests: headerLength (4 BE32) || headerJson || payload.
 */
object PullResponseCodec {
    private const val EMPTY_JSON = "{\"status\":\"empty\"}"
    private const val ERROR_PREFIX = "{\"status\":\"error\",\"code\":\""
    private const val ERROR_SUFFIX = "\"}"

    fun validateCtLen(ctLen: Int) {
        if (ctLen < Protocol.MIN_PULL_RESPONSE_CIPHERTEXT_BYTES ||
            ctLen > Protocol.MAX_PULL_RESPONSE_CIPHERTEXT_BYTES
        ) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_ct_length")
        }
    }

    fun encodeText(text: String): ByteArray {
        val payload = text.toByteArray(Protocol.UTF_8)
        if (payload.size > Protocol.MAX_TEXT_BYTES) {
            throw ProtocolException(FailureReason.TOO_LARGE, "pull_text_limit")
        }
        val header = "{\"status\":\"ok\",\"type\":\"text\",\"mime\":\"text/plain\",\"length\":${payload.size}}"
            .toByteArray(Protocol.UTF_8)
        return frame(header, payload)
    }

    fun encodeImage(bytes: ByteArray, mime: String): ByteArray {
        if (mime !in RequestRules.IMAGE_MIMES) {
            throw ProtocolException(FailureReason.UNSUPPORTED_TYPE, "pull_image_mime")
        }
        if (bytes.size > Protocol.MAX_IMAGE_BYTES) {
            throw ProtocolException(FailureReason.TOO_LARGE, "pull_image_limit")
        }
        val header = "{\"status\":\"ok\",\"type\":\"image\",\"mime\":\"$mime\",\"length\":${bytes.size}}"
            .toByteArray(Protocol.UTF_8)
        return frame(header, bytes)
    }

    fun encodeEmpty(): ByteArray = frame(EMPTY_JSON.toByteArray(Protocol.UTF_8), ByteArray(0))

    fun encodeError(code: String): ByteArray {
        if (FailureReason.fromProtocolCode(code) == null) {
            throw IllegalArgumentException("unknown protocol error code")
        }
        return frame("$ERROR_PREFIX$code$ERROR_SUFFIX".toByteArray(Protocol.UTF_8), ByteArray(0))
    }

    private fun frame(header: ByteArray, payload: ByteArray): ByteArray {
        val out = ByteArray(4 + header.size + payload.size)
        RequestCodec.writeUInt32(out, 0, header.size)
        header.copyInto(out, 4)
        payload.copyInto(out, 4 + header.size)
        return out
    }

    fun decode(plaintext: ByteArray): PullResponseMessage {
        if (plaintext.size < 4) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_short")
        }
        val headerLength = RequestCodec.readUInt32(plaintext, 0)
        if (headerLength < Protocol.MIN_HEADER_BYTES || headerLength > Protocol.MAX_HEADER_BYTES) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_header_len")
        }
        if (4L + headerLength > plaintext.size.toLong()) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_header_trunc")
        }
        val headerBytes = plaintext.copyOfRange(4, 4 + headerLength)
        val payload = plaintext.copyOfRange(4 + headerLength, plaintext.size)
        val headerText = try {
            Protocol.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(headerBytes)).toString()
        } catch (_: Exception) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_header_utf8")
        }

        if (headerText == EMPTY_JSON) {
            if (payload.isNotEmpty()) {
                throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_empty_payload")
            }
            return PullResponseMessage.Empty
        }

        if (headerText.startsWith(ERROR_PREFIX) && headerText.endsWith(ERROR_SUFFIX)) {
            if (payload.isNotEmpty()) {
                throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_error_payload")
            }
            val code = headerText.substring(ERROR_PREFIX.length, headerText.length - ERROR_SUFFIX.length)
            if (code.isNotEmpty() && code.all { it in 'a'..'z' || it == '_' }) {
                val reason = FailureReason.fromProtocolCode(code)
                    ?: throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_error_code")
                return PullResponseMessage.Error(code, reason)
            }
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_error_json")
        }

        val parsed = OkHeaderParser(headerText).parse()
        if (parsed.length != payload.size) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_len_mismatch")
        }
        return when (parsed.type) {
            RequestRules.TYPE_TEXT -> {
                if (parsed.mime != RequestRules.MIME_TEXT || payload.size > Protocol.MAX_TEXT_BYTES) {
                    throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_text_invalid")
                }
                val text = try {
                    Protocol.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(payload)).toString()
                } catch (_: Exception) {
                    throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_text_utf8")
                }
                PullResponseMessage.Text(text)
            }
            RequestRules.TYPE_IMAGE -> {
                if (parsed.mime !in RequestRules.IMAGE_MIMES || payload.size > Protocol.MAX_IMAGE_BYTES) {
                    throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_image_invalid")
                }
                PullResponseMessage.Image(payload, parsed.mime)
            }
            else -> throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_type")
        }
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
    ): PullResponseMessage {
        if (prefix16.size != Protocol.RESPONSE_PREFIX_BYTES) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_prefix")
        }
        val ctLen = try {
            RequestCodec.readUInt32(prefix16, 0)
        } catch (_: ProtocolException) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_length")
        }
        validateCtLen(ctLen)
        if (ctLen != ciphertextAndTag.size) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_length_mismatch")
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

    private data class OkHeader(val type: String, val mime: String, val length: Int)

    private class OkHeaderParser(private val text: String) {
        private var i = 0

        fun parse(): OkHeader {
            expect('{')
            key("status"); expect(':'); val status = string()
            if (status != "ok") fail("status")
            expect(',')
            key("type"); expect(':'); val type = string()
            expect(',')
            key("mime"); expect(':'); val mime = string()
            expect(',')
            key("length"); expect(':'); val length = unsignedInt()
            expect('}')
            if (i != text.length) fail("trailing")
            return OkHeader(type, mime, length)
        }

        private fun key(expected: String) {
            expect('"')
            for (c in expected) {
                if (i >= text.length || text[i] != c) fail("key")
                i++
            }
            expect('"')
        }

        private fun string(): String {
            expect('"')
            val start = i
            while (i < text.length && text[i] != '"') {
                val c = text[i]
                if (c == '\\' || c.code < 0x20) fail("string")
                i++
            }
            if (i >= text.length) fail("unterminated")
            val value = text.substring(start, i)
            i++
            return value
        }

        private fun unsignedInt(): Int {
            val start = i
            while (i < text.length && text[i] in '0'..'9') i++
            if (i == start) fail("number")
            if (text[start] == '0' && i - start > 1) fail("leading_zero")
            if (i - start > 10) fail("number_size")
            val value = text.substring(start, i).toLongOrNull() ?: fail("number")
            if (value > Int.MAX_VALUE) fail("number_range")
            return value.toInt()
        }

        private fun expect(c: Char) {
            if (i >= text.length || text[i] != c) fail("expected")
            i++
        }

        private fun fail(why: String): Nothing =
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "pull_header_$why")
    }
}
