package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.UiFont
import moe.boundless.core.model.design.normalizeUiTextScale
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.preferences.reader.number
import moe.boundless.core.preferences.reader.text

/**
 * `app_theme_store_v1` over [AppearancePreferences]: the accent, display mode, finish, font, text scale, the two switches and
 * the cached system accent. Every other field of the Flutter document (ambient effect, icon, layouts, the Mac choices) rides in
 * the retained blob and goes back out on the next export.
 *
 * The accent id is kept as given, so a Wallpaper accent restored where no seed exists, or an id a later build adds, survives
 * until the user picks another. A seed is masked to 32 bits, as Flutter does for one an older build wrote signed.
 */
internal class AppThemeBlob(
    private val preferences: AppearancePreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.APP_THEME, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("accentId", settings.accentId)
            settings.systemAccentSeed?.let { put("systemAccentSeed", it.toLong() and SEED_MASK) }
            put("appearanceMode", settings.mode.storedName)
            put("dynamicCoverAccentEnabled", settings.dynamicCoverAccentEnabled)
            put("launchFlip", settings.launchFlip)
            put("coverFlyEnabled", settings.coverFlyEnabled)
            put("progressWeight", settings.progressWeight.storedName)
            put("progressStyle", settings.progressStyle.storedName)
            put("chromeFinish", settings.finish.storedName)
            put("reduceVisualEffects", settings.reduceVisualEffects)
            put("uiTextScale", settings.uiTextScale)
            put("uiFont", settings.uiFont.storedName)
            put("browseLayout", settings.browseLayout.storedName)
            // Written only when changed, so a Flutter document that never had them round trips as it came.
            if (settings.browseStart != BrowseStart.Default) put("browseStart", settings.browseStart.storedName)
            if (!settings.showAllSources) put("showAllSources", false)
            if (!settings.buildWholeCatalogue) put("buildWholeCatalogue", false)
            if (settings.catalogue != CatalogueLayout.Default) put("catalogueLayout", catalogueJson(settings.catalogue))
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = AppearanceSettings()
        val restored =
            AppearanceSettings(
                // The old cosmicOrange id is Nova. A blank id is no id.
                accentId = AccentPalettes.canonicalId(incoming.text("accentId")?.takeIf { it.isNotBlank() }) ?: defaults.accentId,
                mode = AppearanceMode.parse(incoming.text("appearanceMode")),
                finish = ChromeFinish.parse(incoming.text("chromeFinish")),
                reduceVisualEffects = incoming.flag("reduceVisualEffects", defaults.reduceVisualEffects),
                uiFont = UiFont.parse(incoming.text("uiFont")),
                browseLayout = BrowseLayout.parse(incoming.text("browseLayout")),
                browseStart = BrowseStart.parse(incoming.text("browseStart")),
                showAllSources = incoming.flag("showAllSources", defaults.showAllSources),
                buildWholeCatalogue = incoming.flag("buildWholeCatalogue", defaults.buildWholeCatalogue),
                dynamicCoverAccentEnabled = incoming.flag("dynamicCoverAccentEnabled", defaults.dynamicCoverAccentEnabled),
                launchFlip = incoming.flag("launchFlip", defaults.launchFlip),
                coverFlyEnabled = incoming.flag("coverFlyEnabled", defaults.coverFlyEnabled),
                progressWeight = ProgressWeight.parse(incoming.text("progressWeight")),
                progressStyle = ProgressStyle.parse(incoming.text("progressStyle")),
                uiTextScale = incoming.number("uiTextScale")?.let(::normalizeUiTextScale) ?: defaults.uiTextScale,
                systemAccentSeed = incoming.seed("systemAccentSeed"),
            )
        val layout = (incoming["catalogueLayout"] as? JsonObject)?.let(::catalogueLayout)
        // The document has no background, so a restore keeps the one the reader has. A document from before the catalogue choices
        // has no layout, and keeps the reader's too.
        preferences.update {
            restored.copy(
                catalogue = layout ?: it.catalogue,
                backgroundStyle = it.backgroundStyle,
                artworkSource = it.artworkSource,
                artworkOpacity = it.artworkOpacity,
                artworkOverlay = it.artworkOverlay,
                artworkBlur = it.artworkBlur,
                compactTops = it.compactTops,
            )
        }
    }

    private fun catalogueJson(layout: CatalogueLayout): JsonObject =
        buildJsonObject {
            put("latest", layout.showLatest)
            put("popular", layout.showPopular)
            put("yours", layout.showYourCatalogue)
            put("genres", layout.showGenres)
            put("genreRows", layout.genreRows)
            put("rowSize", layout.rowSize)
            put("coverSize", layout.coverSize.storedName)
            put("sourceBadge", layout.sourceBadge)
            put("edgeBlur", layout.edgeBlur.storedName)
            put("altTitles", layout.matchAltTitles)
        }

    // Each choice on its own: a missing or damaged one is the default, and the numbers snap to what the page offers.
    private fun catalogueLayout(json: JsonObject): CatalogueLayout {
        val d = CatalogueLayout.Default
        return CatalogueLayout(
            showLatest = json.flag("latest", d.showLatest),
            showPopular = json.flag("popular", d.showPopular),
            showYourCatalogue = json.flag("yours", d.showYourCatalogue),
            showGenres = json.flag("genres", d.showGenres),
            genreRows = json.number("genreRows")?.toInt() ?: d.genreRows,
            rowSize = json.number("rowSize")?.toInt() ?: d.rowSize,
            coverSize = CatalogueCoverSize.parse(json.text("coverSize")),
            sourceBadge = json.flag("sourceBadge", d.sourceBadge),
            edgeBlur = CatalogueEdgeBlur.parse(json.text("edgeBlur")),
            matchAltTitles = json.flag("altTitles", d.matchAltTitles),
        ).normalized()
    }

    // Flutter keeps only an int, so a fractional or text value is no seed.
    private fun JsonObject.seed(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.let {
            (
                it and
                    SEED_MASK
            ).toInt()
        }

    private companion object {
        const val SEED_MASK = 0xFFFFFFFFL
        val FIELDS =
            setOf(
                "accentId",
                "systemAccentSeed",
                "appearanceMode",
                "dynamicCoverAccentEnabled",
                "launchFlip",
                "coverFlyEnabled",
                "progressWeight",
                "progressStyle",
                "chromeFinish",
                "reduceVisualEffects",
                "uiTextScale",
                "uiFont",
                "browseLayout",
                "browseStart",
                "showAllSources",
                "buildWholeCatalogue",
                "catalogueLayout",
            )
    }
}
