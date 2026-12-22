package app.dowidget.data.internal

import kotlinx.serialization.json.Json

/** One lenient JSON config for API parsing and the disk cache. */
internal val DoJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true
}
