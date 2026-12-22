package app.dowidget.wear.render

import android.graphics.Bitmap
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the watch: every WearRenderRegistry case on a round 454x454 px Galaxy Watch 4 screen.
 *   complications/<name>_<state>_<type>.png  (Canvas watch-face mock with the complication texts)
 *   tiles/<tile>_<state>.png                 (real ProtoLayout tiles renderer)
 *   screens/<screen>_<state>.png             (Compose app screens in a real Activity window)
 * plus _sheet_<group>.png contact sheets, _index.txt and _summary.txt ("N ok, M failed").
 *
 * This test never fails because of a render: each case has its own try/catch, failures go to the summary and to
 * <name>.error.txt with the stack trace, so CI always keeps whatever did render.
 * Run: ./gradlew :wear:testDebugUnitTest --tests '*WearRenderTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = WEAR_QUALIFIERS)
class WearRenderTest {

    private class Line(val ok: Boolean, val text: String)

    private class Tally {
        var ok = 0
        var failed = 0
        var skipped = 0
    }

    private val index = mutableListOf<Line>()
    private val notes = mutableListOf<String>()
    private val modes = mutableMapOf<String, Int>()
    private val tallies = linkedMapOf<String, Tally>()
    private var started = 0L

    @Test
    fun renderAll() {
        started = System.currentTimeMillis()
        val outDir = renderDir()
        runCatching { outDir.deleteRecursively() }
        outDir.mkdirs()
        val harness = WearRenderHarness()

        try {
            renderComplications(outDir, harness)
        } catch (t: Throwable) {
            note("complications group crashed", t)
        }
        try {
            renderTiles(outDir, harness)
        } catch (t: Throwable) {
            note("tiles group crashed", t)
        } finally {
            runCatching { harness.close() }
        }
        try {
            renderScreens(outDir, harness)
        } catch (t: Throwable) {
            note("screens group crashed", t)
        } finally {
            runCatching { harness.close() }
        }

        writeSummary(outDir, harness)
    }

    // ------------------------------------------------------------------ groups

    private fun renderComplications(outDir: File, harness: WearRenderHarness) {
        val group = "complications"
        val dir = File(outDir, group).apply { mkdirs() }
        val cases = load(group) { WearRenderRegistry.complications }
        val cells = mutableListOf<WearCell>()
        val ctx = RuntimeEnvironment.getApplication()
        for (case in cases) {
            val name = "${safe(case.complication)}_${safe(case.state)}_${safe(case.type)}"
            val sub = listOfNotNull(case.title, case.text).joinToString(" | ")
            renderOne(group, dir, name, "${case.complication}/${case.state}", "${case.type}: $sub", cells) {
                WearRenderHarness.Shot(harness.roundMask(WatchFaceMock.draw(ctx, case)), "canvas")
            }
        }
        sheet(outDir, group, "Complications (watch-face mock)", cells)
    }

    private fun renderTiles(outDir: File, harness: WearRenderHarness) {
        val group = "tiles"
        val dir = File(outDir, group).apply { mkdirs() }
        val cases = WearSmoke.tiles + load(group) { WearRenderRegistry.tiles }
        val cells = mutableListOf<WearCell>()
        for (case in cases) {
            val name = "${safe(case.tile)}_${safe(case.state)}"
            renderOne(group, dir, name, case.tile, case.state, cells) { harness.renderTile(case) }
        }
        TileInflater.lastPath?.let { notes += "tiles renderer entry point: $it" }
        sheet(outDir, group, "Tiles (TileRenderer)", cells)
    }

    private fun renderScreens(outDir: File, harness: WearRenderHarness) {
        val group = "screens"
        val dir = File(outDir, group).apply { mkdirs() }
        val cases = WearSmoke.screens + load(group) { WearRenderRegistry.screens }
        val cells = mutableListOf<WearCell>()
        for (case in cases) {
            val name = "${safe(case.screen)}_${safe(case.state)}"
            renderOne(group, dir, name, case.screen, case.state, cells) { harness.renderScreen(case.content) }
        }
        sheet(outDir, group, "App screens (Compose)", cells)
    }

    // ------------------------------------------------------------------ one case

    private fun renderOne(
        group: String,
        dir: File,
        name: String,
        label: String,
        sub: String,
        cells: MutableList<WearCell>,
        draw: () -> WearRenderHarness.Shot,
    ) {
        val tally = tallies.getOrPut(group) { Tally() }
        if (System.currentTimeMillis() - started > TIME_BUDGET_MS) {
            tally.skipped++
            cells += WearCell(label, sub, null, "skipped: time budget used up")
            index += Line(false, "SKIP $group/$name: time budget used up")
            return
        }
        try {
            val shot = draw()
            WearPng.write(shot.bitmap, File(dir, "$name.png"))
            cells += WearCell(label, sub, WearPng.thumb(shot.bitmap, THUMB_SCALE), null)
            shot.bitmap.recycle()
            modes[shot.mode] = (modes[shot.mode] ?: 0) + 1
            tally.ok++
            index += Line(true, "OK   $group/$name.png ${shot.mode}")
        } catch (t: Throwable) {
            tally.failed++
            t.printStackTrace()
            val trace = t.stackTraceToString()
            runCatching { File(dir, "$name.error.txt").writeText("group=$group case=$name\n\n$trace") }
            cells += WearCell(label, sub, null, "${t.javaClass.simpleName}: ${t.message}")
            index += Line(
                false,
                "ERR  $group/$name: ${t.javaClass.simpleName}: ${t.message?.lineSequence()?.firstOrNull()}",
            )
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Reads one registry list; if the owner's object throws while loading, the group is recorded and skipped. */
    private fun <T> load(group: String, get: () -> List<T>): List<T> = try {
        get().also { if (it.isEmpty()) notes += "$group: registry list is empty (still a stub?)" }
    } catch (t: Throwable) {
        t.printStackTrace()
        tallies.getOrPut(group) { Tally() }.failed++
        index += Line(false, "ERR  $group/<registry>: ${t.javaClass.simpleName}: ${t.message?.lineSequence()?.firstOrNull()}")
        note("$group registry failed to load", t)
        emptyList()
    }

    private fun sheet(outDir: File, group: String, title: String, cells: List<WearCell>) {
        try {
            if (cells.isNotEmpty()) {
                val bmp = WearSheet.draw(title, cells)
                WearPng.write(bmp, File(outDir, "_sheet_$group.png"))
                bmp.recycle()
            }
        } catch (t: Throwable) {
            note("contact sheet for $group failed", t)
        } finally {
            cells.forEach { it.thumb?.let { b: Bitmap -> runCatching { b.recycle() } } }
        }
    }

    private fun note(what: String, t: Throwable) {
        t.printStackTrace()
        notes += "$what: ${t.stackTraceToString()}"
    }

    private fun writeSummary(outDir: File, harness: WearRenderHarness) {
        val ok = tallies.values.sumOf { it.ok }
        val failed = tallies.values.sumOf { it.failed }
        val skipped = tallies.values.sumOf { it.skipped }
        val seconds = (System.currentTimeMillis() - started) / 1000
        harness.windowFailure?.let { notes += "window capture (PixelCopy) fell back to software at least once:\n$it" }
        harness.activityNote?.let { notes += it }
        val summary = buildString {
            appendLine("DoWidget watch renders: $ok ok, $failed failed, $skipped skipped, ${seconds}s")
            appendLine(
                "per group (ok/failed/skipped): " +
                    tallies.entries.joinToString(", ") { (g, t) -> "$g ${t.ok}/${t.failed}/${t.skipped}" },
            )
            appendLine("capture modes: $modes  (hw = HardwareRenderer via PixelCopy, sw = View.draw fallback, canvas = mock face)")
            appendLine("qualifiers: $WEAR_QUALIFIERS; ${harness.describeDisplay()}")
            appendLine("canvas ${WearRenderHarness.SIZE_PX}x${WearRenderHarness.SIZE_PX} px, black outside the circle, grey bezel ring; smoke cases are named _smoke")
            if (notes.isNotEmpty()) {
                appendLine()
                appendLine("notes:")
                notes.forEach { appendLine(it.take(6000)) }
            }
            val errors = index.filter { !it.ok }
            if (errors.isNotEmpty()) {
                appendLine()
                appendLine("errors (full traces in <group>/<name>.error.txt):")
                errors.take(80).forEach { appendLine(it.text) }
            }
        }
        runCatching { File(outDir, "_index.txt").writeText(index.joinToString("\n") { it.text } + "\n") }
        runCatching { File(outDir, "_summary.txt").writeText(summary) }
        println(summary)
    }

    private fun renderDir(): File {
        val prop = System.getProperty("dowidget.renderDir")
        return if (!prop.isNullOrBlank()) File(prop) else File("build/renders")
    }

    private fun safe(s: String): String = s.replace(Regex("[^A-Za-z0-9._-]"), "-")

    private companion object {
        /** Stop starting new renders after this, so the summary is written well inside CI's 12-minute step. */
        const val TIME_BUDGET_MS = 7L * 60L * 1000L
        const val THUMB_SCALE = 0.5f
    }
}
