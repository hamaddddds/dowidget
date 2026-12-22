package app.dowidget.screens

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import app.dowidget.data.Stores
import app.dowidget.design.DoType
import app.dowidget.design.ThemeReveal
import app.dowidget.design.saveThemeMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.DoData
import app.dowidget.data.DoDataGraph
import app.dowidget.data.DoSync
import app.dowidget.data.Settings
import app.dowidget.data.ThemeMode
import app.dowidget.design.DoTheme
import app.dowidget.design.LargeTitle
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.SectionLabel
import app.dowidget.design.bounceClick
import app.dowidget.design.rememberHaptics
import app.dowidget.widgets.makan.MakanReminders
import app.dowidget.widgets.naik.NaikNotifier
import kotlinx.coroutines.launch

private val Indigo = Color(0xFF5E5CE6)

/** Last Settings emitted while the tab was on screen (process memory only). */
private object LastSeen {
    @Volatile var settings: Settings? = null
}

/** A switch that moves on the tap itself; the stored value catches up in the background. */
@Composable
private fun optimistic(stored: Boolean): MutableState<Boolean> = remember(stored) { mutableStateOf(stored) }

private val ThemeModes = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
private val ThemeIcons = listOf(R.drawable.ph_device_mobile, R.drawable.ph_sun, R.drawable.ph_moon)
private val ThemeLabels = listOf("Sistem", "Terang", "Gelap")
private val MealLabels = listOf("Sarapan", "Siang", "Malam")
private val Pink = Color(0xFFFF375F)

/** Tab 3: grouped iOS-style settings. No station picker here (that lives on the route chip). */
@Composable
fun SettingsTab(padding: PaddingValues) {
    val context = LocalContext.current
    val data = remember(context) { DoData.get(context) }
    // Starts from the last value seen in this process, so coming back to the tab never shows a blank frame.
    val settings = remember(data) { data.stores.settings }
        .collectAsStateWithLifecycle(initialValue = LastSeen.settings).value
    SideEffect { if (settings != null) LastSeen.settings = settings }
    val toast = rememberToastState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp)
                .padding(horizontal = ScreenMargin),
        ) {
            LargeTitle("Setelan")
            Spacer(Modifier.height(16.dp))
            if (settings != null) SettingsContent(settings, data, toast)
        }
        ToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 16.dp),
        )
    }
}

@Composable
private fun SettingsContent(settings: Settings, data: DoDataGraph, toast: ToastState) {
    val context = LocalContext.current
    val colors = DoTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    fun update(f: (Settings) -> Settings) {
        scope.launch { data.stores.updateSettings(f) }
    }

    // POST_NOTIFICATIONS (Android 13+) before anything that posts a notification.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pending
        pending = null
        if (granted) action?.invoke() else toast.show("Notif belum diizinin", ok = false)
    }
    fun withNotifications(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pending = action
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    // Tampilan
    Group("Tampilan") {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(R.drawable.ph_moon, Indigo)
                Spacer(Modifier.width(16.dp))
                Text("Mode gelap", style = DoTheme.type.body, color = colors.ink)
            }
            Spacer(Modifier.height(12.dp))
            ThemePicker(settings.theme, data.stores, onTick = { haptics.tick() })
        }
        RowDivider(start = 16.dp)
        val reduceMotion = optimistic(settings.reduceMotion)
        ToggleRow(R.drawable.ph_wave_sine, Palette.Blue, "Kurangi gerak", reduceMotion.value) { v ->
            reduceMotion.value = v
            update { it.copy(reduceMotion = v) }
        }
        RowDivider()
        val hapticsOn = optimistic(settings.haptics)
        ToggleRow(R.drawable.ph_device_mobile, Pink, "Getar", hapticsOn.value) { v ->
            hapticsOn.value = v
            update { it.copy(haptics = v) }
        }
    }

    Spacer(Modifier.height(24.dp))
    Group("Data") {
        val autoRefresh = optimistic(settings.autoRefresh)
        ToggleRow(R.drawable.ph_arrows_clockwise, Palette.Green, "Segarkan otomatis", autoRefresh.value) { v ->
            autoRefresh.value = v
            update { it.copy(autoRefresh = v) }
            if (v) DoSync.schedule(context) else DoSync.cancel(context)
        }
        RowDivider()
        val autoReturn = optimistic(settings.autoReturnAfter15)
        ToggleRow(R.drawable.ph_house, Palette.Orange, "Balik otomatis jam 15", autoReturn.value) { v ->
            autoReturn.value = v
            update { it.copy(autoReturnAfter15 = v) }
        }
        RowDivider()
        RefreshRow {
            DoSync.refreshNow(context)
            haptics.confirm()
            toast.show("Lagi disegarin")
        }
    }

    Spacer(Modifier.height(24.dp))
    val meals = optimistic(settings.notifyMeals)
    Group("Notifikasi") {
        val naik = optimistic(settings.notifyNaik)
        ToggleRow(R.drawable.ph_train, Palette.Krl, "Mode Naik", naik.value) { v ->
            if (v) {
                withNotifications {
                    naik.value = true
                    update { it.copy(notifyNaik = true) }
                }
            } else {
                naik.value = false
                update { it.copy(notifyNaik = false) }
            }
        }
        RowDivider()
        ToggleRow(R.drawable.ph_bowl_food, Palette.Orange, "Pengingat makan", meals.value) { v ->
            if (v) {
                withNotifications {
                    meals.value = true
                    update { it.copy(notifyMeals = true) }
                    MakanReminders.schedule(context, settings.mealTimes)
                }
            } else {
                meals.value = false
                update { it.copy(notifyMeals = false) }
                MakanReminders.schedule(context, emptyList())
            }
        }
        RowDivider()
        val lastTrain = optimistic(settings.notifyLastTrain)
        ToggleRow(R.drawable.ph_moon_stars, Indigo, "Kereta terakhir", lastTrain.value) { v ->
            if (v) {
                withNotifications {
                    lastTrain.value = true
                    update { it.copy(notifyLastTrain = true) }
                }
            } else {
                lastTrain.value = false
                update { it.copy(notifyLastTrain = false) }
            }
        }
    }

    Spacer(Modifier.height(24.dp))
    SectionLabel("Jam makan")
    MealChips(settings.mealTimes, active = meals.value) { index ->
        val times = settings.mealTimes
        val (h, m) = Fmt.parseTime(times.getOrElse(index) { "12:00" })
        TimePickerDialog(
            context,
            { _, hh, mm ->
                val next = times.toMutableList().also { list ->
                    if (index in list.indices) list[index] = Fmt.storeTime(hh, mm) else list.add(Fmt.storeTime(hh, mm))
                }.sorted()
                update { it.copy(mealTimes = next) }
                if (settings.notifyMeals) MakanReminders.schedule(context, next)
                haptics.confirm()
            },
            h,
            m,
            true,
        ).show()
    }

    Spacer(Modifier.height(24.dp))
    SectionLabel("Ojek ke stasiun")
    OjekCard(settings, data)

    Spacer(Modifier.height(24.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(CardGap)) {
        TestButton("Coba Naik", R.drawable.ph_bell_ringing, colors.accent, Modifier.weight(1f)) {
            withNotifications {
                NaikNotifier.createChannel(context)
                NaikNotifier.startDemo(context)
                toast.show("Cek notifnya")
            }
        }
        TestButton("Coba Makan", R.drawable.ph_bowl_food, Palette.Orange, Modifier.weight(1f)) {
            withNotifications {
                MakanReminders.createChannel(context)
                MakanReminders.showTest(context)
                toast.show("Cek notifnya")
            }
        }
    }

    Spacer(Modifier.height(24.dp))
    AboutGroup(appVersion(context))
}

/**
 * Sistem / Terang / Gelap. The thumb moves on the tap and the new theme shows on the next frame
 * (circular reveal from the tapped segment); the save runs in the background.
 */
@Composable
private fun ThemePicker(stored: ThemeMode, stores: Stores, onTick: () -> Unit) {
    val colors = DoTheme.colors
    val systemDark = isSystemInDarkTheme()
    var selected by remember(stored) { mutableStateOf(stored) }
    // Bounds of the control in window coordinates: [left, top, width, height].
    val bounds = remember { FloatArray(4) }
    val labelStyle = remember { DoType.Default.subhead.copy(fontWeight = FontWeight.SemiBold) }
    Box(
        Modifier.fillMaxWidth().onGloballyPositioned { coords ->
            val pos = coords.positionInWindow()
            bounds[0] = pos.x
            bounds[1] = pos.y
            bounds[2] = coords.size.width.toFloat()
            bounds[3] = coords.size.height.toFloat()
        },
    ) {
        Segmented(
            options = ThemeLabels,
            selected = ThemeModes.indexOf(selected).coerceAtLeast(0),
            onSelect = { i ->
                val mode = ThemeModes[i]
                if (mode != selected) {
                    onTick()
                    selected = mode
                    val nextDark = when (mode) {
                        ThemeMode.DARK -> true
                        ThemeMode.LIGHT -> false
                        ThemeMode.SYSTEM -> systemDark
                    }
                    if (nextDark != colors.isDark && bounds[2] > 0f) {
                        val segment = bounds[2] / ThemeModes.size
                        ThemeReveal.request(nextDark, Offset(bounds[0] + segment * (i + 0.5f), bounds[1] + bounds[3] / 2f))
                    } else {
                        ThemeReveal.request(nextDark)
                    }
                    saveThemeMode(stores, mode)
                }
            },
            item = { i, isSelected ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhIcon(ThemeIcons[i], null, tint = if (isSelected) colors.ink else colors.ink2, size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        ThemeLabels[i],
                        style = labelStyle,
                        color = if (isSelected) colors.ink else colors.ink2,
                        maxLines = 1,
                    )
                }
            },
        )
    }
}

/** "Segarkan sekarang" with a spinning arrows tile. */
@Composable
private fun RefreshRow(onRefresh: () -> Unit) {
    val motion = DoTheme.motion
    val spin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    SettingRow(
        icon = R.drawable.ph_arrows_clockwise,
        tile = Palette.Teal,
        label = "Segarkan sekarang",
        onClick = {
            onRefresh()
            if (!motion.reduce) {
                scope.launch {
                    spin.snapTo(0f)
                    spin.animateTo(360f, tween(700, easing = FastOutSlowInEasing))
                }
            }
        },
    ) {
        PhIcon(
            R.drawable.ph_arrows_clockwise,
            null,
            modifier = Modifier.graphicsLayer { rotationZ = spin.value },
            tint = DoTheme.colors.ink3,
            size = 18.dp,
        )
    }
}

/** Three time chips; tap edits. Orange when reminders are on. */
@Composable
private fun MealChips(times: List<String>, active: Boolean, onEdit: (Int) -> Unit) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val labels = MealLabels
    val timeStyle = remember { DoType.Default.title2.copy(fontFeatureSettings = "tnum") }
    val labelStyle = remember { DoType.Default.caption.copy(fontWeight = FontWeight.SemiBold) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        times.take(4).forEachIndexed { i, t ->
            val bg by animateColorAsState(if (active) Palette.Orange else colors.card, animationSpec = motion.fade(), label = "meal")
            val ink = if (active) Color.Black else colors.ink
            Column(
                Modifier.weight(1f).bounceClick { onEdit(i) }.height(64.dp).clip(BoxShape).background(bg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    Fmt.hhmm(t),
                    style = timeStyle,
                    color = ink,
                    maxLines = 1,
                )
                Text(
                    labels.getOrElse(i) { "Makan" },
                    style = labelStyle,
                    color = ink.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Ojek fare and minutes, used for "cabut kapan" math. */
@Composable
private fun OjekCard(settings: Settings, data: DoDataGraph) {
    val colors = DoTheme.colors
    var rupiah by rememberSaveable { mutableStateOf(settings.ojekRupiah.toString()) }
    var minutes by rememberSaveable { mutableStateOf(settings.ojekMinutes.toString()) }
    DebouncedSaver(rupiah) { v ->
        val n = v.toIntOrNull()
        if (n != null) data.stores.updateSettings { it.copy(ojekRupiah = n) }
    }
    DebouncedSaver(minutes) { v ->
        val n = v.toIntOrNull()
        if (n != null && n > 0) data.stores.updateSettings { it.copy(ojekMinutes = n) }
    }
    Group(title = null) {
        PressRow(onClick = null) {
            IconTile(R.drawable.ph_motorcycle, Palette.Green)
            Spacer(Modifier.width(16.dp))
            Text("Tarif ojek", style = DoTheme.type.body, color = colors.ink, modifier = Modifier.weight(1f))
            Text("Rp", style = DoTheme.type.body, color = colors.ink2)
            Spacer(Modifier.width(4.dp))
            RowTextField(
                rupiah,
                { rupiah = it.filter(Char::isDigit).take(6) },
                "15000",
                Modifier.width(88.dp),
                style = DoTheme.type.body.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                numeric = true,
            )
        }
        RowDivider()
        PressRow(onClick = null) {
            IconTile(R.drawable.ph_timer, Palette.Teal)
            Spacer(Modifier.width(16.dp))
            Text("Lama jalan", style = DoTheme.type.body, color = colors.ink, modifier = Modifier.weight(1f))
            RowTextField(
                minutes,
                { minutes = it.filter(Char::isDigit).take(3) },
                "8",
                Modifier.width(48.dp),
                style = DoTheme.type.body.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                numeric = true,
            )
            Spacer(Modifier.width(4.dp))
            Text("mnt", style = DoTheme.type.body, color = colors.ink2)
        }
    }
}

@Composable
private fun TestButton(text: String, icon: Int, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.bounceClick(onClick = onClick).height(56.dp).clip(BoxShape).background(DoTheme.colors.card),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhIcon(icon, null, tint = tint, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = DoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold), color = tint, maxLines = 1)
    }
}

private class Credit(val name: String, val author: String, val license: String)

private val Credits = listOf(
    Credit("Data Commute", "shiorilabs", "ODbL"),
    Credit("Cuaca", "Open-Meteo", "CC BY 4.0"),
    Credit("Gempa & cuaca", "BMKG", "Data publik"),
    Credit("Font Inter", "Rasmus Andersson", "OFL 1.1"),
    Credit("Ikon Phosphor", "Phosphor Icons", "MIT"),
    Credit("Pembaca kartu", "osp-kue-reader", "Apache 2.0"),
)

@Composable
private fun AboutGroup(version: String) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    var open by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (open) 90f else 0f, animationSpec = motion.spring(), label = "aboutChev")
    Group("Tentang") {
        SettingRow(R.drawable.ph_info, Color(0xFF8E8E93), "DoWidget", onClick = { open = !open }) {
            Text(version, style = DoTheme.type.body, color = colors.ink2, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            PhIcon(
                R.drawable.ph_caret_right,
                null,
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
                tint = colors.ink3,
                size = 18.dp,
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(motion.spring()) + fadeIn(motion.fade()),
            exit = shrinkVertically(motion.gentle()) + fadeOut(motion.fade()),
        ) {
            Column {
                Credits.forEach { c ->
                    RowDivider(start = 16.dp)
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = colors.ink, maxLines = 1)
                            Text(c.author, style = DoTheme.type.footnote, color = colors.ink2, maxLines = 1)
                        }
                        Box(Modifier.clip(BoxShape).background(colors.box).padding(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(c.license, style = DoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink2)
                        }
                    }
                }
                RowDivider(start = 16.dp)
                Text(
                    "Saldo KMT cuma dibaca, bukan pengganti tap di gate.",
                    style = DoTheme.type.footnote,
                    color = colors.ink2,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

private fun appVersion(context: Context): String = try {
    @Suppress("DEPRECATION")
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
} catch (e: Exception) {
    ""
}
