package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter

/** The most rounds of release date calls one list gets, so a source that never says it is done cannot ask for ever. */
internal const val MAX_DATE_ROUNDS = 80

/** A fresh list can lack dates the earlier copy already had. The fresh list's own date wins, the known one fills a gap. */
internal fun keepKnownTimes(
    fresh: List<SourceChapter>,
    known: List<SourceChapter>?,
): List<SourceChapter> {
    if (known == null) return fresh
    val times = HashMap<String, Long>()
    for (chapter in known) {
        chapter.timeEpochMillis?.let { times[chapter.id] = it }
    }
    if (times.isEmpty()) return fresh
    return fresh.map { chapter ->
        val time = times[chapter.id]
        if (chapter.timeEpochMillis == null && time != null) chapter.copy(timeEpochMillis = time) else chapter
    }
}

/** [chapters] with the release times of [times] applied by chapter id, or null when none of them changes a chapter. */
internal fun withDates(
    chapters: List<SourceChapter>,
    times: Map<String, Long>,
): List<SourceChapter>? {
    if (times.isEmpty()) return null
    var changed = false
    val updated =
        chapters.map { chapter ->
            val time = times[chapter.id]
            if (time != null && time != chapter.timeEpochMillis) {
                changed = true
                chapter.copy(timeEpochMillis = time)
            } else {
                chapter
            }
        }
    return if (changed) updated else null
}
