package app.dowidget.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.CardScan
import app.dowidget.data.DoData
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoButton
import app.dowidget.design.DoChip
import app.dowidget.design.DoTheme
import app.dowidget.design.LargeTitle
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.RollingNumber
import app.dowidget.design.ThemeSwitch
import app.dowidget.design.bounceClick
import app.dowidget.design.rememberHaptics
import app.dowidget.widgets.WidgetCatalog
import app.dowidget.widgets.WidgetCategory
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.WidgetSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Fare used for "trips left" when the route fare is unknown (Kranji–Sudirman). */
internal const val DefaultFare = 3000

/** Tab 1: KMT banner, search, categories, and one expandable card per widget with a live preview. */
@Composable
fun WidgetTab(padding: PaddingValues) {
    val context = LocalContext.current
    val data = remember(context) { DoData.get(context) }
    val snapshot by rememberSnapshot()
    val lastCard by remember(data) { data.stores.lastCard }.collectAsStateWithLifecycle(initialValue = null)
    val toast = rememberToastState()
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val motion = DoTheme.motion

    var query by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var openId by rememberSaveable { mutableStateOf<String?>("krl") }
    var kmtOpen by rememberSaveable { mutableStateOf(false) }
    val sizes = remember { mutableStateMapOf<String, WidgetSize>() }
    val shown = remember { mutableStateMapOf<String, Boolean>() }

    val categories = remember { WidgetCategory.entries.filter { c -> WidgetCatalog.all.any { it.category == c } } }
    val list = remember(query, categoryName) {
        val q = query.trim()
        WidgetCatalog.all.filter { spec ->
            (categoryName == null || spec.category.name == categoryName) &&
                (q.isEmpty() || spec.title.contains(q, ignoreCase = true) || spec.blurb.contains(q, ignoreCase = true))
        }
    }
    val fare = snapshot.fare?.totalRupiah?.takeIf { it > 0 } ?: DefaultFare

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item(key = "title") {
                LargeTitle("Widget", Modifier.padding(horizontal = ScreenMargin)) { ThemeSwitch() }
            }
            item(key = "kmt") {
                KmtBanner(
                    card = lastCard,
                    fare = fare,
                    onClick = { kmtOpen = true },
                    modifier = Modifier.padding(horizontal = ScreenMargin),
                )
            }
            item(key = "search") {
                SearchField(query, { query = it }, "Cari widget", Modifier.padding(horizontal = ScreenMargin))
            }
            item(key = "cats") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = ScreenMargin),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "all") { DoChip("Semua", categoryName == null, { categoryName = null }) }
                    items(categories, key = { it.name }) { c ->
                        DoChip(c.label, categoryName == c.name, { categoryName = if (categoryName == c.name) null else c.name })
                    }
                }
            }
            itemsIndexedSpecs(list) { index, spec ->
                val size = sizes[spec.id] ?: defaultSize(spec)
                WidgetCard(
                    spec = spec,
                    expanded = openId == spec.id,
                    size = size,
                    snapshot = snapshot,
                    onToggle = { openId = if (openId == spec.id) null else spec.id },
                    onSize = { sizes[spec.id] = it },
                    onPin = {
                        scope.launch {
                            val ok = requestPin(context, spec)
                            if (ok) {
                                haptics.confirm()
                                toast.show("Pilih tempatnya di Home")
                            } else {
                                haptics.reject()
                                toast.show("Pasang manual: tahan Home, Widget, DoWidget", ok = false)
                            }
                        }
                    },
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = motion.fade(),
                            placementSpec = if (motion.reduce) null else motion.spring(),
                            fadeOutSpec = motion.fade(),
                        )
                        .padding(horizontal = ScreenMargin)
                        .staggerOnce(index, shown[spec.id] == true) { shown[spec.id] = true },
                )
            }
            if (list.isEmpty()) {
                item(key = "empty") { EmptyNote(R.drawable.ph_magnifying_glass, "Nggak ketemu") }
            }
        }
        ToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 16.dp),
        )
    }

    if (kmtOpen) {
        KmtSheet(
            onDismiss = { kmtOpen = false },
            fareRupiah = fare,
            routeLabel = snapshot.route.from.name + "–" + snapshot.route.to.name,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedSpecs(
    list: List<WidgetSpec>,
    content: @Composable androidx.compose.foundation.lazy.LazyItemScope.(Int, WidgetSpec) -> Unit,
) {
    items(count = list.size, key = { list[it].id }) { i -> content(i, list[i]) }
}

private fun defaultSize(spec: WidgetSpec): WidgetSize =
    if (WidgetSize.S2x2 in spec.sizes) WidgetSize.S2x2 else spec.sizes.firstOrNull() ?: WidgetSize.S2x2

private suspend fun requestPin(context: android.content.Context, spec: WidgetSpec): Boolean = try {
    @Suppress("UNCHECKED_CAST")
    val receiver = spec.receiver as Class<GlanceAppWidgetReceiver>
    GlanceAppWidgetManager(context).requestPinGlanceAppWidget(receiver)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}

/** Solid KMT-red banner: last scanned balance as the hero, trips left on the right. */
@Composable
private fun KmtBanner(card: CardScan?, fare: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val white = Color.White
    Row(
        modifier
            .bounceClick(onClick = onClick)
            .fillMaxWidth()
            .height(96.dp)
            .clip(CardShape)
            .background(Palette.KmtRed)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(BoxShape).background(white.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) { PhIcon(R.drawable.ph_contactless_payment, null, tint = white, size = 26.dp) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Saldo KMT",
                style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = white.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(4.dp))
            if (card != null) {
                RollingNumber(Fmt.rp(card.balanceRupiah), style = DoTheme.type.heroSmall, color = white)
            } else {
                Text("Tempel KMT buat cek saldo", style = DoTheme.type.headline, color = white, maxLines = 1)
            }
        }
        if (card != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${card.balanceRupiah.coerceAtLeast(0) / fare.coerceAtLeast(1)}× lagi",
                    style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                    color = white,
                )
                Spacer(Modifier.height(4.dp))
                Text(Fmt.ago(card.atMillis), style = DoTheme.type.caption, color = white.copy(alpha = 0.75f))
            }
        } else {
            PhIcon(R.drawable.ph_caret_right, null, tint = white.copy(alpha = 0.75f), size = 18.dp)
        }
    }
}

/** One widget: header row (tile, name, blurb, chevron) and an expandable live preview with sizes and Pasang. */
@Composable
private fun WidgetCard(
    spec: WidgetSpec,
    expanded: Boolean,
    size: WidgetSize,
    snapshot: WidgetSnapshot,
    onToggle: () -> Unit,
    onSize: (WidgetSize) -> Unit,
    onPin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val chevron by animateFloatAsState(if (expanded) 90f else 0f, animationSpec = motion.spring(), label = "chev")
    val accent = Color(spec.accent)
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .animateContentSize(motion.spring()),
    ) {
        val source = remember { MutableInteractionSource() }
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clickable(interactionSource = source, indication = null, onClick = onToggle)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(spec.iconRes, accent, size = 40.dp, iconSize = 22.dp, radius = 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(spec.title, style = DoTheme.type.headline, color = colors.ink, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(spec.blurb, style = DoTheme.type.footnote, color = colors.ink2, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            PhIcon(
                R.drawable.ph_caret_right,
                if (expanded) "Tutup" else "Buka",
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
                tint = colors.ink3,
                size = 18.dp,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(motion.fade()),
            exit = fadeOut(motion.fade()),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                PreviewStage(spec, size, snapshot)
                if (spec.sizes.size > 1) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(spec.sizes, key = { it.name }) { s ->
                            DoChip(s.label, s == size, { onSize(s) })
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        sizeNote(spec, size),
                        style = DoTheme.type.footnote,
                        color = colors.ink2,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                    )
                    Spacer(Modifier.width(12.dp))
                    DoButton("Pasang", onPin, icon = R.drawable.ph_plus)
                }
            }
        }
    }
}

private fun sizeNote(spec: WidgetSpec, size: WidgetSize): String = when (spec.id) {
    "krl" -> when (size) {
        WidgetSize.S1x1, WidgetSize.S2x1 -> "Cuma tujuan"
        WidgetSize.S2x2, WidgetSize.S4x1 -> "Tujuan + menit"
        WidgetSize.S4x2 -> "+ 3 jadwal, gerbong, saldo"
        WidgetSize.S4x4 -> "Semua: rute, tarif, saldo, padat"
    }
    "tumpuk" -> "Geser buat ganti widget"
    "kartu" -> "Nama & foto dari Profil"
    else -> "Bisa ditumpuk bareng KRL"
}
