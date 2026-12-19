package moe.boundless.data.downloads

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.export.ExportNames

/**
 * What the device holds of [series] when its source cannot be asked: the title as the downloads named it, the cover address they kept
 * and the completed chapters in reading order. A download keeps a label and no number, so the chapters are numbered by that order.
 * Null when no chapter of the title is completed.
 */
public suspend fun DownloadStore.savedTitle(series: SeriesRef): SavedTitle? {
    val records = observeSeries(series).first().filter { it.isCompleted }
    if (records.isEmpty()) return null
    val ordered = ExportNames.sortInReadingOrder(records, labelOf = { it.chapterLabel })
    val chapters =
        ordered.mapIndexed { i, record ->
            SourceChapter(record.chapter.chapterId, record.chapterLabel, (i + 1).toDouble(), record.completedAtEpochMillis, null, null)
        }
    return SavedTitle(ordered.first().mangaTitle, chapters, ordered.firstNotNullOfOrNull { it.coverUrl })
}
