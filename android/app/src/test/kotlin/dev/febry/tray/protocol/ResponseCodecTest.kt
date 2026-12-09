package dev.febry.tray.protocol

import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ResponseCodecTest {
    private val s2c = ByteArray(32) { (it * 3).toByte() }
    private val serverNonce = ByteArray(32) { it.toByte() }
    private val clientNonce = ByteArray(32) { (it + 32).toByte() }
    private val iv = ByteArray(12) { (it + 64).toByte() }

    @Test
    fun `ok and every protocol error round-trip through sealing`() {
        val messages = listOf(
            ResponseMessage.Ok,
            ResponseMessage.Error("unsupported_type", FailureReason.UNSUPPORTED_TYPE),
            ResponseMessage.Error("invalid_payload", FailureReason.INVALID_PAYLOAD),
            ResponseMessage.Error("clipboard_failed", FailureReason.CLIPBOARD_FAILED),
            ResponseMessage.Error("pairing_expired", FailureReason.PAIRING_EXPIRED),
            ResponseMessage.Error("pairing_reused", FailureReason.PAIRING_REUSED),
        )
        for (message in messages) {
            val plaintext = when (message) {
                ResponseMessage.Ok -> ResponseCodec.encodeOk()
                is ResponseMessage.Error -> ResponseCodec.encodeError(message.code)
            }
            val sealed = ResponseCodec.seal(s2c, serverNonce, clientNonce, iv, plaintext)
            val opened = ResponseCodec.open(s2c, serverNonce, clientNonce, sealed.prefix, sealed.ciphertextAndTag)
            assertEquals(message, opened)
        }
    }

    @Test
    fun `server error codes map to distinct readable messages`() {
        val codes = listOf("unsupported_type", "invalid_payload", "clipboard_failed", "pairing_expired", "pairing_reused")
        val reasons = codes.map { FailureReason.fromProtocolCode(it)!! }
        assertEquals(codes.size, reasons.map { it.message }.toSet().size)
        assertEquals(codes.size, reasons.map { it.title }.toSet().size)
        for (reason in reasons) {
            assertTrue(reason.title.isNotBlank())
            assertTrue(reason.message.isNotBlank())
        }
    }

    @Test
    fun `rejected tells the user to pair again`() {
        assertTrue(FailureReason.REJECTED.message.contains("Pair again", ignoreCase = true))
        assertNotEquals(FailureReason.PAIRING_EXPIRED.message, FailureReason.PAIRING_REUSED.message)
        assertNotEquals(FailureReason.PAIRING_EXPIRED.title, FailureReason.PAIRING_REUSED.title)
    }

    @Test
    fun `flipped response ciphertext fails authentication`() {
        val sealed = ResponseCodec.seal(s2c, serverNonce, clientNonce, iv, ResponseCodec.encodeOk())
        sealed.ciphertextAndTag[0] = (sealed.ciphertextAndTag[0].toInt() xor 0x01).toByte()
        assertEquals(
            FailureReason.REJECTED,
            failureOf {
                ResponseCodec.open(s2c, serverNonce, clientNonce, sealed.prefix, sealed.ciphertextAndTag)
            }.reason,
        )
    }

    @Test
    fun `wrong response key fails authentication`() {
        val sealed = ResponseCodec.seal(s2c, serverNonce, clientNonce, iv, ResponseCodec.encodeOk())
        val other = ByteArray(32) { (it + 7).toByte() }
        assertEquals(
            FailureReason.REJECTED,
            failureOf { ResponseCodec.open(other, serverNonce, clientNonce, sealed.prefix, sealed.ciphertextAndTag) }.reason,
        )
    }

    @Test
    fun `response ctLen is capped before reading`() {
        val prefix = ByteArray(Protocol.RESPONSE_PREFIX_BYTES)
        RequestCodec.writeUInt32(prefix, 0, Protocol.MAX_RESPONSE_CIPHERTEXT_BYTES + 1)
        iv.copyInto(prefix, 4)
        assertEquals(
            FailureReason.INVALID_RESPONSE,
            failureOf { ResponseCodec.open(s2c, serverNonce, clientNonce, prefix, ByteArray(0)) }.reason,
        )
        assertEquals(
            FailureReason.INVALID_RESPONSE,
            failureOf { ResponseCodec.open(s2c, serverNonce, clientNonce, prefix, ByteArray(0)) }.reason,
        )
        assertThrows(ProtocolException::class.java) {
            ResponseCodec.validateCtLen(Protocol.TAG_BYTES - 1)
        }
    }

    @Test
    fun `unknown and malformed responses are rejected`() {
        for (text in listOf(
            "{\"status\":\"ok\"}\n",
            "{\"status\":\"maybe\"}",
            "{\"status\":\"error\",\"code\":\"other\"}",
            "{\"status\":\"error\"}",
            "{}",
            "",
            "{\"status\":\"ok\",\"extra\":1}",
        )) {
            assertEquals(
                FailureReason.INVALID_RESPONSE,
                failureOf { ResponseCodec.decode(text.toByteArray(Protocol.UTF_8)) }.reason,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ResponseCodec.encodeError("not_a_protocol_code")
        }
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
