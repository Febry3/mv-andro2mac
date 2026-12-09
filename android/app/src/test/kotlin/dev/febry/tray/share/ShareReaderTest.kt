package dev.febry.tray.share

import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.ProtocolException
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ShareReaderTest {
    private val ownProvider = "dev.febry.tray.fileprovider"
    private val reader = ShareReader(
        access = FakeAccess(),
        ownAuthorities = setOf(ownProvider, "dev.febry.tray"),
    )

    @Test
    fun `text is read as exact UTF-8`() {
        val item = reader.readText("hi 🌍")
        assertEquals("hi 🌍", item.text)
        assertArrayEquals("hi 🌍".toByteArray(Protocol.UTF_8), item.bytes)
    }

    @Test
    fun `text over one MiB is too large`() {
        val text = "a".repeat(Protocol.MAX_TEXT_BYTES + 1)
        assertEquals(FailureReason.TOO_LARGE, failureOf { reader.readText(text) }.reason)
    }

    @Test
    fun `missing text is a local read failure`() {
        assertEquals(FailureReason.LOCAL_READ_FAILED, failureOf { reader.readText(null) }.reason)
    }

    @Test
    fun `valid content image is read with its MIME`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(1080, 1920)
            bytes = ByteArray(2048) { (it % 253).toByte() }
        }
        val reader = ShareReader(access, setOf(ownProvider))
        val item = reader.readImage("content://com.example.provider/image/1", "image/*")
        assertEquals("image/png", item.mime)
        assertArrayEquals(access.bytes, item.bytes)
        assertTrue(access.opened)
    }

    @Test
    fun `intent MIME is used when the provider reports none`() {
        val access = FakeAccess().apply {
            type = null
            bounds = PixelSize(10, 10)
            bytes = ByteArray(10)
        }
        val item = ShareReader(access, setOf(ownProvider))
            .readImage("content://com.example.provider/image/1", "image/jpeg")
        assertEquals("image/jpeg", item.mime)
    }

    @Test
    fun `unsupported MIME is rejected before opening the stream`() {
        val access = FakeAccess().apply {
            type = "image/gif"
            bounds = PixelSize(10, 10)
            bytes = ByteArray(10)
        }
        val failure = failureOf {
            ShareReader(access, setOf(ownProvider)).readImage("content://com.example.provider/image/1", "image/*")
        }
        assertEquals(FailureReason.UNSUPPORTED_TYPE, failure.reason)
        assertFalse(access.opened)
    }

    @Test
    fun `wildcard MIME with no provider type is unsupported`() {
        val access = FakeAccess().apply {
            type = null
            bounds = PixelSize(10, 10)
        }
        assertEquals(
            FailureReason.UNSUPPORTED_TYPE,
            failureOf { ShareReader(access, setOf(ownProvider)).readImage("content://com.example.provider/x", "image/*") }.reason,
        )
    }

    @Test
    fun `file and non-content URIs are rejected before any read`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(10, 10)
        }
        for (uri in listOf(
            "file:///sdcard/secret.png",
            "https://example.com/a.png",
            "content://",
            null,
            "",
        )) {
            val failure = failureOf { ShareReader(access, setOf(ownProvider)).readImage(uri, "image/png") }
            assertEquals(FailureReason.UNSUPPORTED_SOURCE, failure.reason)
        }
        assertFalse(access.opened)
    }

    @Test
    fun `this apps own provider is rejected`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(10, 10)
        }
        for (uri in listOf(
            "content://$ownProvider/x",
            "content://dev.febry.tray/x",
            "content://DEV.FEBRY.TRAY.FILEPROVIDER/x",
        )) {
            assertEquals(
                FailureReason.UNSUPPORTED_SOURCE,
                failureOf { ShareReader(access, setOf(ownProvider, "dev.febry.tray")).readImage(uri, "image/png") }.reason,
            )
        }
        assertFalse(access.opened)
    }

    @Test
    fun `fifty megapixel limit is enforced from bounds`() {
        val access = FakeAccess().apply {
            type = "image/jpeg"
            bounds = PixelSize(10_000, 5_001)
            bytes = ByteArray(10)
        }
        assertEquals(
            FailureReason.TOO_LARGE,
            failureOf { ShareReader(access, setOf(ownProvider)).readImage("content://x/y", "image/jpeg") }.reason,
        )
        assertFalse(access.opened)

        val atLimit = FakeAccess().apply {
            type = "image/jpeg"
            bounds = PixelSize(10_000, 5_000)
            bytes = ByteArray(10)
        }
        ShareReader(atLimit, setOf(ownProvider)).readImage("content://x/y", "image/jpeg")
        assertTrue(atLimit.opened)
    }

    @Test
    fun `missing dimensions are unsupported`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = null
        }
        assertEquals(
            FailureReason.UNSUPPORTED_TYPE,
            failureOf { ShareReader(access, setOf(ownProvider)).readImage("content://x/y", "image/png") }.reason,
        )
    }

    @Test
    fun `stream over twenty MiB is rejected while reading`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(100, 100)
            stream = { SizedStream(Protocol.MAX_IMAGE_BYTES + 1) }
        }
        assertEquals(
            FailureReason.TOO_LARGE,
            failureOf { ShareReader(access, setOf(ownProvider)).readImage("content://x/y", "image/png") }.reason,
        )
    }

    @Test
    fun `stream at twenty MiB is accepted`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(100, 100)
            stream = { SizedStream(Protocol.MAX_IMAGE_BYTES) }
        }
        val item = ShareReader(access, setOf(ownProvider)).readImage("content://x/y", "image/png")
        assertEquals(Protocol.MAX_IMAGE_BYTES, item.bytes.size)
    }

    @Test
    fun `IO and permission failures are local read failures`() {
        val io = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(10, 10)
            failure = IOException("gone")
        }
        assertEquals(
            FailureReason.LOCAL_READ_FAILED,
            failureOf { ShareReader(io, setOf(ownProvider)).readImage("content://x/y", "image/png") }.reason,
        )

        val denied = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(10, 10)
            failure = SecurityException("no access")
        }
        assertEquals(
            FailureReason.LOCAL_READ_FAILED,
            failureOf { ShareReader(denied, setOf(ownProvider)).readImage("content://x/y", "image/png") }.reason,
        )
    }

    @Test
    fun `empty stream is a local read failure`() {
        val access = FakeAccess().apply {
            type = "image/png"
            bounds = PixelSize(10, 10)
            bytes = ByteArray(0)
        }
        assertEquals(
            FailureReason.LOCAL_READ_FAILED,
            failureOf { ShareReader(access, setOf(ownProvider)).readImage("content://x/y", "image/png") }.reason,
        )
    }

    private class FakeAccess : ContentAccess {
        var type: String? = null
        var bounds: PixelSize? = null
        var bytes: ByteArray = ByteArray(8)
        var stream: (() -> InputStream)? = null
        var failure: Exception? = null
        var opened = false

        override fun declaredType(uri: String): String? = type

        override fun openStream(uri: String): InputStream {
            opened = true
            failure?.let { throw it }
            return stream?.invoke() ?: ByteArrayInputStream(bytes)
        }

        override fun imageBounds(uri: String): PixelSize? = bounds
    }

    private class SizedStream(private val total: Int) : InputStream() {
        private var position = 0
        override fun read(): Int {
            if (position >= total) return -1
            position++
            return 7
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (position >= total) return -1
            val count = minOf(len, total - position)
            for (i in 0 until count) b[off + i] = 7
            position += count
            return count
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
