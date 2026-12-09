package dev.febry.tray.share

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.IOException
import java.io.InputStream

/** ContentResolver-backed implementation of the testable [ContentAccess] seam. */
class AndroidContentAccess(context: Context) : ContentAccess {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override fun declaredType(uri: String): String? = try {
        resolver.getType(Uri.parse(uri))
    } catch (_: Exception) {
        null
    }

    override fun openStream(uri: String): InputStream {
        return resolver.openInputStream(Uri.parse(uri)) ?: throw IOException("no stream")
    }

    override fun imageBounds(uri: String): PixelSize? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            resolver.openInputStream(Uri.parse(uri))?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return null
        } catch (_: OutOfMemoryError) {
            return null
        } catch (_: Exception) {
            return null
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return PixelSize(options.outWidth, options.outHeight)
    }
}
