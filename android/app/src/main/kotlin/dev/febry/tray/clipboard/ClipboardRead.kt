package dev.febry.tray.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.ProtocolException
import dev.febry.tray.share.AndroidContentAccess
import dev.febry.tray.share.ShareReader

/** Result of reading the system clipboard while Tray has window focus. */
internal sealed interface ClipboardRead {
    data class Text(val text: String) : ClipboardRead
    data class Image(val bytes: ByteArray, val mime: String) : ClipboardRead
    data object Empty : ClipboardRead
    data object Sensitive : ClipboardRead
    data object Unsupported : ClipboardRead
    data object TooLarge : ClipboardRead
}

/**
 * Pure classification kept separate from Android's clipboard service so the
 * sensitive, blank and size rules can be unit tested on the JVM.
 */
internal object ClipboardTextPolicy {
    fun classify(
        text: String?,
        sensitive: Boolean,
        maxBytes: Int = Protocol.MAX_TEXT_BYTES,
    ): ClipboardRead {
        if (sensitive) return ClipboardRead.Sensitive
        if (text == null) return ClipboardRead.Unsupported
        if (text.isBlank()) return ClipboardRead.Empty
        if (text.toByteArray(Protocol.UTF_8).size > maxBytes) return ClipboardRead.TooLarge
        return ClipboardRead.Text(text)
    }
}

/**
 * Reads copied text or a copied image URI from the clipboard of a focused Tray
 * window. Android 10+ only lets the focused app or the default keyboard read
 * the clipboard, so this is called on an explicit Send tap rather than from a
 * background listener.
 */
internal object ClipboardReader {
    private const val SENSITIVE_EXTRA = "android.content.extra.IS_SENSITIVE"

    fun read(context: Context): ClipboardRead {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
            ?: return ClipboardRead.Empty
        val description = try {
            clipboard.primaryClipDescription
        } catch (_: SecurityException) {
            return ClipboardRead.Empty
        }
        val sensitive = description?.extras
            ?.getBoolean(SENSITIVE_EXTRA, false) == true
        if (sensitive) return ClipboardRead.Sensitive

        val clip = try {
            clipboard.primaryClip
        } catch (_: SecurityException) {
            return ClipboardRead.Empty
        } ?: return ClipboardRead.Empty
        val item = clip.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return ClipboardRead.Empty

        val uri = item.uri
        if (uri != null) {
            val imageMime = firstImageMime(description)
            val reader = ShareReader(
                access = AndroidContentAccess(context),
                ownAuthorities = setOf(
                    "${context.packageName}.fileprovider",
                    context.packageName,
                ),
            )
            try {
                val read = reader.readImage(uri.toString(), imageMime)
                return ClipboardRead.Image(read.bytes, read.mime)
            } catch (e: ProtocolException) {
                if (e.reason == FailureReason.TOO_LARGE) return ClipboardRead.TooLarge
                // Fall through to text if this URI wasn't an image clip.
            } catch (_: Exception) {
                // Fall through to text if this URI wasn't an image clip.
            }
        }

        val text = item.text?.toString()
            ?: if (isTextClip(description)) {
                item.coerceToText(context)?.toString()
            } else {
                null
            }
        return ClipboardTextPolicy.classify(text, sensitive = false)
    }

    private fun isTextClip(description: ClipDescription?): Boolean {
        if (description == null) return true
        for (index in 0 until description.mimeTypeCount) {
            if (description.getMimeType(index)?.startsWith("text/", ignoreCase = true) == true) {
                return true
            }
        }
        return false
    }

    private fun firstImageMime(description: ClipDescription?): String? {
        if (description == null) return null
        for (index in 0 until description.mimeTypeCount) {
            val mime = description.getMimeType(index)
            if (mime != null && mime.startsWith("image/", ignoreCase = true)) {
                return mime.lowercase()
            }
        }
        return null
    }
}
