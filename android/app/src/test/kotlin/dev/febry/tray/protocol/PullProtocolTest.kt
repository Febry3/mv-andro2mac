package dev.febry.tray.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PullProtocolTest {
    private val keyBytes = ByteArray(32) { (it + 7).toByte() }
    private val key = SecretKeySpec(keyBytes, "HmacSHA256")
    private val pairingId = ByteArray(16) { (it + 1).toByte() }
    private val serverNonce = ByteArray(32) { (it + 33).toByte() }
    private val clientNonce = ByteArray(32) { (it + 65).toByte() }
    private val requestIv = ByteArray(12) { (it + 97).toByte() }
    private val responseIv = ByteArray(12) { (it + 111).toByte() }

    private fun buildGreetingAndResponse(plaintext: ByteArray): ByteArray {
        val s2c = Kdf.s2cKey(key, serverNonce, clientNonce)
        val sealed = PullResponseCodec.seal(s2c, serverNonce, clientNonce, responseIv, plaintext)
        val out = ByteArrayOutputStream()
        out.write(Protocol.MAGIC)
        out.write(serverNonce)
        out.write(sealed.wireBytes())
        return out.toByteArray()
    }

    @Test
    fun pullRoundTripText() {
        val wireIn = buildGreetingAndResponse(PullResponseCodec.encodeText("Hello from Mac 🚀"))
        val wireOut = ByteArrayOutputStream()

        val result = TraySession().pull(
            input = ByteArrayInputStream(wireIn),
            output = wireOut,
            pairingId = pairingId,
            key = key,
            nonceSource = { clientNonce },
            ivSource = { requestIv },
        )

        assertEquals(PullResult.Text("Hello from Mac 🚀"), result)

        // Verify the sent request is a valid pull request.
        val sent = wireOut.toByteArray()
        val c2s = Kdf.c2sKey(key, serverNonce, clientNonce)
        val prefix = sent.copyOfRange(0, Protocol.REQUEST_PREFIX_BYTES)
        val body = sent.copyOfRange(Protocol.REQUEST_PREFIX_BYTES, sent.size)
        val opened = RequestCodec.open(c2s, serverNonce, prefix, body)
        assertEquals(RequestRules.TYPE_PULL, opened.header.type)
        assertEquals(RequestRules.MIME_TEXT, opened.header.mime)
        assertEquals(0, opened.header.length)
        assertEquals(0, opened.payload.size)
    }

    @Test
    fun pullRoundTripImage() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)
        val wireIn = buildGreetingAndResponse(PullResponseCodec.encodeImage(png, "image/png"))
        val wireOut = ByteArrayOutputStream()

        val result = TraySession().pull(
            input = ByteArrayInputStream(wireIn),
            output = wireOut,
            pairingId = pairingId,
            key = key,
            nonceSource = { clientNonce },
            ivSource = { requestIv },
        )

        assertTrue(result is PullResult.Image)
        val img = result as PullResult.Image
        assertEquals("image/png", img.mime)
        assertArrayEquals(png, img.bytes)
    }

    @Test
    fun pullRoundTripEmpty() {
        val wireIn = buildGreetingAndResponse(PullResponseCodec.encodeEmpty())
        val wireOut = ByteArrayOutputStream()

        val result = TraySession().pull(
            input = ByteArrayInputStream(wireIn),
            output = wireOut,
            pairingId = pairingId,
            key = key,
            nonceSource = { clientNonce },
            ivSource = { requestIv },
        )

        assertEquals(PullResult.Empty, result)
    }

    @Test
    fun pullSilentCloseMapsToRejected() {
        val greetingOnly = ByteArrayOutputStream().apply {
            write(Protocol.MAGIC)
            write(serverNonce)
        }.toByteArray()

        val result = TraySession().pull(
            input = ByteArrayInputStream(greetingOnly),
            output = ByteArrayOutputStream(),
            pairingId = pairingId,
            key = key,
            nonceSource = { clientNonce },
            ivSource = { requestIv },
        )

        assertTrue(result is PullResult.Failed)
        assertEquals(FailureReason.REJECTED, (result as PullResult.Failed).reason)
    }

    @Test
    fun pullTamperedResponseRejected() {
        val wireIn = buildGreetingAndResponse(PullResponseCodec.encodeText("secret"))
        wireIn[wireIn.size - 1] = (wireIn[wireIn.size - 1].toInt() xor 0xff).toByte()

        val result = TraySession().pull(
            input = ByteArrayInputStream(wireIn),
            output = ByteArrayOutputStream(),
            pairingId = pairingId,
            key = key,
            nonceSource = { clientNonce },
            ivSource = { requestIv },
        )

        assertTrue(result is PullResult.Failed)
        assertEquals(FailureReason.REJECTED, (result as PullResult.Failed).reason)
    }

    @Test
    fun pullRejectsNonZeroPayloadInRequestRules() {
        val thrown = try {
            RequestCodec.encode(RequestRules.TYPE_PULL, RequestRules.MIME_TEXT, "x".toByteArray())
            null
        } catch (e: ProtocolException) {
            e
        }
        assertEquals(FailureReason.TOO_LARGE, thrown?.reason)
    }
}
