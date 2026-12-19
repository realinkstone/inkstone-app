package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.ReadingCacheLimit

internal class DataStoreReadingCachePreferences(
    private val store: DataStore<Preferences>,
) : ReadingCachePreferences {
    override val limit: Flow<ReadingCacheLimit> = store.data.map { ReadingCacheLimit.ofStored(it[KEY]) }.distinctUntilChanged()

    override suspend fun setLimit(limit: ReadingCacheLimit) {
        store.edit { it[KEY] = limit.stored }
    }

    override suspend fun current(): ReadingCacheLimit = limit.first()

    private companion object {
        val KEY = stringPreferencesKey("reading_cache_limit")
    }
}
