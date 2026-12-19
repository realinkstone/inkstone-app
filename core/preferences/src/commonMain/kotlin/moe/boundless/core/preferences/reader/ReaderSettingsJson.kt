package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import moe.boundless.core.model.reader.BottomBarCenterSlot
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ChapterTransitionMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.DoubleTapAnimationSpeed
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.EndOfChapterAlignment
import moe.boundless.core.model.reader.FlashColor
import moe.boundless.core.model.reader.HideSensitivity
import moe.boundless.core.model.reader.ImageBackground
import moe.boundless.core.model.reader.InfoBarLayout
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.core.model.reader.ScrubberLabelStyle
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.SpineWidth
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.TintBlendMode
import moe.boundless.core.model.reader.TitleColorFilter
import moe.boundless.core.model.reader.ZoomStartPosition
import moe.boundless.core.model.reader.floatingButtonsOfNames
import moe.boundless.core.model.reader.storedEnum
import moe.boundless.core.model.reader.storedName
import kotlin.math.roundToInt

/**
 * The stored document of the reader settings, byte compatible with the Flutter `reading_preferences_store_v1`: the keys are the
 * Dart field names and the enum values their `name`, so a backup of one app imports into the other as is. Reading is lenient:
 * a missing key, a value of the wrong type or an unknown enum name takes the default, and one bad entry of the override maps is
 * dropped without failing the rest. Writing also emits the three old comic keys beside the chapter navigation map, so an older
 * build reading the same file sees the matching choice.
 */
public object ReaderSettingsJson {
    private val json = Json { ignoreUnknownKeys = true }

    /** The settings in a stored text. Null, blank or damaged text is the defaults. */
    public fun decode(text: String?): ReaderSettings {
        if (text.isNullOrBlank()) return ReaderSettings()
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return ReaderSettings()
        return documentFrom(root)
    }

    /** The stored text of [settings]. */
    public fun encode(settings: ReaderSettings): String = json.encodeToString(JsonElement.serializer(), documentOf(settings))

    /** The document of [settings] as a JSON object. */
    public fun documentOf(settings: ReaderSettings): JsonObject =
        buildJsonObject {
            put("comics", ReaderSettingsWriter.comicsToJson(settings.comics))
            put("novels", ReaderSettingsWriter.novelsToJson(settings.novels))
            putJsonObject("readingModeOverrides") { settings.readingModeOverrides.forEach { (k, v) -> put(k, v.storedName) } }
            putJsonObject("titleReadingModeOverrides") { settings.titleReadingModeOverrides.forEach { (k, v) -> put(k, v.storedName) } }
            putJsonObject("titleColorFilters") {
                settings.titleColorFilters.forEach { (k, v) -> put(k, ReaderSettingsWriter.titleFilterToJson(v)) }
            }
        }

    /** The settings of a stored document. */
    public fun documentFrom(root: JsonObject): ReaderSettings {
        val modes = root.obj("readingModeOverrides")?.modes().orEmpty()
        val titleModes = root.obj("titleReadingModeOverrides")?.modes().orEmpty()
        val filters = LinkedHashMap<String, TitleColorFilter>()
        root.obj("titleColorFilters")?.forEach { (key, value) ->
            (value as? JsonObject)?.let { filters[key] = ReaderSettingsReader.titleFilterFrom(it) }
        }
        return ReaderSettings(
            comics = root.obj("comics")?.let(ReaderSettingsReader::comicsFrom) ?: ComicReaderSettings(),
            novels = root.obj("novels")?.let(ReaderSettingsReader::novelsFrom) ?: NovelReaderSettings(),
            readingModeOverrides = modes,
            titleReadingModeOverrides = titleModes,
            titleColorFilters = filters,
        )
    }

    private fun JsonObject.modes(): Map<String, ComicReadingMode> {
        val out = LinkedHashMap<String, ComicReadingMode>()
        for ((key, value) in this) {
            val name = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
            ComicReadingMode.entries.firstOrNull { it.storedName == name }?.let { out[key] = it }
        }
        return out
    }
}
