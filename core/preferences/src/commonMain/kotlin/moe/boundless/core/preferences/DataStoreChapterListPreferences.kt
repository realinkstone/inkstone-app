package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.reader.storedEnum
import moe.boundless.core.model.reader.storedName

internal class DataStoreChapterListPreferences(
    private val store: DataStore<Preferences>,
) : ChapterListPreferences {
    // Other keys share this file, so without this an unrelated write would re-run every chapter list.
    override val settings: Flow<ChapterListSettings> = store.data.map { it.toChapterListSettings() }.distinctUntilChanged()

    override suspend fun setHideRead(enabled: Boolean) {
        store.edit { it[HIDE_READ] = enabled }
    }

    override suspend fun setMergeDuplicates(enabled: Boolean) {
        store.edit { it[MERGE_DUPLICATES] = enabled }
    }

    override suspend fun setGrid(enabled: Boolean) {
        store.edit { it[GRID] = enabled }
    }

    override suspend fun setNewestFirst(enabled: Boolean) {
        store.edit { it[NEWEST_FIRST] = enabled }
    }

    override suspend fun setPageThumbSize(size: PageThumbSize) {
        store.edit { it[PAGE_THUMB_SIZE] = size.storedName }
    }

    override suspend fun setPageThumbAspect(aspect: PageThumbAspect) {
        store.edit { it[PAGE_THUMB_ASPECT] = aspect.storedName }
    }

    private fun Preferences.toChapterListSettings(): ChapterListSettings {
        val defaults = ChapterListSettings()
        return ChapterListSettings(
            hideRead = this[HIDE_READ] ?: defaults.hideRead,
            mergeDuplicates = this[MERGE_DUPLICATES] ?: defaults.mergeDuplicates,
            newestFirst = this[NEWEST_FIRST] ?: defaults.newestFirst,
            grid = this[GRID] ?: defaults.grid,
            pageThumbSize = storedEnum(this[PAGE_THUMB_SIZE], defaults.pageThumbSize),
            pageThumbAspect = storedEnum(this[PAGE_THUMB_ASPECT], defaults.pageThumbAspect),
        )
    }

    private companion object {
        val HIDE_READ = booleanPreferencesKey("chapter_hide_read")
        val MERGE_DUPLICATES = booleanPreferencesKey("chapter_merge_duplicates")
        val NEWEST_FIRST = booleanPreferencesKey("chapter_newest_first")
        val GRID = booleanPreferencesKey("chapter_grid")
        val PAGE_THUMB_SIZE = stringPreferencesKey("chapter_page_thumb_size")
        val PAGE_THUMB_ASPECT = stringPreferencesKey("chapter_page_thumb_aspect")
    }
}
