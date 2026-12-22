package app.dowidget.wear.complication

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import app.dowidget.wear.R
import app.dowidget.wear.ui.MainActivity
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Turns faces into ComplicationData. [live] false = static texts (previews). */
internal object ComplicationBuild {

    private fun plain(s: String): ComplicationText = PlainComplicationText.Builder(s).build()

    /** Ticks on the watch face itself: "7m", or with [template] "^1 lagi" -> "7m lagi". */
    private fun countdown(to: Long, style: TimeDifferenceStyle, template: String?): ComplicationText {
        val b = TimeDifferenceComplicationText.Builder(style, CountDownTimeReference(Instant.ofEpochMilli(to)))
            .setMinimumTimeUnit(TimeUnit.MINUTES)
            .setDisplayAsNow(true)
        if (template != null) b.setText(template)
        return b.build()
    }

    fun openApp(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun trainIcon(context: Context) =
        MonochromaticImage.Builder(Icon.createWithResource(context, R.drawable.ic_train_solid)).build()

    private fun cardIcon(context: Context) =
        MonochromaticImage.Builder(Icon.createWithResource(context, R.drawable.ic_card_solid)).build()

    fun train(context: Context, face: TrainFace, type: ComplicationType, live: Boolean): ComplicationData? {
        val tap = openApp(context, 41)
        val desc = plain(face.description)
        val to = face.countdownTo
        val shortText: ComplicationText =
            if (live && face.shortLive && to != null) countdown(to, TimeDifferenceStyle.SHORT_SINGLE_UNIT, null)
            else plain(face.shortText)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(shortText, desc)
                .setTitle(plain(face.title))
                .setMonochromaticImage(trainIcon(context))
                .setTapAction(tap)
                .build()
            ComplicationType.LONG_TEXT -> {
                val title: ComplicationText? = when {
                    face.longTitle == null -> null
                    live && face.longTitleLive && to != null ->
                        countdown(to, TimeDifferenceStyle.SHORT_DUAL_UNIT, "^1 lagi")
                    else -> plain(face.longTitle)
                }
                LongTextComplicationData.Builder(plain(face.longText), desc)
                    .setTitle(title)
                    .setMonochromaticImage(trainIcon(context))
                    .setTapAction(tap)
                    .build()
            }
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(face.progress, 0f, 1f, desc)
                .setText(shortText)
                .setTitle(plain(face.title))
                .setMonochromaticImage(trainIcon(context))
                .setTapAction(tap)
                .build()
            ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(
                SmallImage.Builder(Icon.createWithResource(context, R.drawable.ic_train_solid), SmallImageType.ICON).build(),
                desc,
            ).setTapAction(tap).build()
            else -> null
        }
    }

    fun kmt(context: Context, face: KmtFace, type: ComplicationType): ComplicationData? {
        val tap = openApp(context, 42)
        val desc = plain(face.description)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(plain(face.shortText), desc)
                .setTitle(plain(face.title))
                .setMonochromaticImage(cardIcon(context))
                .setTapAction(tap)
                .build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain(face.longText), desc)
                .setTitle(face.longTitle?.let { plain(it) })
                .setMonochromaticImage(cardIcon(context))
                .setTapAction(tap)
                .build()
            else -> null
        }
    }
}
