package moe.boundless.core.preferences.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.tts.PronunciationEntry

/** [PronunciationDictionary] over the app's DataStore: the whole list is one JSON string under one key. */
internal class DataStorePronunciationDictionary(
    private val store: DataStore<Preferences>,
) : PronunciationDictionary {
    // Other keys share this file, so without this an unrelated write would wake every reader.
    override val entries: Flow<List<PronunciationEntry>> = store.data.map { PronunciationJson.decode(it[KEY]) }.distinctUntilChanged()

    override suspend fun update(change: (List<PronunciationEntry>) -> List<PronunciationEntry>) {
        store.edit { preferences ->
            val current = PronunciationJson.decode(preferences[KEY])
            val next = change(current)
            if (next != current) preferences[KEY] = PronunciationJson.encode(next)
        }
    }

    companion object {
        const val STORE_KEY = "tts_pronunciation_dictionary_v1"
        val KEY = stringPreferencesKey(STORE_KEY)
    }
}
