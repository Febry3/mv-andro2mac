package dev.febry.tray.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class QrScannerTest {
    private val payload = "tray://pair?v=1&mac=AAAAAAAAAAAAAAAAAAAAAA&id=BBBBBBBBBBBBBBBBBBBBBB&k=CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC"

    @Test
    fun decodesUprightQrFromLuminance() {
        val (width, height, data) = qrLuminance(payload, rotate = 0, scale = 4, quiet = 4)
        assertEquals(payload, QrDecoder.decodeLuminance(data, width, height))
    }

    @Test
    fun decodesRotatedQrFromLuminance() {
        for (rotation in listOf(90, 180, 270)) {
            val (width, height, data) = qrLuminance(payload, rotate = rotation, scale = 4, quiet = 4)
            assertEquals("rotation $rotation", payload, QrDecoder.decodeLuminance(data, width, height))
        }
    }

    @Test
    fun extractsPaddedYPlane() {
        val width = 3
        val height = 2
        val rowStride = 5
        val buffer = ByteBuffer.allocate(rowStride * height)
        val pixels = intArrayOf(1, 2, 3, 4, 5, 6)
        for (y in 0 until height) {
            for (x in 0 until width) buffer.put(y * rowStride + x, pixels[y * width + x].toByte())
        }
        val out = extractLuminance(buffer, rowStride, 1, width, height)
        assertEquals(pixels.map { it.toByte() }, out?.toList())
    }

    @Test
    fun rejectsShortBufferAndBlankFrame() {
        val buffer = ByteBuffer.allocate(4)
        assertNull(extractLuminance(buffer, 4, 1, 4, 4))
        assertNull(QrDecoder.decodeLuminance(ByteArray(32 * 32), 32, 32))
    }

    private fun qrLuminance(
        text: String,
        rotate: Int,
        scale: Int,
        quiet: Int,
    ): Triple<Int, Int, ByteArray> {
        val matrix = QRCodeWriter().encode(
            text,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(EncodeHintType.MARGIN to quiet),
        )
        val baseW = matrix.width * scale
        val baseH = matrix.height * scale
        val upright = ByteArray(baseW * baseH) { 255.toByte() }
        for (my in 0 until matrix.height) {
            for (mx in 0 until matrix.width) {
                if (!matrix[mx, my]) continue
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        upright[(my * scale + dy) * baseW + (mx * scale + dx)] = 0
                    }
                }
            }
        }
        var w = baseW
        var h = baseH
        var data = upright
        repeat((rotate / 90) % 4) {
            val rotated = rotateCW(data, w, h)
            w = rotated.first
            h = rotated.second
            data = rotated.third
        }
        return Triple(w, h, data)
    }

    private fun rotateCW(data: ByteArray, width: Int, height: Int): Triple<Int, Int, ByteArray> {
        val out = ByteArray(width * height)
        // New image is height x width; (x, y) -> (height - 1 - y, x).
        for (y in 0 until height) {
            for (x in 0 until width) {
                out[x * height + (height - 1 - y)] = data[y * width + x]
            }
        }
        return Triple(height, width, out)
    }
}
