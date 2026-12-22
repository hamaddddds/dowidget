package app.dowidget.widgets.kartu

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.popIn
import app.dowidget.widgets.payung.kit.psp

/** Compose twin of [KartuWidget]: the card pops in, the balance rolls in. Same face in light and dark. */
@Composable
fun KartuPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val card = snapshot.card
    val face = KartuLogic.face(card)
    val white2 = W5Colors.OnCard2
    if (size.isCompact()) {
        PCompact(
            size, face, R.drawable.ph_credit_card, Color.White, face,
            card?.let { "Rp" + W5Fmt.rupiahShort(it.balanceRupiah) } ?: KartuLogic.name(card),
            KartuLogic.tripsText(snapshot), Color.White, white2,
        )
        return
    }
    val wide = size == WidgetSize.S4x2 || size == WidgetSize.S4x4
    val now = remember { System.currentTimeMillis() }
    Box(
        Modifier.popIn(0).size(size.widthDp.dp, size.heightDp.dp).clip(RoundedCornerShape(22.dp)).background(face),
    ) {
        // Same two darker discs as w5_kmt_deco (viewport 276 x 130), scaled to the card height.
        Canvas(Modifier.fillMaxSize()) {
            val k = this.size.height / 130f
            val right = this.size.width
            drawCircle(Color(0x1F000000), radius = 96f * k, center = Offset(right + (262f - 276f) * k, 0f))
            drawCircle(Color(0x24000000), radius = 62f * k, center = Offset(right, this.size.height))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PText(KartuLogic.name(card), psp(15f), Color.White, FontWeight.Bold, modifier = Modifier.weight(1f))
                PIcon(R.drawable.ph_contactless_payment, 22.dp, Color.White)
            }
            Spacer(Modifier.weight(1f))
            if (card == null) {
                PText("Belum scan", psp(22f, 1f), Color.White, FontWeight.Bold)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    PText("Rp", psp(15f, 1f), white2, FontWeight.Bold, modifier = Modifier.padding(bottom = 7.dp))
                    Spacer(Modifier.width(3.dp))
                    PRoll(
                        if (wide) W5Fmt.rupiah(card.balanceRupiah) else W5Fmt.rupiahShort(card.balanceRupiah),
                        psp(if (wide) 34f else 30f, 1f), Color.White,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.popIn(3).clip(RoundedCornerShape(50)).background(KartuLogic.chip(card)).padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PIcon(if (card == null) R.drawable.ph_contactless_payment else R.drawable.ph_ticket, 13.dp, Color.White)
                        Spacer(Modifier.width(4.dp))
                        PText(KartuLogic.tripsText(snapshot), psp(12f), Color.White, FontWeight.Bold, tnum = true)
                    }
                }
                if (wide && card != null) {
                    Spacer(Modifier.weight(1f))
                    PText(KartuLogic.scanText(card, now), psp(12f), white2, tnum = true)
                }
            }
        }
    }
}
