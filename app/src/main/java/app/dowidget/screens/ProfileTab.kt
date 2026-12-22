package app.dowidget.screens

import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.DoData
import app.dowidget.data.DoDataGraph
import app.dowidget.data.Profile
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoTheme
import app.dowidget.design.DoType
import app.dowidget.design.LargeTitle
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.SectionLabel
import app.dowidget.design.bounceClick
import app.dowidget.design.rememberHaptics
import app.dowidget.widgets.WidgetCatalog
import app.dowidget.widgets.WidgetSize
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** Accent swatches offered in Profil (stored as ARGB in Profile.accent). */
private val Accents: List<Color> = listOf(Palette.Blue, Palette.Teal, Palette.Green, Palette.Yellow, Palette.Orange, Palette.Purple)

private fun Color.argbLong(): Long = this.toArgb().toLong() and 0xFFFFFFFFL

/** Last Profile emitted while the tab was on screen (process memory only), so re-entering never blanks. */
private object LastSeenProfile {
    @Volatile var value: Profile? = null
}

/** Photos are stored at about 2x their largest on-screen size: sharp, small files, fast decodes. */
private const val BannerMaxPx = 1440
private const val AvatarMaxPx = 720

private val NickStyle = DoType.Default.body.copy(fontWeight = FontWeight.SemiBold)
private val InitialSmallStyle = DoType.Default.footnote.copy(fontWeight = FontWeight.Bold)

/** Tab 2: banner + centered photo, a few inputs, accent swatches, and how widgets will greet you. */
@Composable
fun ProfileTab(padding: PaddingValues) {
    val context = LocalContext.current
    val data = remember(context) { DoData.get(context) }
    val profile = remember(data) { data.stores.profile }
        .collectAsStateWithLifecycle(initialValue = LastSeenProfile.value).value
    SideEffect { if (profile != null) LastSeenProfile.value = profile }
    val snapshot by rememberSnapshot()
    val toast = rememberToastState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp)
                .padding(horizontal = ScreenMargin),
        ) {
            LargeTitle("Profil")
            Spacer(Modifier.height(8.dp))
            if (profile != null) ProfileContent(profile, snapshot, data, toast)
        }
        ToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 16.dp),
        )
    }
}

@Composable
private fun ProfileContent(profile: Profile, snapshot: WidgetSnapshot, data: DoDataGraph, toast: ToastState) {
    val context = LocalContext.current
    val colors = DoTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    // Text fields keep their own state (seeded once from the store) and save after a short pause.
    var nick by rememberSaveable { mutableStateOf(profile.nickname) }
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var bio by rememberSaveable { mutableStateOf(profile.bio) }
    DebouncedSaver(nick) { v -> data.stores.updateProfile { it.copy(nickname = v.trim()) } }
    DebouncedSaver(name) { v -> data.stores.updateProfile { it.copy(name = v.trim()) } }
    DebouncedSaver(bio) { v -> data.stores.updateProfile { it.copy(bio = v.trim()) } }

    val accent = Color(profile.accent)
    val shownNick = nick.trim().ifEmpty { "kamu" }

    fun pickInto(kind: String, maxPx: Int, uri: android.net.Uri?) {
        if (uri == null) return
        scope.launch {
            val saved = ProfileImages.import(context, uri, kind, maxPx)
            if (saved == null) {
                toast.show("Fotonya nggak bisa dibuka", ok = false)
                return@launch
            }
            data.stores.updateProfile { if (kind == "banner") it.copy(bannerUri = saved) else it.copy(avatarUri = saved) }
            haptics.confirm()
        }
    }

    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        pickInto("banner", BannerMaxPx, uri)
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        pickInto("avatar", AvatarMaxPx, uri)
    }
    val imageOnly = remember {
        PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly).build()
    }

    // Banner 16:9 with the round photo centered on its bottom edge.
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .bounceClick(haptic = true, pressedScale = 0.98f) { bannerPicker.launch(imageOnly) }
                    .clip(CardShape).background(accent),
            ) {
                if (profile.bannerUri != null) {
                    AsyncImage(
                        model = profile.bannerUri,
                        contentDescription = "Banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PhIcon(
                        R.drawable.ph_image,
                        null,
                        tint = Color.White.copy(alpha = 0.55f),
                        size = 40.dp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                Row(
                    Modifier.align(Alignment.TopEnd).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (profile.bannerUri != null) {
                        RoundGlyph(R.drawable.ph_trash, "Hapus banner") {
                            scope.launch {
                                data.stores.updateProfile { it.copy(bannerUri = null) }
                                ProfileImages.clear(context, "banner")
                            }
                        }
                    }
                    RoundGlyph(R.drawable.ph_camera, "Ganti banner") { bannerPicker.launch(imageOnly) }
                }
            }
            Spacer(Modifier.height(52.dp))
        }
        Avatar(
            uri = profile.avatarUri,
            initial = shownNick.first().uppercaseChar().toString(),
            accent = accent,
            onClick = { avatarPicker.launch(imageOnly) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    Spacer(Modifier.height(12.dp))
    Text(
        shownNick,
        style = DoTheme.type.title1,
        color = colors.ink,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
        maxLines = 1,
    )
    if (bio.isNotBlank()) {
        Spacer(Modifier.height(4.dp))
        Text(
            bio.trim(),
            style = DoTheme.type.subhead,
            color = colors.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2,
        )
    }

    Spacer(Modifier.height(24.dp))
    Group(title = null) {
        InputRow("Panggilan") {
            RowTextField(
                nick,
                { nick = it.take(12) },
                "ham",
                Modifier.weight(1f),
                style = NickStyle,
            )
        }
        RowDivider(start = 16.dp)
        InputRow("Nama") {
            RowTextField(name, { name = it.take(40) }, "Nama lengkap", Modifier.weight(1f), color = colors.ink2)
        }
        RowDivider(start = 16.dp)
        InputRow("Bio") {
            RowTextField(bio, { bio = it.take(40) }, "Satu baris", Modifier.weight(1f), color = colors.ink2)
        }
        RowDivider(start = 16.dp)
        PressRow(onClick = {
            val start = try {
                profile.birthdayIso?.let { LocalDate.parse(it) }
            } catch (e: Exception) {
                null
            } ?: LocalDate.of(2000, 1, 1)
            val dialog = DatePickerDialog(
                context,
                { _, y, m, d ->
                    val iso = LocalDate.of(y, m + 1, d).toString()
                    scope.launch { data.stores.updateProfile { it.copy(birthdayIso = iso) } }
                },
                start.year,
                start.monthValue - 1,
                start.dayOfMonth,
            )
            dialog.datePicker.maxDate = System.currentTimeMillis()
            dialog.show()
        }) {
            Text("Ulang tahun", style = DoTheme.type.body, color = colors.ink, modifier = Modifier.width(112.dp))
            Spacer(Modifier.weight(1f))
            Text(
                Fmt.date(profile.birthdayIso) ?: "Pilih",
                style = DoTheme.type.body,
                color = if (profile.birthdayIso == null) colors.ink3 else colors.ink2,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            PhIcon(R.drawable.ph_calendar_blank, null, tint = colors.ink3, size = 18.dp)
        }
    }

    Spacer(Modifier.height(24.dp))
    SectionLabel("Warna kamu")
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(colors.card).padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Accents.forEach { c ->
            val selected = c.argbLong() == (profile.accent and 0xFFFFFFFFL)
            Swatch(c, selected) {
                scope.launch { data.stores.updateProfile { it.copy(accent = c.argbLong()) } }
            }
        }
    }

    Spacer(Modifier.height(24.dp))
    SectionLabel("Di widget")
    GreetingChip(shownNick, profile.avatarUri, accent)
    val trimmedName = name.trim()
    val trimmedBio = bio.trim()
    val previewSnapshot = remember(snapshot, profile, shownNick, trimmedName, trimmedBio) {
        snapshot.copy(profile = profile.copy(nickname = shownNick, name = trimmedName, bio = trimmedBio))
    }
    val kartu = remember { WidgetCatalog.all.firstOrNull { it.id == "kartu" } }
    if (kartu != null) {
        Spacer(Modifier.height(12.dp))
        PreviewStage(kartu, WidgetSize.S4x2, previewSnapshot)
    }
}

@Composable
private fun InputRow(label: String, field: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    PressRow(onClick = null) {
        Text(label, style = DoTheme.type.body, color = DoTheme.colors.ink, modifier = Modifier.width(112.dp), maxLines = 1)
        field()
    }
}

@Composable
private fun RoundGlyph(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier.bounceClick(onClick = onClick).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
    ) { PhIcon(icon, description, tint = Color.White, size = 20.dp) }
}

/** 104 dp: 96 dp photo inside a 4 dp ring of the page color, with a small camera badge. */
@Composable
private fun Avatar(uri: String?, initial: String, accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    var appeared by remember { mutableStateOf(motion.reduce) }
    androidx.compose.runtime.LaunchedEffect(Unit) { appeared = true }
    val pop by animateFloatAsState(if (appeared) 1f else 0.6f, animationSpec = motion.spring(), label = "avatarPop")
    Box(modifier.size(104.dp).graphicsLayer { scaleX = pop; scaleY = pop }) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(colors.bg).padding(4.dp).clip(CircleShape)
                .background(accent).bounceClick(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (uri != null) {
                AsyncImage(
                    model = uri,
                    contentDescription = "Foto profil",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(initial, style = DoTheme.type.heroSmall, color = Color.Black.copy(alpha = 0.85f))
            }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).size(32.dp).clip(CircleShape).background(colors.bg).padding(3.dp)
                .clip(CircleShape).background(colors.box2),
            contentAlignment = Alignment.Center,
        ) { PhIcon(R.drawable.ph_camera, "Ganti foto", tint = colors.ink, size = 14.dp) }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    val motion = DoTheme.motion
    val inner by animateFloatAsState(if (selected) 0.72f else 1f, animationSpec = motion.spring(), label = "swatch")
    Box(
        Modifier.size(40.dp).bounceClick(onClick = onClick)
            .then(if (selected) Modifier.border(3.dp, color, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).graphicsLayer { scaleX = inner; scaleY = inner }.clip(CircleShape).background(color),
        )
    }
}

/** The line widgets lead with, live as you type. */
@Composable
private fun GreetingChip(nick: String, avatarUri: String?, accent: Color) {
    val colors = DoTheme.colors
    val hello = remember { Fmt.greeting(LocalTime.now().hour) }
    Row(
        Modifier.fillMaxWidth().height(64.dp).clip(CardShape).background(colors.card).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
            if (avatarUri != null) {
                AsyncImage(
                    model = avatarUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(nick.first().uppercaseChar().toString(), style = InitialSmallStyle, color = Color.Black)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text("$hello, $nick", style = DoTheme.type.headline, color = colors.ink, modifier = Modifier.weight(1f), maxLines = 1)
        if (hello == "Malam") PhIcon(R.drawable.ph_moon_stars, null, tint = Palette.Purple, size = 22.dp)
        else PhIcon(R.drawable.ph_sun_horizon, null, tint = Palette.Orange, size = 22.dp)
    }
}
