package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.EpisodeEntry

/** The rules of the player's episode list that need no framework. Pure, so a test pins them. */
internal object PlayerEpisodes {
    /** A share of an episode this far along counts as watched. */
    const val WATCHED_FROM = 0.9f

    /** A share below this draws no bar. */
    private const val STARTED_FROM = 0.01f

    /** Whether the viewer has watched the episode to its end, near enough. */
    fun isWatched(fraction: Float): Boolean = fraction >= WATCHED_FROM

    /** The share a thin bar draws, or null when the episode is untouched or already watched. */
    fun barFraction(fraction: Float): Float? = fraction.takeIf { it >= STARTED_FROM && !isWatched(it) }

    /** The episodes of [seasonId], or all of them when it is null. */
    fun inSeason(
        episodes: List<EpisodeEntry>,
        seasonId: String?,
    ): List<EpisodeEntry> = if (seasonId == null) episodes else episodes.filter { it.seasonId == seasonId }

    /** How many episodes a season holds, for its chip. */
    fun count(
        episodes: List<EpisodeEntry>,
        seasonId: String,
    ): Int = episodes.count { it.seasonId == seasonId }

    /** The index to scroll the list to so the current episode shows with one before it for company; 0 when it is not in [shown]. */
    fun scrollIndex(
        shown: List<EpisodeEntry>,
        currentId: String?,
    ): Int {
        val index = shown.indexOfFirst { it.id == currentId }
        return if (index > 0) index - 1 else 0
    }

    /** What a row of the list writes: the number for the small "EP 5" label (null when there is none or no name to put it over) and the name. */
    data class RowLines(
        val label: String?,
        val title: String,
    )

    /**
     * The lines of a row. [title] is the clean name and [number] the episode's number, each possibly empty. With both, the number is the
     * label over the name; with a number only, the one line "Episode 5" says it once; with neither, [untitled].
     */
    fun rowLines(
        number: String,
        title: String,
        episodeWord: (String) -> String,
        untitled: String,
    ): RowLines {
        val num = number.trim().takeIf { it.isNotEmpty() }
        val name = title.trim().takeIf { it.isNotEmpty() }
        return when {
            name != null -> RowLines(num, name)
            num != null -> RowLines(null, episodeWord(num))
            else -> RowLines(null, untitled)
        }
    }

    /** "5:00" style length for the corner of a picture; null when unknown. */
    fun length(seconds: Int?): String? = seconds?.takeIf { it > 0 }?.let { TimeFormat.clock(it.toDouble()) }
}
