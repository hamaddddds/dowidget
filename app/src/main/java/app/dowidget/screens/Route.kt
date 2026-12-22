package app.dowidget.screens

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.Defaults
import app.dowidget.data.DoData
import app.dowidget.data.DoSync
import app.dowidget.data.Fare
import app.dowidget.data.Route
import app.dowidget.data.Station
import app.dowidget.design.DoSheet
import app.dowidget.design.DoTheme
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.RollingNumber
import app.dowidget.design.bounceClick
import app.dowidget.design.rememberHaptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Inside the floating glass chip: train glyph, "KRI → SUD", and the fare pill. The shell owns the glass and the tap. */
@Composable
fun RouteChipContent() {
    val context = LocalContext.current
    val data = remember(context) { DoData.get(context) }
    val route by remember(data) { data.stores.route }.collectAsStateWithLifecycle(initialValue = Defaults.route)
    val snapshot = rememberSnapshot()
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    // The chip floats over every tab: recompose it only when the fare it shows changes, not on every refresh.
    val fare by remember(snapshot, route) {
        derivedStateOf {
            val s = snapshot.value
            if (s.route.from.id == route.from.id && s.route.to.id == route.to.id) s.fare?.totalRupiah else null
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        PhIcon(R.drawable.ph_train, null, tint = colors.accent, size = 16.dp)
        Spacer(Modifier.width(8.dp))
        AnimatedContent(
            targetState = route.from.code + " \u2192 " + route.to.code,
            transitionSpec = {
                val base = if (motion.reduce) fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                else (slideInVertically(motion.spring()) { h -> h } + fadeIn(motion.fade())) togetherWith
                    (slideOutVertically(motion.spring()) { h -> -h } + fadeOut(motion.fade()))
                base using SizeTransform(clip = true)
            },
            label = "routeLabel",
        ) { label ->
            Text(
                label,
                style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                color = colors.ink,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.clip(CircleShape).background(colors.box).padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val shownFare = fare
            if (shownFare != null) {
                RollingNumber(Fmt.rp(shownFare), style = DoTheme.type.subhead.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), color = colors.ink)
            } else {
                Text("Rp\u2014", style = DoTheme.type.subhead.copy(fontWeight = FontWeight.Bold), color = colors.ink2)
            }
        }
    }
}

/**
 * Route picker: Dari / Ke (sliding selector) with a rotating swap button, the live fare for the pair,
 * a debounced search, recents, and every station. Each pick saves the route and refreshes widgets.
 */
@Composable
fun StationPickerSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val data = remember(context) { DoData.get(context) }
    val stored by remember(data) { data.stores.route }.collectAsStateWithLifecycle(initialValue = Defaults.route)
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val colors = DoTheme.colors
    val motion = DoTheme.motion

    var local by remember { mutableStateOf<Route?>(null) }
    val route = local ?: stored
    var picking by remember { mutableIntStateOf(0) } // 0 = Dari, 1 = Ke
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Station>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf<List<Station>>(emptyList()) }
    var recents by remember { mutableStateOf<List<Station>>(emptyList()) }
    var fare by remember { mutableStateOf<Fare?>(null) }
    var fareLoading by remember { mutableStateOf(true) }
    var swaps by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        // First SharedPreferences read hits the disk: keep it off the main thread so the sheet opens smoothly.
        recents = safe { withContext(Dispatchers.IO) { Recents.load(context) } } ?: emptyList()
    }
    LaunchedEffect(Unit) {
        all = safe { data.stations.all() } ?: emptyList()
    }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(220)
        results = safe { data.stations.search(q) } ?: emptyList()
        searching = false
    }
    LaunchedEffect(route.from.id, route.to.id) {
        fareLoading = true
        fare = safe { data.fares.fare(route) }
        fareLoading = false
    }

    fun applyRoute(r: Route) {
        local = r
        scope.launch {
            data.stores.setRoute(r)
            DoSync.refreshNow(context)
        }
    }

    fun pick(s: Station) {
        val cur = route
        val next = if (picking == 0) {
            if (s.id == cur.to.id) Route(s, cur.from) else Route(s, cur.to)
        } else {
            if (s.id == cur.from.id) Route(cur.to, s) else Route(cur.from, s)
        }
        haptics.tick()
        recents = (listOf(s) + recents.filter { it.id != s.id }).take(Recents.MAX)
        saveScope.launch { Recents.add(context, s) }
        query = ""
        if (next.from.id != cur.from.id || next.to.id != cur.to.id) applyRoute(next)
        if (picking == 0) picking = 1
    }

    DoSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth()) { // DoSheet gives 16 dp sides and bottom
            Row(verticalAlignment = Alignment.CenterVertically) {
                Segmented(
                    options = listOf("Dari", "Ke"),
                    selected = picking,
                    onSelect = { picking = it },
                    modifier = Modifier.weight(1f),
                    height = 56.dp,
                    item = { i, selected ->
                        val st = if (i == 0) route.from else route.to
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (i == 0) "Dari" else "Ke",
                                style = DoTheme.type.caption,
                                color = colors.ink2,
                            )
                            Text(
                                st.name,
                                style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) colors.ink else colors.ink2,
                                maxLines = 1,
                            )
                        }
                    },
                )
                Spacer(Modifier.width(8.dp))
                val rotation by animateFloatAsState(swaps * 180f, animationSpec = motion.spring(), label = "swap")
                Box(
                    Modifier.bounceClick {
                        swaps += 1
                        applyRoute(Route(route.to, route.from))
                    }.size(56.dp).clip(CircleShape).background(colors.box),
                    contentAlignment = Alignment.Center,
                ) {
                    PhIcon(
                        R.drawable.ph_arrows_left_right,
                        "Tukar arah",
                        modifier = Modifier.graphicsLayer { rotationZ = rotation },
                        tint = colors.accent,
                        size = 22.dp,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            FareLine(fare, fareLoading)
            Spacer(Modifier.height(16.dp))
            SearchField(query, { query = it }, if (picking == 0) "Cari stasiun asal" else "Cari stasiun tujuan")
            Spacer(Modifier.height(8.dp))

            val q = query.trim()
            LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
                if (q.isEmpty()) {
                    if (recents.isNotEmpty()) {
                        item(key = "h-recent", contentType = "header") { ListHeader("Terakhir") }
                        items(recents, key = { "r-" + it.id }, contentType = { "station" }) { s ->
                            StationRow(s, tagFor(s, route), { pick(s) }, Modifier.animateItem())
                        }
                    }
                    if (all.isNotEmpty()) {
                        item(key = "h-all", contentType = "header") { ListHeader("Semua stasiun") }
                        items(all, key = { "a-" + it.id }, contentType = { "station" }) { s -> StationRow(s, tagFor(s, route), { pick(s) }) }
                    }
                } else {
                    items(results, key = { "s-" + it.id }, contentType = { "station" }) { s ->
                        StationRow(s, tagFor(s, route), { pick(s) }, Modifier.animateItem())
                    }
                    if (results.isEmpty() && !searching) {
                        item(key = "none", contentType = "empty") { EmptyNote(R.drawable.ph_map_pin, "Stasiunnya nggak ketemu") }
                    }
                }
            }
        }
    }
}

private fun tagFor(s: Station, r: Route): String? = when (s.id) {
    r.from.id -> "Dari"
    r.to.id -> "Ke"
    else -> null
}

/** Big fare for the pair, with distance, platform and transfers. */
@Composable
private fun FareLine(fare: Fare?, loading: Boolean) {
    val colors = DoTheme.colors
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (fare != null) {
            RollingNumber(Fmt.rp(fare.totalRupiah), style = DoTheme.type.heroSmall, color = colors.ink)
        } else {
            Text("Rp\u2014", style = DoTheme.type.heroSmall, color = colors.ink3)
        }
        Spacer(Modifier.width(12.dp))
        val note = when {
            fare != null -> buildList {
                if (fare.distanceMeters > 0) add(String.format(Fmt.id, "%.1f km", fare.distanceMeters / 1000.0))
                fare.legs.firstOrNull { !it.isTransfer }?.platform?.let { add("peron $it") }
                if (fare.transferCount > 0) add("${fare.transferCount}× transit")
            }.joinToString(" · ")
            loading -> "Lagi ngitung tarif"
            else -> "Tarif belum ada"
        }
        Text(note, style = DoTheme.type.footnote, color = colors.ink2, maxLines = 2, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ListHeader(text: String) {
    Text(
        text,
        style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
        color = DoTheme.colors.ink2,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun StationRow(station: Station, tag: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = DoTheme.colors
    PressRow(onClick = onClick, modifier = modifier.clip(BoxShape), minHeight = 48.dp) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(operatorColor(station.operator)))
        Spacer(Modifier.width(16.dp))
        Text(
            station.name,
            style = if (tag != null) DoTheme.type.body.copy(fontWeight = FontWeight.SemiBold) else DoTheme.type.body,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        if (tag != null) {
            Box(Modifier.clip(CircleShape).background(colors.accent).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(tag, style = DoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = androidx.compose.ui.graphics.Color.White)
            }
            Spacer(Modifier.width(8.dp))
        }
        Text(
            station.code,
            style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = colors.ink3,
            maxLines = 1,
        )
    }
}

private suspend fun <T> safe(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/** Last 5 picked stations, app-local (SharedPreferences, one station per line). */
internal object Recents {
    private const val PREFS = "dowidget_screens"
    private const val KEY = "recent_stations"
    const val MAX = 5

    fun load(context: Context): List<Station> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 4) null
            else Station(
                id = p[0], code = p[1], name = p[2], operator = p[3],
                lat = p.getOrNull(4)?.toDoubleOrNull() ?: 0.0,
                lon = p.getOrNull(5)?.toDoubleOrNull() ?: 0.0,
            )
        }.toList()
    }

    fun add(context: Context, s: Station): List<Station> {
        val next = (listOf(s) + load(context).filter { it.id != s.id }).take(MAX)
        val raw = next.joinToString("\n") { st ->
            listOf(st.id, st.code, st.name, st.operator, st.lat.toString(), st.lon.toString())
                .joinToString("|") { it.replace("|", " ").replace("\n", " ") }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, raw).apply()
        return next
    }
}
