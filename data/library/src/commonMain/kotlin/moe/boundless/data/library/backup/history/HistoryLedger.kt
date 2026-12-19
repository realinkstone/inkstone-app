package moe.boundless.data.library.backup.history

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord

/** The key of a history row. */
internal data class HistoryKey(
    val sourceId: String,
    val mangaId: String,
    val chapterId: String,
) {
    val series: SeriesRef get() = SeriesRef(sourceId, mangaId)
}

/** The chapter id the backup reader gives a history record whose file has none (`BackupHistory.NO_CHAPTER_ID`). */
internal const val NO_CHAPTER_ID: String = ""

/** What a history record of the file does to the rows that are here. */
internal enum class HistoryVerdict {
    /** No chapter id: skipped. */
    Unreadable,

    /** No row of that chapter: inserted. */
    Add,

    /** A row of that chapter that the record beats by a strictly newer timestamp: replaced. */
    Replace,

    /** A row of that chapter that the record does not beat. */
    Keep,
}

/** The records of the file whose row the cap dropped, by what they were judged before. */
internal class DroppedRecords(
    val adds: Int = 0,
    val replaces: Int = 0,
    val keeps: Int = 0,
) {
    val total: Int get() = adds + replaces + keeps
}

/** The rows a cap pushes out, split by where they came from. */
internal class HistoryCut(
    /** Keys that were here before the merge: their reading time moves to the bank. */
    val local: List<HistoryKey>,
    /** Keys that only the file brought: dropped, never banked. */
    val incoming: List<HistoryKey>,
    /** Every record of the file that named one of the [incoming] keys. */
    val dropped: DroppedRecords = DroppedRecords(),
)

/**
 * The plan of a history merge, kept in memory: the key and time of every row here and, as the file is read, of every row the
 * file brings. A preview and a merge judge each record on it, so they cannot disagree, and it decides which rows the cap pushes
 * out without a query. It holds a key and a time per row, never a row.
 */
internal class HistoryLedger(
    stored: Iterable<Pair<HistoryKey, Long>>,
) {
    private val times = HashMap<HistoryKey, Long>()
    private val here = HashSet<HistoryKey>()
    private val changed = HashSet<HistoryKey>()

    // How a key only the file brought was judged each time it came up, so the records of a key the cap drops can be taken back.
    private val fates = HashMap<HistoryKey, IntArray>()

    init {
        for ((key, time) in stored) {
            times[key] = time
            here += key
        }
    }

    /** Judges [record] against the rows here and the records before it, and remembers what it will do. */
    fun judge(record: HistoryRecord): HistoryVerdict {
        if (record.chapterId == NO_CHAPTER_ID) return HistoryVerdict.Unreadable
        val key = HistoryKey(record.series.sourceId, record.series.mangaId, record.chapterId)
        val known = times[key]
        return when {
            known == null -> {
                times[key] = record.timestampEpochMillis
                changed += key
                fates[key] = IntArray(FATES)
                HistoryVerdict.Add
            }

            record.timestampEpochMillis > known -> {
                times[key] = record.timestampEpochMillis
                changed += key
                fates[key]?.let { it[REPLACED]++ }
                HistoryVerdict.Replace
            }

            else -> {
                fates[key]?.let { it[KEPT]++ }
                HistoryVerdict.Keep
            }
        }
    }

    /** The rows beyond the newest [cap], by time then key, which is the order of the table's recent index. */
    fun cut(cap: Int): HistoryCut {
        if (times.size <= cap) return HistoryCut(emptyList(), emptyList())
        val ordered = times.entries.sortedWith(NEWEST_FIRST)
        val beyond = ordered.subList(cap, ordered.size).map { it.key }
        val (local, incoming) = beyond.partition { it in here }
        var replaces = 0
        var keeps = 0
        for (key in incoming) {
            replaces += fates.getValue(key)[REPLACED]
            keeps += fates.getValue(key)[KEPT]
        }
        return HistoryCut(local, incoming, DroppedRecords(adds = incoming.size, replaces = replaces, keeps = keeps))
    }

    /** The titles whose history ended up different: what the merge wrote and the cap did not take back, and what the cap removed. */
    fun touchedSeries(cut: HistoryCut): Set<SeriesRef> {
        val touched = HashSet<SeriesRef>()
        val dropped = cut.incoming.toHashSet()
        for (key in changed) if (key !in dropped) touched += key.series
        for (key in cut.local) touched += key.series
        return touched
    }

    private companion object {
        const val FATES = 2
        const val REPLACED = 0
        const val KEPT = 1

        val NEWEST_FIRST: Comparator<Map.Entry<HistoryKey, Long>> =
            compareByDescending<Map.Entry<HistoryKey, Long>> { it.value }
                .thenBy { it.key.sourceId }
                .thenBy { it.key.mangaId }
                .thenBy { it.key.chapterId }
    }
}
