package moe.boundless.core.model

/** One chapter in a source's chapter list. */
public data class SourceChapter(
    val id: String,
    val name: String,
    val number: Double,
    /** Release time in epoch milliseconds, or null while the source has not said. */
    val timeEpochMillis: Long?,
    /** The scanlation group, null for the many sources that declare none. */
    val scanlator: String?,
    /** The collected volume this chapter belongs to. Text, because a label is not always a number. */
    val volume: String?,
    /** The season a video episode belongs to, as the source numbers it. 0 is the specials. Null when the source does not say. */
    val season: Int? = null,
    /** The source's own name for the season ("Season 2", "Zeppelin Arc"), or null. */
    val seasonLabel: String? = null,
    /** A picture of the season the episode belongs to, or null. */
    val seasonCover: String? = null,
    /** A picture of the episode (a frame or the site's thumbnail), or null. */
    val thumbnail: String? = null,
    /** The length of an episode in seconds, or null. */
    val durationSeconds: Int? = null,
    /** What happens in the episode, or null. */
    val summary: String? = null,
    /** The episode's own name, without an "Episode 5" prefix, when the source sends it apart from [name]. */
    val title: String? = null,
    /** The language the chapter is written in, as the source names it (a code such as `en` or `pt-br`), or null. */
    val language: String? = null,
) {
    /** The name, or "Chapter N" by reading order when a source leaves it blank. [index] counts from zero. */
    public fun labelAt(index: Int): String = if (name.isNotBlank()) name else "Chapter ${index + 1}"
}

/** Release times a source fills in after the chapter list, one batch per call. */
public data class ChapterDates(
    /** Chapter id to release time in epoch milliseconds. */
    val times: Map<String, Long>,
    /** True once the source has nothing more to add, so the caller stops asking. */
    val done: Boolean,
)
