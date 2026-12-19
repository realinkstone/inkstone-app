package moe.boundless.data.backup.format

import moe.boundless.core.model.library.HistoryRecord

/** How a history record without a chapter id travels, since [HistoryRecord] has no null id. */
public object BackupHistory {
    /**
     * The chapter id the reader gives a record whose file has none. Restore drops such a row (Dart skips it), and the
     * preview counts it, so it is read rather than skipped. The writer turns this id back into `null`.
     */
    public const val NO_CHAPTER_ID: String = ""

    /** Whether [record] names a chapter, so restore keeps it. */
    public fun hasChapter(record: HistoryRecord): Boolean = record.chapterId != NO_CHAPTER_ID
}
