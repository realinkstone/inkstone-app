package moe.boundless.core.preferences.reader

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
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.preferences.backup.RetainedBlobs

/**
 * [TextReplaceRules] over the app's DataStore: the whole document is one JSON string under one key. A restore or a Flutter import
 * that came before this store existed left the rules in the retained blobs, so the first read takes them over from there.
 */
internal class DataStoreTextReplaceRules(
    private val store: DataStore<Preferences>,
    private val retained: RetainedBlobs,
) : TextReplaceRules {
    private val taking = Mutex()
    private var taken = false

    // Other keys share this file, so without this an unrelated write would wake every reader.
    override val document: Flow<TextReplaceDocument> =
        flow {
            takeOver()
            emitAll(store.data.map { TextReplaceJson.decode(it[KEY]) }.distinctUntilChanged())
        }

    override suspend fun update(change: (TextReplaceDocument) -> TextReplaceDocument) {
        takeOver()
        store.edit { preferences ->
            val current = TextReplaceJson.decode(preferences[KEY])
            val next = change(current)
            if (next != current) preferences[KEY] = TextReplaceJson.encodeText(next)
        }
    }

    private suspend fun takeOver() {
        if (taken) return
        taking.withLock {
            if (taken) return
            if (store.data.first()[KEY] == null) {
                retained.get(STORE_KEY)?.let { blob ->
                    val rules = TextReplaceJson.decode(blob)
                    store.edit { if (it[KEY] == null) it[KEY] = TextReplaceJson.encodeText(rules) }
                    retained.remove(STORE_KEY)
                }
            }
            taken = true
        }
    }

    companion object {
        const val STORE_KEY = "text_replace_rules_store_v1"
        val KEY = stringPreferencesKey(STORE_KEY)
    }
}
