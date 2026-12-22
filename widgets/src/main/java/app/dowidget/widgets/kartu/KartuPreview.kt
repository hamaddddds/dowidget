package app.dowidget.widgets.kartu

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dowidget.data.Profile
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.dpSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Compose twin of [KartuContent] at the catalog bucket size (also shown under "Di widget" in the Profile tab, so it
 * follows the profile name and photo live). Cheap: the photo decodes once off the main thread, one entrance animation.
 */
@Composable
fun KartuPreview(size: WidgetSize, snapshot: WidgetSnapshot, @Suppress("UNUSED_PARAMETER") dark: Boolean) {
    val context = LocalContext.current
    val uri = snapshot.profile.avatarUri
    val avatar by produceState<Bitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) { KartuAvatar.load(context.applicationContext, uri) }
    }
    val now = remember { System.currentTimeMillis() }
    val cell = size.dpSize
    val card = snapshot.card
    val face = KartuLogic.face(card)
    val white = A6Colors.OnCard
    val white2 = A6Colors.OnCard2
    val chipBg = A6Colors.KmtChip
    val chip = KartuLogic.chip(snapshot)

    if (A6Type.compact(size)) {
        if (card == null) {
            A6PCompact(size, cell, face, R.drawable.ph_contactless_payment, white, face, "Tempel KMT", "Scan di app", white, white2)
        } else {
            A6PCompact(
                size, cell, face, R.drawable.ph_credit_card, white, face,
                KartuLogic.compactValue(card, size), chip.text, white, if (chip.warn) A6Colors.Warn else white2,
                trailing = { A6PText(KartuLogic.scan(card, now), a6psp(A6Type.LABEL), white2, align = TextAlign.End, tnum = true) },
            )
        }
        return
    }

    val pad = A6Type.padDp(size)
    val innerH = cell.height.value - 2 * pad
    Box(Modifier.size(cell).clip(RoundedCornerShape(22.dp)).background(face)) {
        // Same two darker discs as res/drawable/kartu_deco (viewport 357 x 189), centre-cropped like ContentScale.Crop.
        Canvas(Modifier.fillMaxSize()) {
            val k = max(this.size.width / 357f, this.size.height / 189f)
            fun at(x: Float, y: Float) = Offset((x - 178.5f) * k + this.size.width / 2f, (y - 94.5f) * k + this.size.height / 2f)
            drawCircle(Color(0x1F000000), radius = 130f * k, center = at(340f, 0f))
            drawCircle(Color(0x24000000), radius = 85f * k, center = at(357f, 189f))
        }
        Column(Modifier.fillMaxSize().padding(pad.dp)) {
            if (card == null) {
                val showHeader = size != WidgetSize.S2x2 || innerH >= 120f
                if (showHeader) PHeader(snapshot.profile, avatar, KartuLogic.type(null), showType = false, showNfc = false)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (size == WidgetSize.S4x2) {
                        Row(Modifier.a6Rise(), verticalAlignment = Alignment.CenterVertically) {
                            A6PDisc(R.drawable.ph_contactless_payment, 44.dp, 26.dp, chipBg, white)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                A6PText("Tempel KMT", a6psp(A6Type.BODY), white, FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                A6PPill(chip.text, chipBg, white, chip.icon)
                            }
                        }
                    } else {
                        Column(Modifier.a6Rise(), horizontalAlignment = Alignment.CenterHorizontally) {
                            A6PDisc(R.drawable.ph_contactless_payment, 40.dp, 24.dp, chipBg, white)
                            Spacer(Modifier.height(6.dp))
                            A6PText("Tempel KMT", a6psp(A6Type.BODY), white, FontWeight.Bold, align = TextAlign.Center)
                            Spacer(Modifier.height(6.dp))
                            A6PPill(chip.text, chipBg, white, chip.icon)
                        }
                    }
                }
            } else {
                val plan = remember(size, card) { KartuLogic.plan(size, cell.width.value, cell.height.value, card) }
                PHeader(snapshot.profile, avatar, KartuLogic.type(card), showType = size != WidgetSize.S2x2, showNfc = true)
                when (size) {
                    WidgetSize.S4x2 -> Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { PBalance(plan, Alignment.Start) }
                        if (plan.rows.isNotEmpty()) {
                            Spacer(Modifier.width(12.dp))
                            PTripsBox(plan.rows, fill = false)
                        }
                    }
                    WidgetSize.S4x4 -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { PBalance(plan, Alignment.CenterHorizontally) }
                        if (plan.rows.isNotEmpty()) {
                            PTripsBox(plan.rows, fill = true)
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { PBalance(plan, Alignment.CenterHorizontally) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (chip.warn) A6PPill(chip.text, A6Colors.Warn, Color(0xFF1A1400), chip.icon)
                    else A6PPill(chip.text, chipBg, white, chip.icon)
                    Spacer(Modifier.weight(1f))
                    A6PText(
                        if (size == WidgetSize.S2x2) KartuLogic.scanShort(card, now) else KartuLogic.scan(card, now),
                        a6psp(A6Type.LABEL), white2, align = TextAlign.End, tnum = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun PHeader(profile: Profile, avatar: Bitmap?, type: String, showType: Boolean, showNfc: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (avatar != null) {
            val img = remember(avatar) { avatar.asImageBitmap() }
            Image(img, contentDescription = null, modifier = Modifier.size(24.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.size(24.dp).clip(CircleShape).background(A6Colors.KmtChip), contentAlignment = Alignment.Center) {
                A6PText(KartuLogic.initial(profile), a6psp(A6Type.LABEL, 1f), A6Colors.OnCard, FontWeight.Bold, align = TextAlign.Center)
            }
        }
        Spacer(Modifier.width(8.dp))
        A6PText(KartuLogic.holder(profile), a6psp(A6Type.BODY), A6Colors.OnCard, FontWeight.Bold, modifier = Modifier.weight(1f))
        if (showType) {
            Spacer(Modifier.width(8.dp))
            A6PText(type, a6psp(A6Type.LABEL), A6Colors.OnCard2, FontWeight.Bold)
        }
        if (showNfc) {
            Spacer(Modifier.width(6.dp))
            A6PIcon(R.drawable.ph_contactless_payment, 20.dp, A6Colors.OnCard)
        }
    }
}

@Composable
private fun PBalance(plan: KartuLogic.Plan, align: Alignment.Horizontal) {
    Column(Modifier.a6Rise(), horizontalAlignment = align) {
        if (plan.caption) A6PText("Saldo", a6psp(A6Type.LABEL), A6Colors.OnCard2)
        Row(verticalAlignment = Alignment.Bottom) {
            if (plan.prefix) {
                A6PText("Rp", a6psp(A6Type.BODY, 1f), A6Colors.OnCard2, FontWeight.Bold, modifier = Modifier.padding(bottom = (plan.heroSp * 0.14f).dp))
                Spacer(Modifier.width(3.dp))
            }
            A6PText(plan.balance, a6psp(plan.heroSp, 1f), A6Colors.OnCard, FontWeight.Bold, tnum = true)
        }
    }
}

@Composable
private fun PTripsBox(rows: List<KartuLogic.TripRow>, fill: Boolean) {
    val m = if (fill) Modifier.fillMaxWidth() else Modifier
    Row(m.clip(RoundedCornerShape(12.dp)).background(A6Colors.KmtBox).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Column(if (fill) Modifier.weight(1f) else Modifier) {
            rows.forEach { r -> A6PText(r.label, a6psp(A6Type.LABEL), A6Colors.OnCard2) }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            rows.forEach { r -> A6PText(r.amount, a6psp(A6Type.LABEL), A6Colors.OnCard, FontWeight.Bold, align = TextAlign.End, tnum = true) }
        }
    }
}
