package moe.boundless.data.reader.backup

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.novel.NovelMark

/** One mark of a backup: the title it belongs to and the mark itself. The Flutter file keeps these under `"extension|manga"`. */
public data class NovelMarkRecord(
    /** The title the mark belongs to. */
    val series: SeriesRef,
    /** The mark. */
    val mark: NovelMark,
)
