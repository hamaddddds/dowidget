package app.dowidget.widgets.render

import android.graphics.Bitmap
import app.dowidget.widgets.WidgetSize
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every RenderCase (RenderRegistry.all + a smoke case) at every size bucket x size variant x {light, dark}
 * to widgets/build/renders/<widget>/<state>_<bucket>_<variant>_<light|dark>.png, plus a contact sheet per widget
 * (renders/_sheet_<widget>.png), an index and a summary. One failing render never stops the others: it leaves
 * <name>.error.txt instead. The test fails only if every render failed, so CI still ships the APK.
 *
 * SDK 36 = Android 16, ham's phone. (Robolectric 4.18.1 also knows 37, but 36 matches the device.)
 * Run: ./gradlew :widgets:testDebugUnitTest --tests '*WidgetRenderTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = RENDER_QUALIFIERS)
class WidgetRenderTest {

    private val thumbScale = 0.5f

    private class Line(val ok: Boolean, val text: String)

    @Test
    fun renderAll() {
        val outDir = renderDir()
        outDir.deleteRecursively()
        outDir.mkdirs()

        val index = mutableListOf<Line>()
        val notes = mutableListOf<String>()
        val cases = loadCases(outDir, notes)
        val harness = RenderHarness()
        var ok = 0
        var failed = 0
        val modes = mutableMapOf<String, Int>()
        val started = System.currentTimeMillis()
        val timeouts = mutableMapOf<String, Int>()
        var skipped = 0

        try {
            for ((widget, widgetCases) in cases.groupBy { it.widget }) {
                val dir = File(outDir, safe(widget))
                dir.mkdirs()
                val cells = mutableListOf<SheetCell>()
                val columns = linkedSetOf<Pair<String, String>>()
                for (night in listOf(false, true)) {
                    val modeName = if (night) "dark" else "light"
                    try {
                        harness.setNight(night)
                    } catch (t: Throwable) {
                        notes += "setNight($night) failed: ${t.stackTraceToString()}"
                    }
                    for (case in widgetCases) {
                        val buckets = runCatching { case.sizes }.getOrElse { WidgetSize.entries.toList() }
                        for (bucket in WidgetSize.entries.filter { it in buckets }) {
                            val variants = RenderSizes[bucket].orEmpty()
                            for ((variant, size) in variants) {
                                val bucketName = bucket.name.removePrefix("S")
                                val name = "${safe(case.state)}_${bucketName}_${variant}_$modeName"
                                val column = "$bucketName $variant"
                                val columnSub = "${size.width.value.toInt()}×${size.height.value.toInt()} dp"
                                columns += column to columnSub
                                val stateKey = "$widget/${case.state}"
                                val overBudget = System.currentTimeMillis() - started > TIME_BUDGET_MS
                                if (overBudget || (timeouts[stateKey] ?: 0) >= 2) {
                                    skipped++
                                    val why = if (overBudget) "time budget used up" else "2 earlier renders of this state timed out"
                                    cells += SheetCell(case.state, night, column, columnSub, null, "skipped: $why")
                                    index += Line(false, "SKIP $widget/$name: $why")
                                    continue
                                }
                                try {
                                    val rv = harness.compose(size, case.content)
                                    val shot = harness.capture(rv, size, night)
                                    Png.write(shot.bitmap, File(dir, "$name.png"))
                                    cells += SheetCell(case.state, night, column, columnSub, Png.thumb(shot.bitmap, thumbScale), null)
                                    shot.bitmap.recycle()
                                    modes[shot.mode] = (modes[shot.mode] ?: 0) + 1
                                    ok++
                                    index += Line(true, "OK   $widget/$name.png ${shot.mode}")
                                } catch (t: Throwable) {
                                    failed++
                                    if (t is RenderTimeoutException) timeouts[stateKey] = (timeouts[stateKey] ?: 0) + 1
                                    val trace = t.stackTraceToString()
                                    runCatching {
                                        File(dir, "$name.error.txt").writeText(
                                            "widget=$widget state=${case.state} bucket=$bucketName variant=$variant " +
                                                "size=$columnSub mode=$modeName\n\n$trace",
                                        )
                                    }
                                    cells += SheetCell(case.state, night, column, columnSub, null, "${t.javaClass.simpleName}: ${t.message}")
                                    index += Line(false, "ERR  $widget/$name: ${t.javaClass.simpleName}: ${t.message?.lineSequence()?.firstOrNull()}")
                                }
                            }
                        }
                    }
                }
                try {
                    val sheet = ContactSheet.draw(widget, cells, columns.toList())
                    Png.write(sheet, File(outDir, "_sheet_${safe(widget)}.png"))
                    sheet.recycle()
                } catch (t: Throwable) {
                    notes += "contact sheet for $widget failed: ${t.stackTraceToString()}"
                }
                cells.forEach { it.thumb?.let { b: Bitmap -> b.recycle() } }
            }
        } finally {
            harness.close()
        }

        val seconds = (System.currentTimeMillis() - started) / 1000
        harness.windowFailure?.let { notes += "window capture fell back to software at least once:\n$it" }
        val summary = buildString {
            appendLine("DoWidget widget renders: $ok ok, $failed failed, $skipped skipped, ${cases.size} cases, ${seconds}s")
            appendLine("capture modes: $modes  (hw = HardwareRenderer, outlines/corners exact; sw = software, corners approximated)")
            appendLine("density: ${harness.density} (${RenderHarness.QUALIFIERS}), margin ${RenderHarness.MARGIN_DP} dp of checker wallpaper around each widget")
            val perWidget = cases.groupBy { it.widget }.keys.joinToString(", ") { w ->
                val okN = index.count { it.ok && it.text.startsWith("OK   $w/") }
                val errN = index.count { !it.ok && (it.text.startsWith("ERR  $w/") || it.text.startsWith("SKIP $w/")) }
                "$w $okN/${okN + errN}"
            }
            appendLine("per widget (ok/total): $perWidget")
            if (notes.isNotEmpty()) {
                appendLine()
                appendLine("notes:")
                notes.forEach { appendLine(it.take(4000)) }
            }
            val errors = index.filter { !it.ok }
            if (errors.isNotEmpty()) {
                appendLine()
                appendLine("errors (first 60; full traces in <widget>/<name>.error.txt):")
                errors.take(60).forEach { appendLine(it.text) }
            }
        }
        File(outDir, "_index.txt").writeText(index.joinToString("\n") { it.text } + "\n")
        File(outDir, "_summary.txt").writeText(summary)
        println(summary)

        assertTrue("All $failed renders failed; see build/renders/_summary.txt", ok > 0)
    }

    /** RenderRegistry.all, or (if it throws) each widget's XxxRender loaded on its own so one bad object can't hide the rest. */
    private fun loadCases(outDir: File, notes: MutableList<String>): List<RenderCase> {
        val out = mutableListOf<RenderCase>()
        out += SmokeRender.cases
        try {
            out += RenderRegistry.all
        } catch (t: Throwable) {
            notes += "RenderRegistry.all threw, loading each XxxRender separately: ${t.stackTraceToString()}"
            for (fqcn in KNOWN_RENDERS) {
                try {
                    out += loadRenderObject(fqcn)
                } catch (e: Throwable) {
                    val trace = e.stackTraceToString()
                    notes += "$fqcn failed to load: ${e.javaClass.simpleName}: ${e.message}"
                    runCatching { File(outDir, "_load_${fqcn.substringAfterLast('.')}.error.txt").writeText(trace) }
                }
            }
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun loadRenderObject(fqcn: String): List<RenderCase> {
        val cls = Class.forName(fqcn)
        val instance = cls.getField("INSTANCE").get(null)
        val getter = (cls.methods + cls.declaredMethods).firstOrNull {
            it.parameterCount == 0 && (it.name == "getCases" || it.name.startsWith("getCases$"))
        } ?: error("$fqcn has no cases property")
        getter.isAccessible = true
        return getter.invoke(instance) as List<RenderCase>
    }

    private fun renderDir(): File {
        val prop = System.getProperty("dowidget.renderDir")
        return if (!prop.isNullOrBlank()) File(prop) else File("build/renders")
    }

    private fun safe(s: String): String = s.replace(Regex("[^A-Za-z0-9._-]"), "-")

    private companion object {
        /** Stop starting new renders after this, so the summary is always written inside CI's 15-minute step. */
        const val TIME_BUDGET_MS = 8L * 60L * 1000L

        val KNOWN_RENDERS = listOf(
            "app.dowidget.widgets.krl.KrlRender",
            "app.dowidget.widgets.stack.TumpukRender",
            "app.dowidget.widgets.payung.PayungRender",
            "app.dowidget.widgets.tj.TjRender",
            "app.dowidget.widgets.makan.MakanRender",
            "app.dowidget.widgets.ongkos.OngkosRender",
            "app.dowidget.widgets.udara.UdaraRender",
            "app.dowidget.widgets.libur.LiburRender",
            "app.dowidget.widgets.gempa.GempaRender",
            "app.dowidget.widgets.kartu.KartuRender",
        )
    }
}
