package moe.boundless.data.library.pages

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.STALL_GRACE_MILLIS
import moe.boundless.core.model.library.StatusNames

/**
 * The status a Library card shows, as a SQL expression over a title row, so the status filter finds exactly what the badges say.
 * [source] reads the raw text the way `parseMangaStatus` does (the texts of [StatusNames], upper case), and [shown] is
 * `libraryStatus` over it and the stored tracker word: a test runs both against the Kotlin rule. Every value is a constant of this
 * file, so it is written into the statement and binds nothing.
 */
internal object StatusSql {
    private val known = listOf(MangaStatus.Ongoing, MangaStatus.Completed, MangaStatus.Hiatus, MangaStatus.Cancelled)

    /** The source's own word: the name of the status its raw text means, or Unknown. */
    fun source(alias: String): String =
        buildString {
            append("CASE")
            for (status in known) {
                append(" WHEN UPPER($alias.status) IN (")
                append(StatusNames.rawNames(status).joinToString(", ") { quote(it) })
                append(") THEN ").append(quote(status.name))
            }
            append(" ELSE ").append(quote(MangaStatus.Unknown.name)).append(" END")
        }

    /**
     * The word the card shows. A row with no tracker word keeps the source's. Otherwise, as `effectiveStatus` decides it: a source
     * that said Completed or Cancelled keeps its word, a stalled tracker word (Hiatus, Cancelled) beats Ongoing, Cancelled beats
     * Hiatus, and any tracker word beats Unknown, except where a chapter is fresh: it came out within the grace before the
     * tracker's answer, or after it.
     */
    fun shown(alias: String): String {
        val source = "(${source(alias)})"
        val tracker = "$alias.trackerStatus"
        val latest = "$alias.latestChapterAtEpochMillis"
        val fresh = "($latest > 0 AND MAX($alias.trackerStatusAtEpochMillis, $latest) - $latest < $STALL_GRACE_MILLIS)"
        val stalled = "$tracker IN (${quote(MangaStatus.Hiatus.name)}, ${quote(MangaStatus.Cancelled.name)})"
        val hiatus = quote(MangaStatus.Hiatus.name)
        val cancelled = quote(MangaStatus.Cancelled.name)
        return "CASE" +
            " WHEN $tracker IS NULL OR $alias.trackerStatusAtEpochMillis IS NULL THEN $source" +
            " WHEN $tracker = ${quote(MangaStatus.Unknown.name)} OR $tracker = $source THEN $source" +
            " WHEN $source IN (${quote(MangaStatus.Completed.name)}, $cancelled) THEN $source" +
            " WHEN $source = $hiatus THEN CASE WHEN $tracker = $cancelled AND NOT $fresh THEN $cancelled ELSE $hiatus END" +
            " WHEN $source = ${quote(MangaStatus.Ongoing.name)} THEN" +
            " CASE WHEN $stalled AND NOT $fresh THEN $tracker ELSE ${quote(MangaStatus.Ongoing.name)} END" +
            " ELSE CASE WHEN $stalled AND $fresh THEN ${quote(MangaStatus.Unknown.name)} ELSE $tracker END" +
            " END"
    }

    private fun quote(text: String): String = "'" + text.replace("'", "''") + "'"
}
