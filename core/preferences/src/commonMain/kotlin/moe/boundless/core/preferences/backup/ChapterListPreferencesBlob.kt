package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.core.preferences.reader.text

/**
 * `chapter_list_preferences_store_v1` over [ChapterListPreferences]: hide read, merge duplicates and the two thumbnail choices.
 * The sort direction of the chapter list is Kotlin only and is neither exported nor changed. The store has one setter per field,
 * so a restore is four writes, each a valid setting of its own.
 */
internal class ChapterListPreferencesBlob(
    private val preferences: ChapterListPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.CHAPTER_LIST, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("hideReadChapters", settings.hideRead)
            put("mergeDuplicateChapters", settings.mergeDuplicates)
            put("pageThumbSize", BlobNames.thumbSize.of(settings.pageThumbSize))
            put("pageThumbAspect", BlobNames.thumbAspect.of(settings.pageThumbAspect))
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = ChapterListSettings()
        preferences.setHideRead(incoming.flag("hideReadChapters", defaults.hideRead))
        preferences.setMergeDuplicates(incoming.flag("mergeDuplicateChapters", defaults.mergeDuplicates))
        preferences.setPageThumbSize(BlobNames.thumbSize.read(incoming.text("pageThumbSize"), defaults.pageThumbSize))
        preferences.setPageThumbAspect(BlobNames.thumbAspect.read(incoming.text("pageThumbAspect"), defaults.pageThumbAspect))
    }

    private companion object {
        val FIELDS = setOf("hideReadChapters", "mergeDuplicateChapters", "pageThumbSize", "pageThumbAspect")
    }
}
