package moe.boundless.data.library.backup.library

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.libraryKey

/** What the restore does with one record of the file's library (backup design 6.3). */
internal sealed interface TitleVerdict {
    /** The record has no source id or no manga id. */
    data object Unreadable : TitleVerdict

    /** The title is missing here: insert it and file it on [shelves], which are ids here. */
    data class Add(
        val shelves: Set<String>,
    ) : TitleVerdict

    /** The title is here and lacks [gained], which are ids here: add them and move its update time. */
    data class Gain(
        val gained: Set<String>,
    ) : TitleVerdict

    /** The title is here and lacks nothing the file has. */
    data object Keep : TitleVerdict
}

/**
 * The one rule of which verdict a record gets, shared by a preview and a merge so their counts cannot differ. [saved] holds the
 * list key of every title here and is claimed as records are judged, so a title repeated in the file is present the second time.
 * [shelvesOf] answers which shelves a present title is on now, including what this pass has put on it.
 */
internal class TitleRules(
    private val remap: Map<String, String>,
    private val saved: MutableSet<String>,
    private val shelvesOf: (SeriesRef) -> Set<String>,
) {
    fun judge(entry: LibraryEntry): TitleVerdict {
        val series = entry.series
        if (series.sourceId.isEmpty() || series.mangaId.isEmpty()) return TitleVerdict.Unreadable
        val wanted = entry.categoryIds.mapNotNullTo(HashSet()) { remap[it] }
        if (saved.add(libraryKey(series))) return TitleVerdict.Add(wanted)
        if (wanted.isEmpty()) return TitleVerdict.Keep
        val gained = wanted - shelvesOf(series)
        return if (gained.isEmpty()) TitleVerdict.Keep else TitleVerdict.Gain(gained)
    }
}
