package moe.boundless.core.preferences.reader

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.tts.PronunciationEntry

/**
 * The reader's pronunciation dictionary: every word they said another way, for every title, a source or one title. The listen
 * controller, the editor page and the reader sheet all read one list, so a change shows everywhere at once.
 */
public interface PronunciationDictionary {
    /** The entries now and after every change. */
    public val entries: Flow<List<PronunciationEntry>>

    /** Applies [change] to the stored list atomically. A change that returns its input writes nothing. */
    public suspend fun update(change: (List<PronunciationEntry>) -> List<PronunciationEntry>)

    /** Adds [entry], or replaces the one with its id. */
    public suspend fun upsert(entry: PronunciationEntry) {
        update { list -> if (list.any { it.id == entry.id }) list.map { if (it.id == entry.id) entry else it } else list + entry }
    }

    /** Removes the entry with [id]. */
    public suspend fun remove(id: String) {
        update { list -> list.filterNot { it.id == id } }
    }
}
