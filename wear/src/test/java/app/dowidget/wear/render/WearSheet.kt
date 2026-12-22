package app.dowidget.wear.render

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

/** One cell of a contact sheet: a half-size picture, or the error that replaced it. */
internal class WearCell(val label: String, val sub: String, val thumb: Bitmap?, val error: String?)

internal object WearPng {
    fun write(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG encode failed for ${file.name}" }
        }
    }

    fun thumb(bitmap: Bitmap, scale: Float): Bitmap {
        val w = max(1, (bitmap.width * scale).roundToInt())
        val h = max(1, (bitmap.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}

/** A grid of round watch pictures with labels under each, so one PNG shows every case of a group. */
internal object WearSheet {
    private const val PAD = 24
    private const val GAP = 20
    private const val TITLE_H = 70
    private const val LABEL_H = 62
    private const val CELL = 227
    private const val MAX_SIDE = 7000

    fun draw(title: String, cells: List<WearCell>, columns: Int = 5): Bitmap {
        val cols = max(1, min(columns, cells.size))
        val rows = max(1, (cells.size + cols - 1) / cols)
        val fullW = PAD * 2 + cols * CELL + (cols - 1) * GAP
        val fullH = PAD * 2 + TITLE_H + rows * (CELL + LABEL_H) + (rows - 1) * GAP
        val scale = min(1f, MAX_SIDE.toFloat() / max(fullW, fullH))
        val out = Bitmap.createBitmap(
            max(1, (fullW * scale).roundToInt()), max(1, (fullH * scale).roundToInt()), Bitmap.Config.ARGB_8888,
        )
        val c = Canvas(out)
        c.drawColor(0xFFF2F2F7.toInt())
        c.scale(scale, scale)

        val titleP = paint(34f, 0xFF000000.toInt(), bold = true)
        val labelP = paint(20f, 0xFF000000.toInt(), bold = true)
        val subP = paint(17f, 0xFF6C6C70.toInt(), bold = false)
        val errP = paint(20f, 0xFFB00020.toInt(), bold = true)
        val errFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FF3B30 }

        val okN = cells.count { it.thumb != null }
        c.drawText("$title  ($okN ok, ${cells.size - okN} error)", PAD.toFloat(), PAD + 40f, titleP)

        cells.forEachIndexed { i, cell ->
            val x = PAD + (i % cols) * (CELL + GAP)
            val y = PAD + TITLE_H + (i / cols) * (CELL + LABEL_H + GAP)
            if (cell.thumb != null) {
                c.drawBitmap(cell.thumb, x.toFloat(), y.toFloat(), null)
            } else {
                c.drawOval(RectF(x.toFloat(), y.toFloat(), (x + CELL).toFloat(), (y + CELL).toFloat()), errFill)
                c.drawText("ERROR", x + 70f, y + 80f, errP)
                (cell.error ?: "").lineSequence().firstOrNull().orEmpty().chunked(20).take(4).forEachIndexed { li, part ->
                    c.drawText(part, x + 24f, y + 112f + li * 22f, subP)
                }
            }
            c.drawText(ellipsize(cell.label, labelP, CELL.toFloat()), x.toFloat(), y + CELL + 26f, labelP)
            c.drawText(ellipsize(cell.sub, subP, CELL.toFloat()), x.toFloat(), y + CELL + 50f, subP)
        }
        c.setBitmap(null)
        return out
    }

    private fun ellipsize(s: String, p: Paint, maxW: Float): String {
        if (p.measureText(s) <= maxW) return s
        var t = s
        while (t.length > 1 && p.measureText("$t…") > maxW) t = t.dropLast(1)
        return "$t…"
    }

    private fun paint(size: Float, color: Int, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}
