package app.dowidget.widgets.kartu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import java.io.File
import java.io.InputStream
import kotlin.math.min

/**
 * The profile photo for the Kartu card, decoded HERE, in the app process.
 *
 * Bug fixed (round 2): the photo is stored as an app-private file:// uri (ProfileImages). The launcher process cannot read
 * that path, so it must never be handed to the widget as a uri. We decode it ourselves (file path or content uri with the
 * app's persisted grant), downsample to [SIZE_PX], crop a circle (works before Android 12, where Glance cannot round an
 * image) and pass the small bitmap to Glance with ImageProvider(Bitmap). Never throws; a bad file just gives null.
 */
internal object KartuAvatar {
    const val SIZE_PX = 128

    @Volatile private var cache: Pair<String, Bitmap?>? = null

    fun load(context: Context, uri: String?): Bitmap? {
        if (uri.isNullOrBlank()) return null
        cache?.let { if (it.first == uri) return it.second }
        val bmp = try {
            decode(context, uri)?.let { circle(it) }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
        cache = uri to bmp
        return bmp
    }

    private fun open(context: Context, uri: String): InputStream? {
        val u = Uri.parse(uri)
        return when (u.scheme) {
            "file" -> u.path?.let { File(it) }?.takeIf { it.canRead() }?.inputStream()
            null, "" -> File(uri).takeIf { it.canRead() }?.inputStream()
            "content", "android.resource" -> context.contentResolver.openInputStream(u)
            else -> null
        }
    }

    private fun decode(context: Context, uri: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val first = open(context, uri) ?: return null
        first.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE_PX) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val second = open(context, uri) ?: return null
        return second.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** Centre-crops [src] to a circle of SIZE_PX with transparent corners. Recycles [src]. */
    private fun circle(src: Bitmap): Bitmap {
        val px = SIZE_PX
        val side = min(src.width, src.height)
        val left = (src.width - side) / 2
        val top = (src.height - side) / 2
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawCircle(px / 2f, px / 2f, px / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(src, Rect(left, top, left + side, top + side), Rect(0, 0, px, px), paint)
        src.recycle()
        return out
    }
}
