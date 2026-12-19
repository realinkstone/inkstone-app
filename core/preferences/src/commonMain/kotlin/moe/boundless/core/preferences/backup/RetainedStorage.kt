package moe.boundless.core.preferences.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where the one retained document lives: a text that is read whole and replaced atomically. */
internal interface RetainedStorage {
    /** The text now, or null when nothing was ever kept. */
    suspend fun read(): String?

    /** Replaces the text with what [transform] makes of it. Null removes it. The read and the write are one step. */
    suspend fun update(transform: (String?) -> String?)
}

/** The document under `backup_retained_stores_v1` in the app's DataStore. */
internal class DataStoreRetainedStorage(
    private val store: DataStore<Preferences>,
) : RetainedStorage {
    // A key that holds another type reads as missing instead of crashing.
    override suspend fun read(): String? = store.data.first().asMap()[KEY] as? String

    override suspend fun update(transform: (String?) -> String?) {
        store.edit { preferences ->
            val next = transform(preferences.asMap()[KEY] as? String)
            if (next == null) preferences.remove(KEY) else preferences[KEY] = next
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("backup_retained_stores_v1")
    }
}

/** The document in memory, for tests. */
internal class MemoryRetainedStorage : RetainedStorage {
    private val lock = Mutex()
    private var text: String? = null

    override suspend fun read(): String? = lock.withLock { text }

    override suspend fun update(transform: (String?) -> String?) {
        lock.withLock { text = transform(text) }
    }
}
