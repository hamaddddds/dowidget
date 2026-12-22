package app.dowidget.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import app.dowidget.data.WidgetSnapshot

/** Sizes in dp, matching Glance SizeMode.Responsive in every widget. */
enum class WidgetSize(val label: String, val widthDp: Int, val heightDp: Int) {
    S1x1("1×1", 57, 57), S2x1("2×1", 130, 57), S2x2("2×2", 130, 130),
    S4x1("4×1", 276, 57), S4x2("4×2", 276, 130), S4x4("4×4", 276, 276),
}

val WidgetSize.dpSize: DpSize get() = DpSize(widthDp.dp, heightDp.dp)

/** For SizeMode.Responsive(ResponsiveSizes). */
val ResponsiveSizes: Set<DpSize> = WidgetSize.entries.map { it.dpSize }.toSet()

/** Picks the design bucket for the room Glance gives (LocalSize.current). */
fun bucketFor(size: DpSize): WidgetSize {
    val wide = size.width >= 250.dp
    return when {
        size.height < 100.dp -> if (wide) WidgetSize.S4x1 else if (size.width >= 110.dp) WidgetSize.S2x1 else WidgetSize.S1x1
        size.height < 240.dp -> if (wide) WidgetSize.S4x2 else if (size.width >= 110.dp) WidgetSize.S2x2 else WidgetSize.S1x1
        else -> if (wide) WidgetSize.S4x4 else WidgetSize.S2x2
    }
}

enum class WidgetCategory(val label: String) { Kereta("Kereta"), Cuaca("Cuaca"), Harian("Harian"), Uang("Uang"), Info("Info") }

/**
 * One entry per widget. [preview] is a plain Compose copy of the home-screen widget, drawn at [WidgetSize]
 * so the app can show live, tappable previews. Glance and preview read the same [WidgetSnapshot].
 */
class WidgetSpec(
    val id: String,
    val title: String,
    val blurb: String,              // 3 to 6 words
    val category: WidgetCategory,
    val sizes: List<WidgetSize>,
    val receiver: Class<out GlanceAppWidgetReceiver>,
    val iconRes: Int,               // Phosphor fill drawable from :design
    val accent: Long,
    val preview: @Composable (size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) -> Unit,
)

object WidgetCatalog {
    private val small = listOf(WidgetSize.S2x2, WidgetSize.S4x2)
    val all: List<WidgetSpec> by lazy {
        listOf(
            WidgetSpec("krl", "KRL", "Kereta berikutnya, semua ukuran", WidgetCategory.Kereta, WidgetSize.entries,
                app.dowidget.widgets.krl.KrlWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_train, 0xFF0B78BD,
                { s, snap, d -> app.dowidget.widgets.krl.KrlPreview(s, snap, d) }),
            WidgetSpec("tumpuk", "Tumpuk", "Widget ditumpuk, geser", WidgetCategory.Kereta, small,
                app.dowidget.widgets.stack.TumpukPinReceiver::class.java, app.dowidget.design.R.drawable.ph_stack, 0xFF0A84FF,
                { s, snap, d -> app.dowidget.widgets.stack.TumpukPreview(s, snap, d) }),
            WidgetSpec("payung", "Bawa Payung?", "Hujan di dua stasiun", WidgetCategory.Cuaca, small,
                app.dowidget.widgets.payung.PayungWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_umbrella, 0xFF0A84FF,
                { s, snap, d -> app.dowidget.widgets.payung.PayungPreview(s, snap, d) }),
            WidgetSpec("tj", "TransJakarta", "Halte sambungan terdekat", WidgetCategory.Kereta, small,
                app.dowidget.widgets.tj.TjWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_bus, 0xFFD71920,
                { s, snap, d -> app.dowidget.widgets.tj.TjPreview(s, snap, d) }),
            WidgetSpec("makan", "Pengingat Makan", "Jangan lupa makan", WidgetCategory.Harian, small,
                app.dowidget.widgets.makan.MakanWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_bowl_food, 0xFFFF9F0A,
                { s, snap, d -> app.dowidget.widgets.makan.MakanPreview(s, snap, d) }),
            WidgetSpec("ongkos", "Ongkos", "Ongkos minggu ini", WidgetCategory.Uang, small,
                app.dowidget.widgets.ongkos.OngkosWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_coins, 0xFF30D158,
                { s, snap, d -> app.dowidget.widgets.ongkos.OngkosPreview(s, snap, d) }),
            WidgetSpec("udara", "Udara", "Kualitas udara sekarang", WidgetCategory.Cuaca, small,
                app.dowidget.widgets.udara.UdaraWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_wind, 0xFF40C8E0,
                { s, snap, d -> app.dowidget.widgets.udara.UdaraPreview(s, snap, d) }),
            WidgetSpec("libur", "Tanggal Merah", "Libur berikutnya", WidgetCategory.Info, small,
                app.dowidget.widgets.libur.LiburWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_calendar_star, 0xFFFF453A,
                { s, snap, d -> app.dowidget.widgets.libur.LiburPreview(s, snap, d) }),
            WidgetSpec("gempa", "Gempa", "Gempa terakhir BMKG", WidgetCategory.Info, small,
                app.dowidget.widgets.gempa.GempaWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_wave_sine, 0xFFBF5AF2,
                { s, snap, d -> app.dowidget.widgets.gempa.GempaPreview(s, snap, d) }),
            WidgetSpec("kartu", "Kartu Kamu", "Saldo KMT terakhir", WidgetCategory.Uang, listOf(WidgetSize.S4x2),
                app.dowidget.widgets.kartu.KartuWidgetReceiver::class.java, app.dowidget.design.R.drawable.ph_credit_card, 0xFFE0322F,
                { s, snap, d -> app.dowidget.widgets.kartu.KartuPreview(s, snap, d) }),
        )
    }
}
