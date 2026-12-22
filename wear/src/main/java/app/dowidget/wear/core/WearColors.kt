package app.dowidget.wear.core

/**
 * Watch palette (lead-owned). Watches are always dark; OLED black ground, the phone widgets' KRL blue
 * as the one accent. ARGB longs so both Compose (Color(x)) and ProtoLayout (argb(x.toInt())) use them.
 */
object WearColors {
    const val Ground = 0xFF000000
    const val Surface = 0xFF15171C       // cards / chips
    const val Surface2 = 0xFF22262E      // track of rings and bars
    const val KrlBlue = 0xFF0B78BD       // same as the phone KRL widget
    const val KrlBlueBright = 0xFF3AA0F0 // ring / text accent on black (passes contrast)
    const val Ink = 0xFFFFFFFF
    const val Ink2 = 0xFFB4BAC6          // secondary text on black
    const val Ink3 = 0xFF7D8594          // tertiary
    const val Warn = 0xFFFFC53D          // stale, low balance
    const val Danger = 0xFFFF5A4F        // balance zero, last train
    const val Card = 0xFFE5322D          // KMT red, as the phone Kartu widget
    const val Ok = 0xFF34C759
}
