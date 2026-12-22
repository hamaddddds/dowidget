package app.dowidget.wear.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import app.dowidget.wear.core.WatchModel
import app.dowidget.wear.core.WearColors
import kotlin.math.cos
import kotlin.math.sin

/**
 * A plain watch face drawn with Canvas (no real watch face exists in a test): black dial, hour ticks, the render
 * clock, and one complication slot showing what a [ComplicationCase] would put on a face:
 * SHORT_TEXT = round slot (title over text), RANGED_VALUE = round slot with a progress arc,
 * LONG_TEXT = wide pill, SMALL_IMAGE / *IMAGE = round slot with the solid icon. Unknown types draw as a pill.
 */
internal object WatchFaceMock {
    private const val S = WearRenderHarness.SIZE_PX
    private val C = S / 2f

    private val ground = WearColors.Ground.toInt()
    private val surface = WearColors.Surface.toInt()
    private val surface2 = WearColors.Surface2.toInt()
    private val accent = WearColors.KrlBlueBright.toInt()
    private val ink = WearColors.Ink.toInt()
    private val ink2 = WearColors.Ink2.toInt()
    private val ink3 = WearColors.Ink3.toInt()

    fun draw(context: Context, case: ComplicationCase): Bitmap {
        val out = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(ground)
        dial(c)
        clock(c)
        val type = case.type.uppercase()
        when {
            type == "SHORT_TEXT" -> roundSlot(c, case, ranged = false)
            type == "RANGED_VALUE" -> roundSlot(c, case, ranged = true)
            type.contains("IMAGE") || type == "ICON" -> imageSlot(context, c, case)
            else -> pill(c, case)
        }
        val label = text(15f, ink3, bold = false)
        drawFit(c, case.type, C, 418f, label, 220f, 15f, 10f)
        c.setBitmap(null)
        return out
    }

    private fun dial(c: Canvas) {
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = surface2; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        val major = Paint(tick).apply { color = ink3; strokeWidth = 5f }
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0 - 90.0)
            val r1 = C - 14f
            val r2 = if (i % 3 == 0) C - 40f else C - 28f
            c.drawLine(
                C + (r1 * cos(a)).toFloat(), C + (r1 * sin(a)).toFloat(),
                C + (r2 * cos(a)).toFloat(), C + (r2 * sin(a)).toFloat(),
                if (i % 3 == 0) major else tick,
            )
        }
    }

    private fun clock(c: Canvas) {
        val time = runCatching { WatchModel.clock(WearRenderClock.NOW) }.getOrDefault("12.20")
        c.drawText("SEL 22", C, 96f, text(22f, ink2, bold = true))
        c.drawText(time, C, 190f, text(92f, ink, bold = true))
    }

    private fun roundSlot(c: Canvas, case: ComplicationCase, ranged: Boolean) {
        val cy = 300f
        val r = 74f
        c.drawCircle(C, cy, r, fill(surface))
        if (ranged) {
            val v = normalized(case.rangedValue)
            val box = RectF(C - r + 6f, cy - r + 6f, C + r - 6f, cy + r - 6f)
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 8f; color = surface2; strokeCap = Paint.Cap.ROUND
            }
            c.drawArc(box, 0f, 360f, false, track)
            if (v > 0f) c.drawArc(box, -90f, 360f * v, false, Paint(track).apply { color = accent })
        }
        val title = case.title?.takeIf { it.isNotBlank() }
        val maxW = 2 * r - 34f
        if (title != null) {
            drawFit(c, title, C, cy - 14f, text(22f, ink2, bold = true), maxW, 22f, 12f)
            drawFit(c, case.text, C, cy + 26f, text(38f, ink, bold = true), maxW, 38f, 14f)
        } else {
            drawFit(c, case.text, C, cy + 14f, text(40f, ink, bold = true), maxW, 40f, 14f)
        }
    }

    private fun pill(c: Canvas, case: ComplicationCase) {
        val box = RectF(62f, 258f, S - 62f, 342f)
        c.drawRoundRect(box, 42f, 42f, fill(surface))
        val maxW = box.width() - 52f
        val title = case.title?.takeIf { it.isNotBlank() }
        if (title != null) {
            drawFit(c, title, C, 292f, text(21f, ink2, bold = true), maxW, 21f, 12f)
            drawFit(c, case.text, C, 326f, text(30f, ink, bold = true), maxW, 30f, 12f)
        } else {
            drawFit(c, case.text, C, 311f, text(32f, ink, bold = true), maxW, 32f, 12f)
        }
        case.rangedValue?.let { v ->
            val p = normalized(v)
            val bar = RectF(box.left + 30f, box.bottom - 12f, box.right - 30f, box.bottom - 7f)
            c.drawRoundRect(bar, 3f, 3f, fill(surface2))
            c.drawRoundRect(RectF(bar.left, bar.top, bar.left + bar.width() * p, bar.bottom), 3f, 3f, fill(accent))
        }
    }

    private fun imageSlot(context: Context, c: Canvas, case: ComplicationCase) {
        val cy = 296f
        val r = 64f
        c.drawCircle(C, cy, r, fill(surface))
        val drawn = runCatching {
            val id = if (case.complication.contains("kmt", ignoreCase = true)) {
                app.dowidget.wear.R.drawable.ic_card_solid
            } else {
                app.dowidget.wear.R.drawable.ic_train_solid
            }
            val d = context.getDrawable(id)!!.mutate()
            d.setTint(accent)
            val half = 38
            d.setBounds((C - half).toInt(), (cy - half).toInt(), (C + half).toInt(), (cy + half).toInt())
            d.draw(c)
            true
        }.getOrDefault(false)
        if (!drawn) drawFit(c, "IMG", C, cy + 12f, text(32f, ink3, bold = true), 2 * r - 20f, 32f, 12f)
        val caption = listOfNotNull(case.title?.takeIf { it.isNotBlank() }, case.text.takeIf { it.isNotBlank() })
            .joinToString(" · ")
        if (caption.isNotEmpty()) drawFit(c, caption, C, cy + r + 36f, text(22f, ink2, bold = true), 260f, 22f, 12f)
    }

    /** Ranged values are 0..1 by contract; a 0..100 value is accepted too. */
    private fun normalized(v: Float?): Float {
        val x = v ?: return 0f
        if (x.isNaN()) return 0f
        return (if (x > 1f) x / 100f else x).coerceIn(0f, 1f)
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }

    private fun text(size: Float, color: Int, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        textAlign = Paint.Align.CENTER
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    /** Shrinks the text until it fits [maxW]; past [min] it is cut with an ellipsis, like a face would. */
    private fun drawFit(c: Canvas, s: String, x: Float, y: Float, p: Paint, maxW: Float, start: Float, min: Float) {
        p.textSize = start
        while (p.textSize > min && p.measureText(s) > maxW) p.textSize -= 1f
        var t = s
        if (p.measureText(t) > maxW) {
            while (t.length > 1 && p.measureText("$t…") > maxW) t = t.dropLast(1)
            t = "$t…"
        }
        c.drawText(t, x, y, p)
    }
}
