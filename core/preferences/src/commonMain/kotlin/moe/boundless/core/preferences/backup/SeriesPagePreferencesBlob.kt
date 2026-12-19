package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.core.preferences.SeriesPagePreferences
import moe.boundless.core.preferences.reader.bool
import moe.boundless.core.preferences.reader.number
import moe.boundless.core.preferences.reader.text
import kotlin.math.roundToInt

/**
 * `series_page_store_v1` over [SeriesPagePreferences], under the Flutter names. A percent that is not a number takes its default and
 * any number is rounded and held to 0 to 100; a last page other than Read opens on Info, as the Flutter store reads it.
 */
internal class SeriesPagePreferencesBlob(
    private val preferences: SeriesPagePreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.SERIES_PAGE, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("bannerEnabled", settings.bannerEnabled)
            put("bannerRange", settings.bannerRange.storedName)
            put("bannerBlur", settings.bannerLook.blur)
            put("bannerTopOpacity", settings.bannerLook.topOpacity)
            put("bannerTransition", settings.bannerLook.transition)
            put("bannerScrollLinked", settings.bannerScrollLinked)
            put("synopsisExpandedByDefault", settings.synopsisExpandedByDefault?.let(::JsonPrimitive) ?: JsonNull)
            put("defaultPane", settings.defaultPane.storedName)
            put("lastPane", settings.lastPane)
            put("tapToExpandInfo", settings.tapToExpandInfo)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = SeriesPageSettings()
        val restored =
            SeriesPageSettings(
                bannerEnabled = incoming.flag("bannerEnabled", defaults.bannerEnabled),
                bannerRange = SeriesBannerRange.of(incoming.text("bannerRange"), defaults.bannerRange),
                bannerLook =
                    SeriesBannerLook.clamped(
                        blur = percent(incoming, "bannerBlur", defaults.bannerLook.blur),
                        transition = percent(incoming, "bannerTransition", defaults.bannerLook.transition),
                        topOpacity = percent(incoming, "bannerTopOpacity", defaults.bannerLook.topOpacity),
                    ),
                bannerScrollLinked = incoming.flag("bannerScrollLinked", defaults.bannerScrollLinked),
                synopsisExpandedByDefault = incoming.bool("synopsisExpandedByDefault"),
                defaultPane = SeriesDefaultPane.of(incoming.text("defaultPane"), defaults.defaultPane),
                lastPane =
                    if (incoming.number("lastPane")?.roundToInt() ==
                        SeriesPageSettings.PANE_READ
                    ) {
                        SeriesPageSettings.PANE_READ
                    } else {
                        SeriesPageSettings.PANE_INFO
                    },
                tapToExpandInfo = incoming.flag("tapToExpandInfo", defaults.tapToExpandInfo),
            )
        preferences.update { restored }
    }

    private companion object {
        val FIELDS =
            setOf(
                "bannerEnabled",
                "bannerRange",
                "bannerBlur",
                "bannerTopOpacity",
                "bannerTransition",
                "bannerScrollLinked",
                "synopsisExpandedByDefault",
                "defaultPane",
                "lastPane",
                "tapToExpandInfo",
            )

        fun percent(
            blob: JsonObject,
            key: String,
            default: Int,
        ): Int = blob.number(key)?.takeIf { it.isFinite() }?.roundToInt() ?: default
    }
}
