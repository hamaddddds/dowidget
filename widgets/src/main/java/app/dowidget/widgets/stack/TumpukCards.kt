package app.dowidget.widgets.stack

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.R
import app.dowidget.widgets.krl.KrlFmt
import app.dowidget.widgets.krl.KrlMode
import app.dowidget.widgets.krl.krlUi
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import app.dowidget.design.R as DR

/*
 * Tumpuk cards, written in Glance so the same composable draws
 *  - each card of the live StackView (composed to RemoteViews by TumpukStack),
 *  - the Glance-only face (first frame, Android < 12 fallback, CI renders),
 *  - every TumpukRender case.
 *
 * Layout rules (BUILD2): header band (icon + label, one line) / hero band that takes all the remaining height
 * (defaultWeight, hero centred in it) / footer band. 4x2: two columns that both take defaultWeight and fill the
 * height. Hero size follows the REAL size (LocalSize, SizeMode.Exact): clamp(h * 0.28, 28, 64) and never wider
 * than the room, so it never clips. Three text sizes per card at most: hero, body 15, label 13.
 * Cards carry no click of their own: the stack item / face root opens the app.
 */

/** Which widgets can sit in Tumpuk. [id] matches the WidgetCatalog id. */
internal enum class TumpukKind(val id: String, val title: String) {
    Krl("krl", "KRL"),
    Payung("payung", "Bawa Payung?"),
    Makan("makan", "Pengingat Makan"),
    Ongkos("ongkos", "Ongkos");

    companion object {
        /** ham's commute order: train first. */
        val Default: List<TumpukKind> = listOf(Krl, Payung, Makan, Ongkos)

        /** Catalog ids (in order) to kinds; unknown ids are skipped, an empty pick falls back to [Default]. */
        fun fromIds(ids: List<String>?): List<TumpukKind> {
            val picked = ids.orEmpty().mapNotNull { id -> entries.firstOrNull { it.id == id } }.distinct()
            return picked.ifEmpty { Default }
        }

        /**
         * The cards for these settings. Settings has no Tumpuk field yet (requested in handoff a4.md as
         * `tumpukCards: List<String>`); once it lands this becomes `fromIds(settings.tumpukCards)`.
         */
        @Suppress("UNUSED_PARAMETER")
        fun forSettings(settings: Settings): List<TumpukKind> = Default
    }
}

/**
 * Public view of [TumpukKind] for the app (a future "Isi Tumpuk" picker in Settings): catalog id to title,
 * and the default order. Store the picked ids in Settings.tumpukCards once that field exists.
 */
object TumpukChoices {
    val all: List<Pair<String, String>> get() = TumpukKind.entries.map { it.id to it.title }
    val defaultIds: List<String> get() = TumpukKind.Default.map { it.id }
}

/** Everything a Tumpuk render needs, passed in (the composables never read DoData, the clock or the network). */
internal class TumpukData(
    val snap: WidgetSnapshot,
    val settings: Settings,
    val kinds: List<TumpukKind>,
    val now: Long,
)

// ---------------------------------------------------------------- look

private fun cp(day: Color, night: Color = day): ColorProvider = androidx.glance.color.ColorProvider(day = day, night = night)

private object Tk {
    val ink = cp(Color(0xFF000000), Color(0xFFFFFFFF))
    val ink2 = cp(Color(0x993C3C43), Color(0x99EBEBF5))
    val white = cp(Color.White)
    val white2 = cp(Color(0xC7FFFFFF))
    val white3 = cp(Color(0x80FFFFFF))
    val blue = cp(Color(0xFF0A84FF))
    val orange = cp(Color(0xFFFF9F0A))
    val green = cp(Color(0xFF30D158))
    val greenInk = cp(Color(0xFF248A3D), Color(0xFF30D158))
    val pipOff = cp(Color(0x4D3C3C43), Color(0x4DEBEBF5))
}

/** The card's ground and ink set: KRL is blue with white ink, the rest follow the launcher's light/dark mode. */
private class Skin(val ground: Int, val box: Int, val chip: Int, val ink: ColorProvider, val ink2: ColorProvider, val accent: ColorProvider)

private val KrlSkin = Skin(R.drawable.tumpuk_krl_ground, R.drawable.tumpuk_box_krl, R.drawable.tumpuk_chip_krl, Tk.white, Tk.white2, Tk.white)
private fun plainSkin(accent: ColorProvider) =
    Skin(R.drawable.tumpuk_card_bg, R.drawable.tumpuk_box, R.drawable.tumpuk_chip, Tk.ink, Tk.ink2, accent)

/** Size class of the room a card gets. */
private class Room(val size: DpSize) {
    val compact: Boolean = size.height < 100.dp
    /** Two columns. 220 dp, not bucketFor's 250, because a stack card is 90% of the cell (4x2 minimum -> 248 dp). */
    val wide: Boolean = size.width >= 220.dp
    /** Short rooms (4x2 at the bucket minimum) get one-line stat boxes and two departure rows. */
    val short: Boolean = size.height < 150.dp
    val pad: Dp = if (compact) 12.dp else 16.dp
    val innerW: Dp = size.width - pad * 2
}

@Composable
private fun fontScale(): Float = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(0.5f)

/** Labels and body grow with the user's font size up to 1.15x, so a small card never clips. */
@Composable
private fun capped(base: Float): TextUnit {
    val fs = fontScale()
    return (base * min(fs, 1.15f) / fs).sp
}

/** Hero size from the real room: clamp(h * 0.28, 28, 64) (compact: h * 0.42, 20..34), never wider than [width]. Fixed in dp. */
@Composable
private fun heroSize(text: String, width: Dp, room: Room): TextUnit {
    val h = room.size.height.value
    val byHeight = if (room.compact) (h * 0.42f).coerceIn(20f, 34f) else (h * 0.28f).coerceIn(28f, 64f)
    val byWidth = width.value / (max(text.length, 1) * 0.62f)
    val dp = min(byHeight, byWidth).coerceAtLeast(16f)
    return (dp / fontScale()).sp
}

@Composable
private fun labelStyle(color: ColorProvider, bold: Boolean = false, align: TextAlign = TextAlign.Start) =
    TextStyle(color = color, fontSize = capped(13f), fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, textAlign = align)

@Composable
private fun bodyStyle(color: ColorProvider, align: TextAlign = TextAlign.Start) =
    TextStyle(color = color, fontSize = capped(15f), fontWeight = FontWeight.Bold, textAlign = align)

@Composable
private fun Icon(res: Int, size: Dp, tint: ColorProvider) {
    Image(
        provider = ImageProvider(res),
        contentDescription = null,
        modifier = GlanceModifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** Whole card: ground, equal padding on all four sides, content fills the cell. */
@Composable
private fun Frame(skin: Skin, room: Room, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = GlanceModifier.fillMaxSize().background(ImageProvider(skin.ground)).padding(room.pad),
        content = content,
    )
}

@Composable
private fun Header(icon: Int, label: String, skin: Skin, bold: Boolean = true, labelInk: ColorProvider = skin.ink) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, 16.dp, skin.accent)
        Spacer(GlanceModifier.width(6.dp))
        Text(label, style = labelStyle(labelInk, bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
    }
}

/** Hero band: takes all remaining height, hero centred vertically, start aligned. */
@Composable
private fun ColumnScope.HeroBand(
    text: String,
    room: Room,
    width: Dp,
    skin: Skin,
    unit: String? = null,
    prefix: String? = null,
) {
    Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.CenterStart) {
        HeroLine(text, room, width, skin, unit, prefix)
    }
}

@Composable
private fun HeroLine(text: String, room: Room, width: Dp, skin: Skin, unit: String?, prefix: String?) {
    // Room for the small unit/prefix (13 sp bold, ~8 dp a letter) is taken off before sizing the hero.
    val side = ((unit?.length ?: 0) + (prefix?.length ?: 0)) * 8 + (if (unit != null) 4 else 0) + (if (prefix != null) 3 else 0)
    val size = heroSize(text, width - side.dp, room)
    val lift = (size.value * fontScale() * 0.16f).dp
    Row(verticalAlignment = Alignment.Bottom) {
        if (prefix != null) {
            Text(prefix, style = labelStyle(skin.ink2, bold = true), maxLines = 1, modifier = GlanceModifier.padding(bottom = lift))
            Spacer(GlanceModifier.width(3.dp))
        }
        Text(text, style = TextStyle(color = skin.ink, fontSize = size, fontWeight = FontWeight.Bold), maxLines = 1)
        if (unit != null) {
            Spacer(GlanceModifier.width(4.dp))
            Text(unit, style = labelStyle(skin.ink2, bold = true), maxLines = 1, modifier = GlanceModifier.padding(bottom = lift))
        }
    }
}

@Composable
private fun Footer(text: String, skin: Skin, bold: Boolean = false, ink: ColorProvider = skin.ink2) {
    Text(text, style = labelStyle(ink, bold), maxLines = 1, modifier = GlanceModifier.fillMaxWidth())
}

/** Right column of a 4x2 card: a rounded box that takes the other half and the full height. */
@Composable
private fun RowScope.SidePanel(skin: Skin, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = GlanceModifier.defaultWeight().fillMaxHeight().background(ImageProvider(skin.box)).padding(12.dp),
        content = content,
    )
}

/** One line of the side panel; every line takes an equal share of the panel height. */
@Composable
private fun ColumnScope.SideLine(lead: String, trail: String, skin: Skin, room: Room, leadInk: ColorProvider = skin.ink) {
    Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
        val style = if (room.short) labelStyle(leadInk, bold = true) else bodyStyle(leadInk)
        Text(lead, style = style, maxLines = 1, modifier = GlanceModifier.defaultWeight())
        Spacer(GlanceModifier.width(6.dp))
        Text(trail, style = labelStyle(skin.ink2, align = TextAlign.End), maxLines = 1)
    }
}

/**
 * A labelled value box (Payung, Ongkos) taking its share of the height: label over value, or, in a short room,
 * label and value on one line.
 */
@Composable
private fun ColumnScope.StatBox(label: String, value: String, skin: Skin, room: Room) {
    if (room.short) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().background(ImageProvider(skin.box)).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = labelStyle(skin.ink2), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            Text(value, style = labelStyle(skin.ink, bold = true, align = TextAlign.End), maxLines = 1)
        }
    } else {
        Column(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().background(ImageProvider(skin.box)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = labelStyle(skin.ink2), maxLines = 1)
            Text(value, style = bodyStyle(skin.ink), maxLines = 1)
        }
    }
}

/** Designed empty state: icon + a few words + one chip, centred, same frame as the filled card. */
@Composable
private fun Empty(icon: Int, words: String, chip: String?, skin: Skin, room: Room) {
    Frame(skin, room) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (room.compact) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, 20.dp, skin.accent)
                    Spacer(GlanceModifier.width(8.dp))
                    Text(words, style = bodyStyle(skin.ink), maxLines = 1)
                }
            } else {
                Icon(icon, 28.dp, skin.accent)
                Spacer(GlanceModifier.height(8.dp))
                Text(words, style = bodyStyle(skin.ink, TextAlign.Center), maxLines = 2)
                if (chip != null) {
                    Spacer(GlanceModifier.height(10.dp))
                    Box(
                        modifier = GlanceModifier.background(ImageProvider(skin.chip)).padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(chip, style = labelStyle(skin.ink, bold = true), maxLines = 1) }
                }
            }
        }
    }
}

/** Compact (under 100 dp tall): one centred row, icon / label + caption / hero on the right. */
@Composable
private fun CompactRow(icon: Int, label: String, caption: String, hero: String, skin: Skin, room: Room) {
    Frame(skin, room) {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, 20.dp, skin.accent)
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(label, style = labelStyle(skin.ink, bold = true), maxLines = 1)
                Text(caption, style = labelStyle(skin.ink2), maxLines = 1)
            }
            Spacer(GlanceModifier.width(8.dp))
            Text(hero, style = TextStyle(color = skin.ink, fontSize = heroSize(hero, room.innerW * 0.45f, room), fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

/** Width the hero may use: the whole inner width, or the left column of a 4x2 (two equal columns, 12 dp gap). */
private fun heroWidth(room: Room): Dp = if (room.wide) (room.innerW - 12.dp) / 2f else room.innerW

// ---------------------------------------------------------------- entry

/** Draws one card at LocalSize (the stack item size, or the whole widget for the face). */
@Composable
internal fun TumpukCard(kind: TumpukKind, data: TumpukData) {
    val room = Room(LocalSize.current)
    when (kind) {
        TumpukKind.Krl -> KrlCard(data.snap, data.now, room)
        TumpukKind.Payung -> PayungCard(data.snap, room)
        TumpukKind.Makan -> MakanCard(data.snap, data.settings, room)
        TumpukKind.Ongkos -> OngkosCard(data.snap, room)
    }
}

/** Accessibility line for a card in the stack. */
internal fun tumpukDescription(kind: TumpukKind, data: TumpukData): String = when (kind) {
    TumpukKind.Krl -> krlCopy(data.snap, data.now).let { "KRL ke ${it.to}, ${it.hero} ${it.unit.orEmpty()}, ${it.caption}" }
    TumpukKind.Payung -> payungCopy(data.snap).let { "Payung: ${it.verdict}, ${it.sub}" }
    TumpukKind.Makan -> makanCopy(data.snap, data.settings).let { "${it.word} ${it.hero}, ${it.line}" }
    TumpukKind.Ongkos -> ongkosCopy(data.snap).let { "Ongkos minggu ini Rp${it.hero}, ${it.trips}" }
}

// ---------------------------------------------------------------- KRL

internal class KrlCopy(
    val to: String,
    val hero: String,
    val unit: String?,
    val caption: String,
    /** Next departures after the hero one: clock + minutes left. */
    val rows: List<Pair<String, String>>,
    val sideEmpty: String,
    /** Chip of the Done state: "Besok 05.12", null when tomorrow's first train is unknown (same as the KRL widget). */
    val doneChip: String?,
    /** Centred state instead of the hero layout: NoData, Stale (data ran out) or Done (last train gone). */
    val state: KrlCardState,
)

internal enum class KrlCardState { Live, NoData, Stale, Done }

internal fun krlCopy(snap: WidgetSnapshot, now: Long): KrlCopy {
    val ui = krlUi(snap, now)
    val p = ui.platform?.let { " \u00B7 P$it" }.orEmpty()
    var unit: String? = null
    val hero: String
    val caption: String
    when (ui.mode) {
        KrlMode.Countdown -> {
            val m = KrlFmt.minutesLeft(ui.msLeft)
            if (m < 60) {
                hero = "$m"
                unit = "mnt"
                caption = "${ui.time}$p"
            } else {
                hero = ui.time
                caption = "${m / 60}j ${m % 60}m lagi$p"
            }
        }
        KrlMode.Later -> {
            hero = ui.time
            caption = "${ui.laterDayWord}$p"
        }
        KrlMode.Done -> {
            hero = "Habis"
            caption = ui.lastTrain?.let { "Terakhir $it" } ?: ui.caption
        }
        KrlMode.NoData -> {
            hero = "\u2013"
            caption = "Buka DoWidget"
        }
    }
    val rows = ui.later.map { KrlFmt.clock(it.departAtMillis) to KrlFmt.minutesShort(it.departAtMillis - now) }
    return KrlCopy(
        to = ui.toName,
        hero = hero,
        unit = unit,
        caption = caption,
        rows = rows,
        sideEmpty = "Ini yang terakhir",
        doneChip = ui.firstTomorrowTime?.let { "Besok $it" },
        // Same order as the KRL widget's krlScreen: a train wins, then stale data, then done, else no data.
        state = when {
            ui.next != null -> KrlCardState.Live
            ui.stale -> KrlCardState.Stale
            ui.mode == KrlMode.Done -> KrlCardState.Done
            else -> KrlCardState.NoData
        },
    )
}

@Composable
private fun KrlCard(snap: WidgetSnapshot, now: Long, room: Room) {
    val c = krlCopy(snap, now)
    val skin = KrlSkin
    when {
        c.state == KrlCardState.NoData -> Empty(DR.drawable.ph_train, "Belum ada jadwal", "Buka app", skin, room)
        c.state == KrlCardState.Stale -> Empty(DR.drawable.ph_arrows_clockwise, "Jadwal perlu update", "Buka app", skin, room)
        c.state == KrlCardState.Done -> {
            // "Besok 05.12"; a narrow card keeps only the time so the chip never clips.
            val chip = c.doneChip?.let { if (room.innerW < 120.dp) it.substringAfterLast(' ') else it }
            Empty(DR.drawable.ph_moon_stars, "Kereta habis", chip, skin, room)
        }
        room.compact -> CompactRow(DR.drawable.ph_train, c.to, c.caption, c.hero + (c.unit?.let { " $it" } ?: ""), skin, room)
        else -> Frame(skin, room) {
            Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Header(DR.drawable.ph_train, c.to, skin)
                    HeroBand(c.hero, room, heroWidth(room), skin, unit = c.unit)
                    Footer(c.caption, skin)
                }
                if (room.wide) {
                    Spacer(GlanceModifier.width(12.dp))
                    SidePanel(skin) {
                        if (c.rows.isEmpty()) {
                            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(c.sideEmpty, style = labelStyle(skin.ink2, align = TextAlign.Center), maxLines = 1)
                            }
                        } else {
                            c.rows.take(if (room.short) 2 else 3).forEachIndexed { i, (clock, left) ->
                                SideLine(clock, left, skin, room, leadInk = if (i == 0) skin.ink else skin.ink2)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Payung

internal class PayungCopy(
    val verdict: String, val hero: String, val sub: String,
    val aLabel: String, val a: String, val bLabel: String, val b: String,
    val hasData: Boolean, val bring: Boolean,
)

internal fun payungCopy(snap: WidgetSnapshot): PayungCopy {
    val rain = snap.rain
    val from = snap.route.from.name
    val to = snap.route.to.name
    if (rain == null) {
        return PayungCopy("Belum ada data", "\u2013", "Buka DoWidget", "$from, pergi", "\u2013", "$to, pulang", "\u2013", false, false)
    }
    val hi = maxOf(rain.chanceNowPct, rain.chanceLaterPct).coerceIn(0, 100)
    val nick = snap.profile.nickname.trim()
    val verdict = when {
        rain.bringUmbrella -> "Bawa payung"
        nick.isNotEmpty() -> "Aman, $nick"
        else -> "Aman"
    }
    return PayungCopy(
        verdict = verdict,
        hero = "$hi%",
        sub = "Pergi ${rain.chanceNowPct}% \u00B7 Pulang ${rain.chanceLaterPct}%",
        aLabel = "$from, pergi",
        a = "${rain.chanceNowPct}%",
        bLabel = "$to, pulang",
        b = "${rain.chanceLaterPct}%",
        hasData = true,
        bring = rain.bringUmbrella,
    )
}

@Composable
private fun PayungCard(snap: WidgetSnapshot, room: Room) {
    val c = payungCopy(snap)
    val skin = plainSkin(Tk.blue)
    when {
        !c.hasData -> Empty(DR.drawable.ph_umbrella, "Belum ada data", "Buka app", skin, room)
        room.compact -> CompactRow(DR.drawable.ph_umbrella, c.verdict, c.sub, c.hero, skin, room)
        else -> Frame(skin, room) {
            Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Header(DR.drawable.ph_umbrella, "Payung", skin, bold = false, labelInk = skin.ink2)
                    HeroBand(c.hero, room, heroWidth(room), skin)
                    Footer(c.verdict, skin, bold = true, ink = if (c.bring) Tk.blue else skin.ink)
                }
                if (room.wide) {
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                        StatBox(c.aLabel, c.a, skin, room)
                        Spacer(GlanceModifier.height(8.dp))
                        StatBox(c.bLabel, c.b, skin, room)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Makan

internal class Meal(val time: String, val word: String, val done: Boolean)

internal class MakanCopy(val word: String, val hero: String, val line: String, val meals: List<Meal>, val next: Int?)

internal fun makanCopy(snap: WidgetSnapshot, settings: Settings): MakanCopy {
    val times = settings.mealTimes.take(3)
    val meals = times.mapIndexed { i, t ->
        Meal(time = t.replace(':', '.'), word = mealWord(t), done = snap.mealsDoneToday.getOrElse(i) { false })
    }
    val next = meals.indexOfFirst { !it.done }.takeIf { it >= 0 }
    val nick = snap.profile.nickname.trim()
    val line = when {
        next == null && nick.isNotEmpty() -> "Kenyang, $nick"
        next == null -> "Kenyang"
        nick.isNotEmpty() -> "$nick, jangan skip"
        else -> "Jangan skip ya"
    }
    return MakanCopy(
        word = next?.let { meals[it].word } ?: "Makan",
        hero = next?.let { meals[it].time } ?: "Beres",
        line = line,
        meals = meals,
        next = next,
    )
}

private fun mealWord(time: String): String {
    val h = time.substringBefore(':').trim().toIntOrNull() ?: return "Makan"
    return when {
        h < 10 -> "Sarapan"
        h < 16 -> "Makan siang"
        else -> "Makan malam"
    }
}

private fun plateRes(meal: Meal, index: Int, next: Int?): Int = when {
    meal.done -> R.drawable.tumpuk_plate_on
    index == next -> R.drawable.tumpuk_plate_next
    else -> R.drawable.tumpuk_plate_off
}

@Composable
private fun MakanCard(snap: WidgetSnapshot, settings: Settings, room: Room) {
    val c = makanCopy(snap, settings)
    val skin = plainSkin(Tk.orange)
    when {
        c.meals.isEmpty() -> Empty(DR.drawable.ph_bowl_food, "Jam makan kosong", "Buka app", skin, room)
        room.compact -> CompactRow(DR.drawable.ph_bowl_food, c.word, c.line, c.hero, skin, room)
        else -> Frame(skin, room) {
            Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Header(DR.drawable.ph_bowl_food, c.word, skin, bold = false, labelInk = skin.ink2)
                    HeroBand(c.hero, room, heroWidth(room), skin)
                    if (room.wide) {
                        Footer(c.line, skin, bold = true, ink = skin.ink)
                    } else {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            c.meals.forEachIndexed { i, meal ->
                                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                                Image(
                                    provider = ImageProvider(plateRes(meal, i, c.next)),
                                    contentDescription = null,
                                    modifier = GlanceModifier.size(14.dp),
                                )
                            }
                            Spacer(GlanceModifier.width(8.dp))
                            Text(c.line, style = labelStyle(skin.ink2), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                        }
                    }
                }
                if (room.wide) {
                    Spacer(GlanceModifier.width(12.dp))
                    SidePanel(skin) {
                        c.meals.forEachIndexed { i, meal ->
                            Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    provider = ImageProvider(plateRes(meal, i, c.next)),
                                    contentDescription = null,
                                    modifier = GlanceModifier.size(16.dp),
                                )
                                Spacer(GlanceModifier.width(8.dp))
                                val ink = if (meal.done) skin.ink2 else skin.ink
                                Text(meal.time, style = if (room.short) labelStyle(ink, bold = true) else bodyStyle(ink), maxLines = 1)
                                Spacer(GlanceModifier.width(6.dp))
                                Text(meal.word, style = labelStyle(skin.ink2), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Ongkos

internal class OngkosCopy(val hero: String, val trips: String, val balance: String, val perTrip: String)

/** Hero form: "18rb", "950", "1,2jt" (short enough to stay big in half a 4x2). */
private fun rupiahShort(n: Int): String = when {
    n >= 1_000_000 -> rupiahDigits(n)
    n >= 10_000 -> "${n / 1000}rb"
    else -> rupiahDigits(n)
}

/** "18.000", "1,2jt" past a million (Indonesian grouping). */
private fun rupiahDigits(n: Int): String =
    if (n >= 1_000_000) String.format(Locale.US, "%.1fjt", n / 1_000_000f).replace('.', ',')
    else String.format(KrlFmt.Id, "%,d", n).replace(',', '.')

internal fun ongkosCopy(snap: WidgetSnapshot): OngkosCopy {
    val total = snap.weekFareRupiah.coerceAtLeast(0)
    val trips = snap.weekTrips.coerceAtLeast(0)
    val per = when {
        trips > 0 -> total / trips
        else -> snap.fare?.totalRupiah ?: 0
    }
    return OngkosCopy(
        hero = rupiahShort(total),
        trips = if (trips == 0) "Belum naik" else "$trips\u00D7 naik",
        balance = snap.card?.balanceRupiah?.let { "Rp" + rupiahDigits(it) } ?: "Belum scan",
        perTrip = if (per > 0) "Rp" + rupiahDigits(per) else "\u2013",
    )
}

@Composable
private fun OngkosCard(snap: WidgetSnapshot, room: Room) {
    val c = ongkosCopy(snap)
    val skin = plainSkin(Tk.green)
    if (room.compact) {
        CompactRow(DR.drawable.ph_coins, "Minggu ini", c.trips, "Rp" + c.hero, skin, room)
        return
    }
    Frame(skin, room) {
        Row(GlanceModifier.fillMaxSize()) {
            Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                Header(DR.drawable.ph_coins, "Minggu ini", skin, bold = false, labelInk = skin.ink2)
                HeroBand(c.hero, room, heroWidth(room), skin, prefix = "Rp")
                Footer(c.trips, skin, bold = true, ink = Tk.greenInk)
            }
            if (room.wide) {
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    StatBox("Saldo KMT", c.balance, skin, room)
                    Spacer(GlanceModifier.height(8.dp))
                    StatBox("Per naik", c.perTrip, skin, room)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- face pips

/** Small page marks on the right edge of the face (inside the card padding), the front card lit. */
@Composable
internal fun TumpukPips(count: Int, front: TumpukKind) {
    val on = if (front == TumpukKind.Krl) Tk.white else Tk.ink
    val off = if (front == TumpukKind.Krl) Tk.white3 else Tk.pipOff
    Column(
        modifier = GlanceModifier.fillMaxHeight().padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.End,
    ) {
        for (i in 0 until count.coerceAtMost(6)) {
            if (i > 0) Spacer(GlanceModifier.height(4.dp))
            Box(
                modifier = GlanceModifier
                    .width(4.dp)
                    .height(if (i == 0) 12.dp else 4.dp)
                    .background(if (i == 0) on else off)
                    .cornerRadius(2.dp),
            ) {}
        }
    }
}
