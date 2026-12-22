package app.dowidget.widgets.makan

import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.Meals
import app.dowidget.widgets.render.RenderCase

/**
 * Render cases for CI: the real Glance content [MakanContent] with a fixed meal state (built directly, so the
 * pictures don't depend on the test machine's time zone). Default meal times 07.00 / 12.00 / 19.00.
 */
internal object MakanRender {
    val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)

    private val slots = listOf(
        Meals.Slot(0, 7 * 60, "Sarapan"),
        Meals.Slot(1, 12 * 60, "Makan siang"),
        Meals.Slot(2, 19 * 60, "Makan malam"),
    )

    /** Breakfast ticked, lunch at 12.00 not yet due (as at 11.40). */
    private val beforeMeal = Meals.State(slots, listOf(true, false, false), slots[1], due = false, tomorrow = false)
    /** 12.20: lunch is due and not ticked yet. */
    private val dueNow = Meals.State(slots, listOf(true, false, false), slots[1], due = true, tomorrow = false)
    /** 12.20: lunch ticked, dinner next. */
    private val eaten = Meals.State(slots, listOf(true, true, false), slots[2], due = false, tomorrow = false)
    /** Every meal ticked. */
    private val allDone = Meals.State(slots, listOf(true, true, true), null, due = false, tomorrow = false)
    /** Late evening, dinner missed: showing tomorrow's breakfast. */
    private val tomorrow = Meals.State(slots, listOf(true, false, false), slots[0], due = false, tomorrow = true)

    val cases: List<RenderCase> = listOf(
        RenderCase("makan", "before-meal", sizes) { MakanContent(beforeMeal, "ham") },
        RenderCase("makan", "due-now", sizes) { MakanContent(dueNow, "ham") },
        RenderCase("makan", "eaten", sizes) { MakanContent(eaten, "ham") },
        RenderCase("makan", "all-done", sizes) { MakanContent(allDone, "ham") },
        RenderCase("makan", "tomorrow", sizes) { MakanContent(tomorrow, "ham") },
    )
}
