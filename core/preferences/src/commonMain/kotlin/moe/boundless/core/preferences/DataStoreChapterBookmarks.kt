package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.model.library.ChapterStars
import moe.boundless.core.preferences.backup.RetainedBlobs

/**
 * [ChapterBookmarks] over the app's DataStore: the whole document is one JSON string under one key. Stars that a restore or a
 * Flutter import left in the retained blobs before this store existed are taken over at the first read.
 */
internal class DataStoreChapterBookmarks(
    private val store: DataStore<Preferences>,
    private val retained: RetainedBlobs,
) : ChapterBookmarks {
    private val taking = Mutex()
    private var taken = false

    // Other keys share this file, so without this an unrelated write would wake every reader.
    override val stars: Flow<ChapterStars> =
        flow {
            takeOver()
            emitAll(store.data.map { ChapterStarsJson.decode(it[KEY]) }.distinctUntilChanged())
        }

    override suspend fun update(change: (ChapterStars) -> ChapterStars) {
        takeOver()
        store.edit { preferences ->
            val current = ChapterStarsJson.decode(preferences[KEY])
            val next = change(current)
            if (next != current) preferences[KEY] = ChapterStarsJson.encodeText(next)
        }
    }

    private suspend fun takeOver() {
        if (taken) return
        taking.withLock {
            if (taken) return
            if (store.data.first()[KEY] == null) {
                retained.get(STORE_KEY)?.let { blob ->
                    val stars = ChapterStarsJson.decode(blob)
                    store.edit { if (it[KEY] == null) it[KEY] = ChapterStarsJson.encodeText(stars) }
                    retained.remove(STORE_KEY)
                }
            }
            taken = true
        }
    }

    companion object {
        const val STORE_KEY = "chapter_bookmarks_store_v1"
        val KEY = stringPreferencesKey(STORE_KEY)
    }
}
