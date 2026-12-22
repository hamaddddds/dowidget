@file:OptIn(ExperimentalTextApi::class)

package app.dowidget.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * Inter v4 variable (res/font/inter_variable.ttf, wght 100-900, opsz 14-32), bundled under SIL OFL 1.1.
 * A FontFamily picks a Font by weight only, so the optical size axis gets its own family per range:
 *   InterFamily        opsz 17  body text (15-20 sp)
 *   InterCaptionFamily opsz 14  small text (10-13 sp)
 *   InterDisplayFamily opsz 32  titles and hero numbers (22 sp and up)
 */

private fun inter(weight: FontWeight, opsz: Float): Font = Font(
    resId = R.font.inter_variable,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.Setting("opsz", opsz),
    ),
)

/** Inter for body text (optical size 17). Weights 400, 500, 600, 700. */
val InterFamily: FontFamily = FontFamily(
    inter(FontWeight.Normal, 17f),
    inter(FontWeight.Medium, 17f),
    inter(FontWeight.SemiBold, 17f),
    inter(FontWeight.Bold, 17f),
)

/** Inter for 10-13 sp labels (optical size 14: more open, slightly wider). */
val InterCaptionFamily: FontFamily = FontFamily(
    inter(FontWeight.Normal, 14f),
    inter(FontWeight.Medium, 14f),
    inter(FontWeight.SemiBold, 14f),
    inter(FontWeight.Bold, 14f),
)

/** Inter Display (optical size 32) for titles and hero numbers. Weights 600, 700, 800. */
val InterDisplayFamily: FontFamily = FontFamily(
    inter(FontWeight.SemiBold, 32f),
    inter(FontWeight.Bold, 32f),
    inter(FontWeight.ExtraBold, 32f),
)

/** Tabular figures, for every number that changes. */
const val TabularNums = "tnum"

/**
 * Type scale, iOS sizes on an Inter grid. Max two weights per card.
 * Hero styles use tabular figures so rolling numbers never jitter.
 */
@Immutable
data class DoType(
    val largeTitle: TextStyle,
    val title1: TextStyle,
    val title2: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val callout: TextStyle,
    val subhead: TextStyle,
    val footnote: TextStyle,
    val caption: TextStyle,
    val hero: TextStyle,
    val heroSmall: TextStyle,
) {
    companion object {
        val Default = DoType(
            largeTitle = TextStyle(
                fontFamily = InterDisplayFamily, fontWeight = FontWeight.Bold,
                fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp,
            ),
            title1 = TextStyle(
                fontFamily = InterDisplayFamily, fontWeight = FontWeight.Bold,
                fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp,
            ),
            title2 = TextStyle(
                fontFamily = InterDisplayFamily, fontWeight = FontWeight.Bold,
                fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp,
            ),
            headline = TextStyle(
                fontFamily = InterFamily, fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.4).sp,
            ),
            body = TextStyle(
                fontFamily = InterFamily, fontWeight = FontWeight.Normal,
                fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.4).sp,
            ),
            callout = TextStyle(
                fontFamily = InterFamily, fontWeight = FontWeight.Normal,
                fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.3).sp,
            ),
            subhead = TextStyle(
                fontFamily = InterFamily, fontWeight = FontWeight.Normal,
                fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.2).sp,
            ),
            footnote = TextStyle(
                fontFamily = InterCaptionFamily, fontWeight = FontWeight.Normal,
                fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = (-0.08).sp,
            ),
            caption = TextStyle(
                fontFamily = InterCaptionFamily, fontWeight = FontWeight.Medium,
                fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
            ),
            hero = TextStyle(
                fontFamily = InterDisplayFamily, fontWeight = FontWeight.Bold,
                fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-0.04).em,
                fontFeatureSettings = TabularNums,
            ),
            heroSmall = TextStyle(
                fontFamily = InterDisplayFamily, fontWeight = FontWeight.Bold,
                fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.03).em,
                fontFeatureSettings = TabularNums,
            ),
        )
    }
}
