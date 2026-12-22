package app.dowidget.widgets.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One cell of a widget's contact sheet: a downscaled picture, or the error that replaced it. */
internal class SheetCell(
    val state: String,
    val night: Boolean,
    val column: String,      // e.g. "4x2 samsung"
    val columnSub: String,   // e.g. "357×189 dp"
    val thumb: Bitmap?,
    val error: String?,
)

internal object Png {
    fun write(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG encode failed for ${file.name}" }
        }
    }

    /** Smaller copy for the contact sheet (the full-size PNG is written separately). */
    fun thumb(bitmap: Bitmap, scale: Float): Bitmap {
        if (scale >= 1f) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val w = max(1, (bitmap.width * scale).roundToInt())
        val h = max(1, (bitmap.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}

/**
 * Draws one PNG per widget: rows = state x {light, dark}, columns = size bucket x variant, in the order given.
 * Labels on top and left so the main session can scan every layout of a widget at once.
 */
internal object ContactSheet {
    private const val MAX_SIDE = 7000
    private const val PAD = 16
    private const val GAP = 14
    private const val LABEL_W = 230
    private const val HEADER_H = 92
    private const val TITLE_H = 64

    fun draw(widget: String, cells: List<SheetCell>, columns: List<Pair<String, String>>): Bitmap {
        val rows = cells.map { it.state to it.night }.distinct()
        val cellAt = cells.associateBy { Triple(it.state, it.night, it.column) }
        val errBox = 160

        val colW = columns.map { (col, _) ->
            max(150, rows.maxOfOrNull { (s, n) -> cellAt[Triple(s, n, col)]?.let { it.thumb?.width ?: errBox } ?: 0 } ?: 0)
        }
        val rowH = rows.map { (s, n) ->
            max(60, columns.maxOfOrNull { (col, _) -> cellAt[Triple(s, n, col)]?.let { it.thumb?.height ?: errBox } ?: 0 } ?: 0)
        }
        val fullW = PAD + LABEL_W + colW.sumOf { it + GAP } + PAD
        val fullH = PAD + TITLE_H + HEADER_H + rowH.sumOf { it + GAP } + PAD
        val scale = min(1f, MAX_SIDE.toFloat() / max(fullW, fullH))
        val out = Bitmap.createBitmap(
            max(1, (fullW * scale).roundToInt()), max(1, (fullH * scale).roundToInt()), Bitmap.Config.ARGB_8888,
        )
        val c = Canvas(out)
        c.drawColor(0xFFFFFFFF.toInt())
        c.scale(scale, scale)

        val title = textPaint(40f, 0xFF000000.toInt(), bold = true)
        val head = textPaint(24f, 0xFF000000.toInt(), bold = true)
        val sub = textPaint(20f, 0xFF6C6C70.toInt(), bold = false)
        val errText = textPaint(20f, 0xFFB00020.toInt(), bold = true)
        val errFill = Paint().apply { color = 0x22FF3B30 }
        val line = Paint().apply { color = 0xFFE5E5EA.toInt() }
        val darkBand = Paint().apply { color = 0xFF1C1C1E.toInt() }

        c.drawText("$widget  (${cells.count { it.thumb != null }} ok, ${cells.count { it.error != null }} error)", PAD.toFloat(), PAD + 44f, title)

        var x = PAD + LABEL_W
        val headerTop = PAD + TITLE_H
        columns.forEachIndexed { i, (col, colSub) ->
            c.drawText(col, x.toFloat(), headerTop + 34f, head)
            c.drawText(colSub, x.toFloat(), headerTop + 64f, sub)
            x += colW[i] + GAP
        }

        var y = PAD + TITLE_H + HEADER_H
        rows.forEachIndexed { r, (state, night) ->
            c.drawRect(PAD.toFloat(), (y - GAP / 2).toFloat(), (fullW - PAD).toFloat(), (y - GAP / 2 + 2).toFloat(), line)
            if (night) c.drawRect(PAD.toFloat(), y.toFloat(), (PAD + 10).toFloat(), (y + rowH[r]).toFloat(), darkBand)
            c.drawText(state, (PAD + 18).toFloat(), y + 32f, head)
            c.drawText(if (night) "dark" else "light", (PAD + 18).toFloat(), y + 60f, sub)
            var cx = PAD + LABEL_W
            columns.forEachIndexed { i, (col, _) ->
                val cell = cellAt[Triple(state, night, col)]
                if (cell?.thumb != null) {
                    c.drawBitmap(cell.thumb, cx.toFloat(), y.toFloat(), null)
                } else if (cell != null) {
                    c.drawRect(RectF(cx.toFloat(), y.toFloat(), (cx + errBox).toFloat(), (y + errBox).toFloat()), errFill)
                    c.drawText("ERROR", (cx + 10).toFloat(), y + 34f, errText)
                    val msg = (cell.error ?: "").lineSequence().firstOrNull().orEmpty()
                    wrap(msg, 13).take(5).forEachIndexed { li, part ->
                        c.drawText(part, (cx + 10).toFloat(), y + 62f + li * 22f, sub)
                    }
                }
                cx += colW[i] + GAP
            }
            y += rowH[r] + GAP
        }
        c.setBitmap(null)
        return out
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun wrap(s: String, width: Int): List<String> {
        if (s.isEmpty()) return emptyList()
        return s.chunked(width)
    }
}
