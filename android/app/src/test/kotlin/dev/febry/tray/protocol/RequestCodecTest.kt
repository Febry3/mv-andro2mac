package dev.febry.tray.protocol

import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RequestCodecTest {
    private val key = ByteArray(32) { it.toByte() }
    private val serverNonce = ByteArray(32) { (0xa0 + it).toByte() }
    private val clientNonce = ByteArray(32) { (0xb0 + it).toByte() }
    private val iv = ByteArray(12) { (0xc0 + it).toByte() }
    private val pairingId = ByteArray(16) { it.toByte() }

    @Test
    fun `text requests round-trip exactly including emoji`() {
        val text = "hello 🌍 — <b>not markup</b>"
        val plaintext = RequestCodec.encode("text", "text/plain", text.toByteArray(Protocol.UTF_8))
        val decoded = RequestCodec.decode(plaintext)
        assertEquals("text", decoded.header.type)
        assertEquals("text/plain", decoded.header.mime)
        assertEquals(text.toByteArray(Protocol.UTF_8).size, decoded.header.length)
        assertEquals(text, decoded.payload.toString(Protocol.UTF_8))
    }

    @Test
    fun `all four image MIME types round-trip`() {
        for (mime in RequestRules.IMAGE_MIMES) {
            val payload = ByteArray(1024) { (it % 251).toByte() }
            val decoded = RequestCodec.decode(RequestCodec.encode("image", mime, payload))
            assertEquals("image", decoded.header.type)
            assertEquals(mime, decoded.header.mime)
            assertArrayEquals(payload, decoded.payload)
        }
    }

    @Test
    fun `pair label limit is exactly 128 bytes`() {
        val label = ByteArray(Protocol.MAX_PAIR_LABEL_BYTES) { 'a'.code.toByte() }
        val decoded = RequestCodec.decode(RequestCodec.encode("pair", "text/plain", label))
        assertEquals(128, decoded.payload.size)
        val failure = failureOf { RequestCodec.encode("pair", "text/plain", label + 'b'.code.toByte()) }
        assertEquals(FailureReason.TOO_LARGE, failure.reason)
    }

    @Test
    fun `text over one MiB is rejected`() {
        val payload = ByteArray(Protocol.MAX_TEXT_BYTES + 1)
        assertEquals(FailureReason.TOO_LARGE, failureOf { RequestCodec.encode("text", "text/plain", payload) }.reason)
    }

    @Test
    fun `image over 20 MiB is rejected`() {
        val payload = ByteArray(Protocol.MAX_IMAGE_BYTES + 1)
        assertEquals(FailureReason.TOO_LARGE, failureOf { RequestCodec.encode("image", "image/png", payload) }.reason)
    }

    @Test
    fun `header length over 4096 is rejected before parsing`() {
        val header = ByteArray(Protocol.MAX_HEADER_BYTES + 1) { 'a'.code.toByte() }
        val plaintext = frame(header, ByteArray(0))
        assertEquals(FailureReason.INVALID_PAYLOAD, failureOf { RequestCodec.decode(plaintext) }.reason)
    }

    @Test
    fun `header length under 2 is rejected`() {
        val plaintext = ByteArray(4 + 1 + 10)
        RequestCodec.writeUInt32(plaintext, 0, 1)
        assertEquals(FailureReason.INVALID_PAYLOAD, failureOf { RequestCodec.decode(plaintext) }.reason)
    }

    @Test
    fun `length that disagrees with payload is rejected`() {
        val header = HeaderJson.encode(RequestHeader("text", "text/plain", 6))
        val plaintext = frame(header, "hello".toByteArray(Protocol.UTF_8))
        assertEquals(FailureReason.INVALID_PAYLOAD, failureOf { RequestCodec.decode(plaintext) }.reason)
    }

    @Test
    fun `unknown type is unsupported`() {
        val header = "{\"type\":\"video\",\"mime\":\"text/plain\",\"length\":0}".toByteArray(Protocol.UTF_8)
        assertEquals(FailureReason.UNSUPPORTED_TYPE, failureOf { RequestCodec.decode(frame(header, ByteArray(0))) }.reason)
        assertEquals(FailureReason.UNSUPPORTED_TYPE, failureOf { RequestCodec.encode("video", "text/plain", ByteArray(0)) }.reason)
    }

    @Test
    fun `wrong MIME for a known type is unsupported`() {
        assertEquals(FailureReason.UNSUPPORTED_TYPE, failureOf { RequestCodec.encode("text", "image/png", ByteArray(0)) }.reason)
        assertEquals(FailureReason.UNSUPPORTED_TYPE, failureOf { RequestCodec.encode("image", "image/gif", ByteArray(0)) }.reason)
        assertEquals(FailureReason.UNSUPPORTED_TYPE, failureOf { RequestCodec.encode("pair", "image/png", ByteArray(0)) }.reason)
    }

    @Test
    fun `header key order extra keys whitespace and malformed JSON are rejected`() {
        val badHeaders = listOf(
            "{\"mime\":\"text/plain\",\"type\":\"text\",\"length\":0}",
            "{\"type\":\"text\",\"mime\":\"text/plain\",\"length\":0,\"extra\":1}",
            "{ \"type\":\"text\",\"mime\":\"text/plain\",\"length\":0}",
            "{\"type\":\"text\", \"mime\":\"text/plain\",\"length\":0}",
            "{\"type\":\"text\",\"mime\":\"text/plain\",\"length\":00}",
            "{\"type\":\"text\",\"mime\":\"text/plain\",\"length\":-1}",
            "{\"type\":\"text\",\"mime\":\"text/plain\",\"length\":1.5}",
            "{\"type\":\"text\",\"mime\":\"text/plain\"}",
            "{\"type\":\"te\\u0078t\",\"mime\":\"text/plain\",\"length\":0}",
            "not json",
        )
        for (header in badHeaders) {
            val failure = failureOf {
                RequestCodec.decode(frame(header.toByteArray(Protocol.UTF_8), ByteArray(0)))
            }
            assertTrue("header should be rejected: $header", failure.reason == FailureReason.INVALID_PAYLOAD)
        }
    }

    @Test
    fun `ctLen over the maximum is rejected before a body is read`() {
        val prefix = ByteArray(Protocol.REQUEST_PREFIX_BYTES)
        Protocol.MAGIC.copyInto(prefix, 0)
        pairingId.copyInto(prefix, 4)
        clientNonce.copyInto(prefix, 20)
        iv.copyInto(prefix, 52)
        RequestCodec.writeUInt32(prefix, 64, Protocol.MAX_REQUEST_CIPHERTEXT_BYTES + 1)

        val failure = failureOf {
            // Deliberately no ciphertext buffer at all: validation must happen first.
            RequestCodec.open(key, serverNonce, prefix, ByteArray(0))
        }
        assertEquals(FailureReason.TOO_LARGE, failure.reason)

        assertEquals(
            FailureReason.INVALID_PAYLOAD,
            failureOf { RequestCodec.validateRequestCtLen(Protocol.MIN_REQUEST_CIPHERTEXT_BYTES - 1) }.reason,
        )
        RequestCodec.validateRequestCtLen(Protocol.MAX_REQUEST_CIPHERTEXT_BYTES)
    }

    @Test
    fun `a flipped ciphertext byte fails authentication`() {
        val sealed = sealText("hello")
        sealed.ciphertextAndTag[sealed.ciphertextAndTag.lastIndex] =
            (sealed.ciphertextAndTag.last().toInt() xor 0x01).toByte()
        assertEquals(
            FailureReason.REJECTED,
            failureOf { RequestCodec.open(key, serverNonce, sealed.prefix, sealed.ciphertextAndTag) }.reason,
        )
    }

    @Test
    fun `a flipped header byte is rejected by validation`() {
        val plaintext = RequestCodec.encode("text", "text/plain", "hello".toByteArray(Protocol.UTF_8))
        // Inside "text/plain" -> "text/plxin".
        plaintext[4 + 28] = 'x'.code.toByte()
        val prefix = RequestCodec.buildPrefix(pairingId, clientNonce, iv, plaintext.size + Protocol.TAG_BYTES)
        val aad = AesGcm.aad(serverNonce, prefix)
        val ciphertext = AesGcm.seal(key, iv, aad, plaintext)
        val failure = failureOf { RequestCodec.open(key, serverNonce, prefix, ciphertext) }
        assertTrue(failure.reason == FailureReason.UNSUPPORTED_TYPE || failure.reason == FailureReason.INVALID_PAYLOAD)
    }

    @Test
    fun `a wrong key fails authentication`() {
        val sealed = sealText("hello")
        val otherKey = ByteArray(32) { (it + 1).toByte() }
        assertEquals(
            FailureReason.REJECTED,
            failureOf { RequestCodec.open(otherKey, serverNonce, sealed.prefix, sealed.ciphertextAndTag) }.reason,
        )
    }

    @Test
    fun `ciphertext never contains the plaintext payload`() {
        val sealed = sealText("super-secret-token")
        val asText = sealed.ciphertextAndTag.toString(Protocol.UTF_8)
        assertFalse(asText.contains("super-secret-token"))
        assertFalse(asText.contains("text/plain"))
    }

    @Test
    fun `prefix magic and pairing id sizes are enforced`() {
        val badMagic = RequestCodec.buildPrefix(pairingId, clientNonce, iv, 22)
        badMagic[0] = 'X'.code.toByte()
        assertEquals(
            FailureReason.REJECTED,
            failureOf { RequestCodec.open(key, serverNonce, badMagic, ByteArray(22)) }.reason,
        )
        try {
            RequestCodec.buildPrefix(ByteArray(15), clientNonce, iv, 22)
            fail("expected size rejection")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    private fun sealText(text: String): SealedRequest = RequestCodec.seal(
        c2sKey = key,
        pairingId = pairingId,
        serverNonce = serverNonce,
        clientNonce = clientNonce,
        iv = iv,
        type = "text",
        mime = "text/plain",
        payload = text.toByteArray(Protocol.UTF_8),
    )

    private fun frame(header: ByteArray, payload: ByteArray): ByteArray {
        val out = ByteArray(4 + header.size + payload.size)
        RequestCodec.writeUInt32(out, 0, header.size)
        header.copyInto(out, 4)
        payload.copyInto(out, 4 + header.size)
        return out
    }

    private fun failureOf(block: () -> Unit): ProtocolException {
        try {
            block()
        } catch (e: ProtocolException) {
            return e
        }
        fail("expected ProtocolException")
        throw AssertionError()
    }
}
