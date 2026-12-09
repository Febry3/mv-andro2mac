package dev.febry.tray.share

import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.ProtocolException
import dev.febry.tray.protocol.RequestRules
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

data class PixelSize(val width: Int, val height: Int)

/**
 * The narrow seam over Android's ContentResolver. Tests provide a fake; the app
 * provides a resolver-backed implementation.
 */
interface ContentAccess {
    /** MIME reported by the content provider, or null when unknown. */
    fun declaredType(uri: String): String?

    /** Opens the content stream. Callers enforce every size limit. */
    fun openStream(uri: String): InputStream

    /** Reads only image bounds (no full decode), or null if it is not an image. */
    fun imageBounds(uri: String): PixelSize?
}

sealed interface ShareItem {
    data class Text(val text: String, val bytes: ByteArray) : ShareItem
    data class Image(val mime: String, val bytes: ByteArray) : ShareItem
}

/**
 * Validates shared content before any network connection. It rejects non-content
 * URIs, this app's own provider, unsupported MIME types, oversized streams and
 * images over 50 megapixels. Payload bytes are held in memory only.
 */
class ShareReader(
    private val access: ContentAccess,
    private val ownAuthorities: Set<String>,
    private val maxImageBytes: Int = Protocol.MAX_IMAGE_BYTES,
    private val maxImagePixels: Long = Protocol.MAX_IMAGE_PIXELS,
) {
    fun readText(text: CharSequence?): ShareItem.Text {
        if (text == null) {
            throw ProtocolException(FailureReason.LOCAL_READ_FAILED, "text_missing")
        }
        val value = text.toString()
        val bytes = value.toByteArray(Protocol.UTF_8)
        if (bytes.size > Protocol.MAX_TEXT_BYTES) {
            throw ProtocolException(FailureReason.TOO_LARGE, "text_limit")
        }
        return ShareItem.Text(value, bytes)
    }

    fun readImage(uriText: String?, intentMime: String?): ShareItem.Image {
        if (uriText.isNullOrBlank() || uriText.length > 8192) {
            throw ProtocolException(FailureReason.UNSUPPORTED_SOURCE, "image_uri")
        }
        if (!uriText.startsWith("content:", ignoreCase = true)) {
            throw ProtocolException(FailureReason.UNSUPPORTED_SOURCE, "image_scheme")
        }
        val authority = authorityOf(uriText)
            ?: throw ProtocolException(FailureReason.UNSUPPORTED_SOURCE, "image_authority")
        if (ownAuthorities.any { it.equals(authority, ignoreCase = true) }) {
            throw ProtocolException(FailureReason.UNSUPPORTED_SOURCE, "image_own_provider")
        }

        val mime = (access.declaredType(uriText) ?: intentMime)
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
            ?: throw ProtocolException(FailureReason.UNSUPPORTED_TYPE, "image_mime_missing")
        if (mime !in RequestRules.IMAGE_MIMES) {
            throw ProtocolException(FailureReason.UNSUPPORTED_TYPE, "image_mime")
        }

        val bounds = try {
            access.imageBounds(uriText)
        } catch (_: Exception) {
            null
        } ?: throw ProtocolException(FailureReason.UNSUPPORTED_TYPE, "image_bounds")
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw ProtocolException(FailureReason.UNSUPPORTED_TYPE, "image_bounds")
        }
        val pixels = bounds.width.toLong() * bounds.height.toLong()
        if (pixels > maxImagePixels) {
            throw ProtocolException(FailureReason.TOO_LARGE, "image_pixels")
        }

        val bytes = try {
            access.openStream(uriText).use { readCapped(it, maxImageBytes) }
        } catch (e: ProtocolException) {
            throw e
        } catch (_: SecurityException) {
            throw ProtocolException(FailureReason.LOCAL_READ_FAILED, "image_denied")
        } catch (_: IOException) {
            throw ProtocolException(FailureReason.LOCAL_READ_FAILED, "image_io")
        } catch (_: Exception) {
            throw ProtocolException(FailureReason.LOCAL_READ_FAILED, "image_read")
        }
        if (bytes.isEmpty()) {
            throw ProtocolException(FailureReason.LOCAL_READ_FAILED, "image_empty")
        }
        return ShareItem.Image(mime, bytes)
    }

    private fun readCapped(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(64 * 1024, limit))
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            total += read
            if (total > limit) {
                throw ProtocolException(FailureReason.TOO_LARGE, "image_stream")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun authorityOf(uri: String): String? {
        val rest = uri.substringAfter("://", "")
        if (rest.isEmpty()) return null
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@') || authority.contains(':')) return null
        return authority
    }
}
