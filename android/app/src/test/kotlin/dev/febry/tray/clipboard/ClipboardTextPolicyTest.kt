package dev.febry.tray.clipboard

import dev.febry.tray.protocol.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardTextPolicyTest {
    @Test
    fun plainTextIsSentUnchanged() {
        assertEquals(ClipboardRead.Text("hello"), ClipboardTextPolicy.classify("hello", sensitive = false))
    }

    @Test
    fun blankTextIsEmpty() {
        assertEquals(ClipboardRead.Empty, ClipboardTextPolicy.classify("  \n", sensitive = false))
    }

    @Test
    fun missingTextIsUnsupported() {
        assertEquals(ClipboardRead.Unsupported, ClipboardTextPolicy.classify(null, sensitive = false))
    }

    @Test
    fun sensitiveClipIsSkippedEvenWithText() {
        assertEquals(ClipboardRead.Sensitive, ClipboardTextPolicy.classify("password", sensitive = true))
    }

    @Test
    fun maxByteBoundaryIsAccepted() {
        val text = "a".repeat(Protocol.MAX_TEXT_BYTES)
        assertEquals(ClipboardRead.Text(text), ClipboardTextPolicy.classify(text, sensitive = false))
    }

    @Test
    fun overMaxBytesIsTooLarge() {
        val text = "a".repeat(Protocol.MAX_TEXT_BYTES + 1)
        assertEquals(ClipboardRead.TooLarge, ClipboardTextPolicy.classify(text, sensitive = false))
    }

    @Test
    fun sizeIsMeasuredInUtf8Bytes() {
        assertTrue(ClipboardTextPolicy.classify("\u00e9\u00e9", sensitive = false, maxBytes = 3) is ClipboardRead.TooLarge)
        assertEquals(
            ClipboardRead.Text("\u00e9a"),
            ClipboardTextPolicy.classify("\u00e9a", sensitive = false, maxBytes = 3),
        )
    }
}
