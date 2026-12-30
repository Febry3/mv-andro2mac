package dev.febry.tray.protocol

data class RequestHeader(
    val type: String,
    val mime: String,
    val length: Int,
)

data class DecodedRequest(
    val header: RequestHeader,
    val headerJson: String,
    val payload: ByteArray,
)

data class SealedRequest(
    val prefix: ByteArray,
    val ciphertextAndTag: ByteArray,
) {
    fun wireBytes(): ByteArray = AesGcm.aad(prefix, ciphertextAndTag)
}

/** Exact request types, MIME pairing rules and limits from protocol.md. */
object RequestRules {
    const val TYPE_TEXT = "text"
    const val TYPE_IMAGE = "image"
    const val TYPE_PAIR = "pair"
    const val TYPE_PULL = "pull"

    const val MIME_TEXT = "text/plain"

    val IMAGE_MIMES: Set<String> = setOf(
        "image/png",
        "image/jpeg",
        "image/webp",
        "image/heic",
    )

    fun payloadLimit(type: String): Int? = when (type) {
        TYPE_TEXT -> Protocol.MAX_TEXT_BYTES
        TYPE_IMAGE -> Protocol.MAX_IMAGE_BYTES
        TYPE_PAIR -> Protocol.MAX_PAIR_LABEL_BYTES
        TYPE_PULL -> Protocol.MAX_PULL_PAYLOAD_BYTES
        else -> null
    }

    fun mimeAllowed(type: String, mime: String): Boolean = when (type) {
        TYPE_TEXT, TYPE_PAIR, TYPE_PULL -> mime == MIME_TEXT
        TYPE_IMAGE -> mime in IMAGE_MIMES
        else -> false
    }

    /** Throws unsupported_type unless the type/MIME pair is valid and known. */
    fun requireSupported(type: String, mime: String) {
        if (type !in setOf(TYPE_TEXT, TYPE_IMAGE, TYPE_PAIR, TYPE_PULL) || !mimeAllowed(type, mime)) {
            throw ProtocolException(FailureReason.UNSUPPORTED_TYPE, "type_or_mime")
        }
    }
}

/**
 * Strict header codec. Encoding always produces the canonical key order with no
 * whitespace. Decoding rejects key reordering, extra/missing keys, escapes,
 * whitespace, non-integers and oversized headers.
 */
object HeaderJson {
    fun encode(header: RequestHeader): ByteArray {
        RequestRules.requireSupported(header.type, header.mime)
        require(header.length >= 0) { "negative length" }
        val text = "{\"type\":\"${header.type}\",\"mime\":\"${header.mime}\",\"length\":${header.length}}"
        val bytes = text.toByteArray(Protocol.UTF_8)
        if (bytes.size < Protocol.MIN_HEADER_BYTES || bytes.size > Protocol.MAX_HEADER_BYTES) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_length")
        }
        return bytes
    }

    fun decode(bytes: ByteArray): RequestHeader {
        if (bytes.size < Protocol.MIN_HEADER_BYTES || bytes.size > Protocol.MAX_HEADER_BYTES) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_length")
        }
        val text = try {
            Protocol.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_utf8")
        }
        return try {
            Cursor(text).parse()
        } catch (e: ProtocolException) {
            throw e
        } catch (_: Exception) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_json")
        }
    }

    private class Cursor(private val text: String) {
        private var i = 0

        fun parse(): RequestHeader {
            expect('{')
            key("type")
            expect(':')
            val type = string()
            expect(',')
            key("mime")
            expect(':')
            val mime = string()
            expect(',')
            key("length")
            expect(':')
            val length = unsignedInt()
            expect('}')
            if (i != text.length) fail("trailing")
            RequestRules.requireSupported(type, mime)
            return RequestHeader(type, mime, length)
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
            i++ // closing quote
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
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_$why")
    }
}

object RequestCodec {
    fun encode(type: String, mime: String, payload: ByteArray): ByteArray {
        RequestRules.requireSupported(type, mime)
        val limit = RequestRules.payloadLimit(type)!!
        if (payload.size > limit) {
            throw ProtocolException(FailureReason.TOO_LARGE, "payload_limit")
        }
        val header = HeaderJson.encode(RequestHeader(type, mime, payload.size))
        val out = ByteArray(4 + header.size + payload.size)
        writeUInt32(out, 0, header.size)
        header.copyInto(out, 4)
        payload.copyInto(out, 4 + header.size)
        return out
    }

    /** Decodes and fully validates a request plaintext (used by tests and symmetry checks). */
    fun decode(plaintext: ByteArray): DecodedRequest {
        if (plaintext.size < 4) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "plaintext_short")
        }
        val headerLength = readUInt32(plaintext, 0)
        if (headerLength < Protocol.MIN_HEADER_BYTES || headerLength > Protocol.MAX_HEADER_BYTES) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_length")
        }
        if (4L + headerLength > plaintext.size.toLong()) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "header_truncated")
        }
        val headerBytes = plaintext.copyOfRange(4, 4 + headerLength)
        val header = HeaderJson.decode(headerBytes)
        val payloadStart = 4 + headerLength
        val actualLength = plaintext.size - payloadStart
        if (actualLength != header.length) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "length_mismatch")
        }
        val limit = RequestRules.payloadLimit(header.type)!!
        if (actualLength > limit) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "payload_limit")
        }
        val payload = plaintext.copyOfRange(payloadStart, plaintext.size)
        return DecodedRequest(header, headerBytes.toString(Protocol.UTF_8), payload)
    }

    /**
     * Checks ctLen before any body buffer is allocated. This is the check the Mac
     * applies to a request and the phone applies to a response.
     */
    fun validateRequestCtLen(ctLen: Int) {
        if (ctLen < Protocol.MIN_REQUEST_CIPHERTEXT_BYTES) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "ct_length_short")
        }
        if (ctLen > Protocol.MAX_REQUEST_CIPHERTEXT_BYTES) {
            throw ProtocolException(FailureReason.TOO_LARGE, "ct_length_large")
        }
    }

    fun validateResponseCtLen(ctLen: Int) {
        if (ctLen < Protocol.TAG_BYTES || ctLen > Protocol.MAX_RESPONSE_CIPHERTEXT_BYTES) {
            throw ProtocolException(FailureReason.INVALID_RESPONSE, "response_ct_length")
        }
    }

    fun buildPrefix(
        pairingId: ByteArray,
        clientNonce: ByteArray,
        iv: ByteArray,
        ctLen: Int,
    ): ByteArray {
        require(pairingId.size == Protocol.PAIRING_ID_BYTES) { "pairing id size" }
        require(clientNonce.size == Protocol.NONCE_BYTES) { "client nonce size" }
        require(iv.size == Protocol.IV_BYTES) { "iv size" }
        validateRequestCtLen(ctLen)
        val out = ByteArray(Protocol.REQUEST_PREFIX_BYTES)
        var offset = 0
        Protocol.MAGIC.copyInto(out, offset); offset += Protocol.MAGIC_SIZE
        pairingId.copyInto(out, offset); offset += Protocol.PAIRING_ID_BYTES
        clientNonce.copyInto(out, offset); offset += Protocol.NONCE_BYTES
        iv.copyInto(out, offset); offset += Protocol.IV_BYTES
        writeUInt32(out, offset, ctLen)
        return out
    }

    fun seal(
        c2sKey: ByteArray,
        pairingId: ByteArray,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        iv: ByteArray,
        type: String,
        mime: String,
        payload: ByteArray,
    ): SealedRequest {
        require(serverNonce.size == Protocol.NONCE_BYTES) { "server nonce size" }
        val plaintext = encode(type, mime, payload)
        val ctLen = plaintext.size + Protocol.TAG_BYTES
        val prefix = buildPrefix(pairingId, clientNonce, iv, ctLen)
        val aad = AesGcm.aad(serverNonce, prefix)
        val ciphertext = AesGcm.seal(c2sKey, iv, aad, plaintext)
        check(ciphertext.size == ctLen)
        plaintext.fill(0)
        return SealedRequest(prefix, ciphertext)
    }

    fun open(
        c2sKey: ByteArray,
        serverNonce: ByteArray,
        prefix68: ByteArray,
        ciphertextAndTag: ByteArray,
    ): DecodedRequest {
        if (prefix68.size != Protocol.REQUEST_PREFIX_BYTES) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "prefix_length")
        }
        val magic = prefix68.copyOfRange(0, Protocol.MAGIC_SIZE)
        if (!magic.contentEquals(Protocol.MAGIC)) {
            throw ProtocolException(FailureReason.REJECTED, "prefix_magic")
        }
        val ctLen = readUInt32(prefix68, Protocol.REQUEST_PREFIX_BYTES - 4)
        validateRequestCtLen(ctLen)
        if (ctLen != ciphertextAndTag.size) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "ct_length_mismatch")
        }
        val iv = prefix68.copyOfRange(
            Protocol.MAGIC_SIZE + Protocol.PAIRING_ID_BYTES + Protocol.NONCE_BYTES,
            Protocol.MAGIC_SIZE + Protocol.PAIRING_ID_BYTES + Protocol.NONCE_BYTES + Protocol.IV_BYTES,
        )
        val aad = AesGcm.aad(serverNonce, prefix68)
        val plaintext = AesGcm.open(c2sKey, iv, aad, ciphertextAndTag)
        return try {
            decode(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    fun writeUInt32(target: ByteArray, offset: Int, value: Int) {
        require(value >= 0) { "uint32 value" }
        target[offset] = (value ushr 24).toByte()
        target[offset + 1] = (value ushr 16).toByte()
        target[offset + 2] = (value ushr 8).toByte()
        target[offset + 3] = value.toByte()
    }

    fun readUInt32(source: ByteArray, offset: Int): Int {
        val value = ((source[offset].toLong() and 0xff) shl 24) or
            ((source[offset + 1].toLong() and 0xff) shl 16) or
            ((source[offset + 2].toLong() and 0xff) shl 8) or
            (source[offset + 3].toLong() and 0xff)
        if (value > Int.MAX_VALUE) {
            throw ProtocolException(FailureReason.INVALID_PAYLOAD, "uint32_range")
        }
        return value.toInt()
    }
}
