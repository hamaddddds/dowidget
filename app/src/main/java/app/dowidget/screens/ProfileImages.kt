package app.dowidget.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Copies a picked photo into app storage, downscaled (max side [maxPx]) and upright, and returns a file:// uri.
 * App-private files work for Coil in the app and for widgets (which decode in the app process), and survive
 * the photo picker's temporary grant. Falls back to a persisted grant on the original uri.
 */
internal object ProfileImages {
    suspend fun import(context: Context, source: Uri, kind: String, maxPx: Int): String? = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "profile").apply { mkdirs() }
        val bitmap = try {
            decode(context, source, maxPx)
        } catch (e: Exception) {
            null
        }
        if (bitmap == null) {
            return@withContext persistFallback(context, source)
        }
        val file = File(dir, "${kind}_${System.currentTimeMillis()}.jpg")
        val ok = try {
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        } catch (e: Exception) {
            false
        } finally {
            // Free the pixels now instead of waiting for GC (picker photos can be several MB).
            bitmap.recycle()
        }
        if (!ok) {
            file.delete()
            return@withContext persistFallback(context, source)
        }
        dir.listFiles()?.forEach { f -> if (f.name.startsWith(kind + "_") && f.name != file.name) f.delete() }
        Uri.fromFile(file).toString()
    }

    /** Deletes stored copies of one kind ("banner" or "avatar"). */
    suspend fun clear(context: Context, kind: String) = withContext(Dispatchers.IO) {
        File(context.filesDir, "profile").listFiles()?.forEach { f -> if (f.name.startsWith(kind + "_")) f.delete() }
        Unit
    }

    private fun persistFallback(context: Context, source: Uri): String? = try {
        context.contentResolver.takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        source.toString()
    } catch (e: Exception) {
        null
    }

    private fun decode(context: Context, uri: Uri, maxPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            // ImageDecoder applies EXIF rotation itself.
            return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val longest = maxOf(w, h)
                if (longest > maxPx && w > 0 && h > 0) {
                    val s = maxPx.toFloat() / longest
                    decoder.setTargetSize((w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val rotation = try {
            resolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) {
            0f
        }
        val longest = maxOf(bmp.width, bmp.height)
        val scale = if (longest > maxPx) maxPx.toFloat() / longest else 1f
        if (rotation != 0f || scale != 1f) {
            val m = Matrix().apply {
                postScale(scale, scale)
                postRotate(rotation)
            }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return bmp
    }
}
