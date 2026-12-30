package dev.febry.tray.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes received Mac items onto Android's clipboard (and optionally saves
 * received images to Photos via MediaStore without requiring storage permissions).
 *
 * Android's ClipboardManager requires a content:// URI to copy an image, so
 * received images use a single private cache slot overwritten on the next pull
 * and wiped on unpair.
 */
internal object AndroidClipboardWriter {
    private const val CACHE_DIR_NAME = "tray_clip"

    fun copyText(context: Context, text: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        return try {
            clipboard.setPrimaryClip(ClipData.newPlainText("Tray", text))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun copyImage(context: Context, bytes: ByteArray, mime: String): Uri? {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return null
        return try {
            val dir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
            // Keep only a single slot so old received images are never accumulated.
            dir.listFiles()?.forEach { it.delete() }
            val ext = extensionForMime(mime)
            val file = File(dir, "mac_clip_${System.currentTimeMillis()}.$ext")
            file.writeBytes(bytes)
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)
            val clip = ClipData.newUri(context.contentResolver, "Tray image", uri)
            clipboard.setPrimaryClip(clip)
            uri
        } catch (_: Exception) {
            null
        }
    }

    fun clearCachedImages(context: Context) {
        try {
            File(context.cacheDir, CACHE_DIR_NAME).deleteRecursively()
        } catch (_: Exception) {
            // Ignore cleanup errors.
        }
    }

    /** Saves an image into Pictures/Tray via MediaStore (no storage permission needed on API 29+). */
    fun saveImageToPhotos(context: Context, bytes: ByteArray, mime: String): Boolean {
        val ext = extensionForMime(mime)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Tray_$stamp.$ext")
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/Tray",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (_: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            false
        }
    }

    private fun extensionForMime(mime: String): String = when (mime.lowercase()) {
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        "image/heic" -> "heic"
        else -> "png"
    }
}
