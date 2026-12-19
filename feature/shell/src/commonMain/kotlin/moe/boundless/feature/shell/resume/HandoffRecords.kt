package moe.boundless.feature.shell.resume

import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.presence.HandoffTarget

/** The history row a chapter handed over from another device resumes from. Pure. */
internal object HandoffRecords {
    /**
     * This device's own row for the chapter, with the progress the other device reached when it said one (the Flutter `entryFor`); else
     * a row made from what the other device said, with the title and source named by their ids when it left the words out. The chapter
     * label is empty: the resolver finds the chapter by its id and index, and the reader names it once it opens.
     */
    fun of(
        target: HandoffTarget,
        records: List<HistoryRecord>,
        nowMillis: Long,
    ): HistoryRecord {
        val local = records.firstOrNull { it.series == target.series && it.chapterId == target.chapterId }
        if (local != null) return target.progress?.let { local.copy(progressFraction = it) } ?: local
        return HistoryRecord(
            series = target.series,
            chapterId = target.chapterId,
            sourceLabel = target.sourceLabel ?: target.series.sourceId,
            title = target.title ?: target.series.mangaId,
            chapterLabel = "",
            chapterIndex = target.chapterIndex,
            chapterNumber = null,
            progressFraction = target.progress ?: 0.0,
            timeReadMs = 0L,
            isNovel = target.isNovel,
            timestampEpochMillis = nowMillis,
            updatedAtEpochMillis = nowMillis,
            coverUrl = null,
        )
    }
}
