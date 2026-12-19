package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.EpisodeEntry

/**
 * The route episode ids that name no episode, for a Play button that knows only the title (the Browse hero, a hold menu). The
 * player resolves them once its list is in: [FIRST] is the lowest numbered episode, [RESUME] is where the viewer stopped, else the
 * first. Pure, so a test pins it.
 */
internal object FirstEpisode {
    /** Play Episode 1: the first episode of the list, whatever the source's own order. */
    const val FIRST = "first"

    /** Play: the episode the viewer stopped in, the one after a finished one, else the first. */
    const val RESUME = "resume"

    /** Whether [id] names a rule and not an episode. */
    fun isMarker(id: String): Boolean = id == FIRST || id == RESUME

    /** The episode [marker] stands for in [episodes], which are in play order. Null for an empty list or an id that is no marker. */
    fun pick(
        marker: String,
        episodes: List<EpisodeEntry>,
    ): EpisodeEntry? =
        when (marker) {
            FIRST -> episodes.firstOrNull()
            RESUME -> resume(episodes)
            else -> null
        }

    private fun resume(episodes: List<EpisodeEntry>): EpisodeEntry? {
        val furthest = episodes.indexOfLast { PlayerEpisodes.barFraction(it.watched) != null || PlayerEpisodes.isWatched(it.watched) }
        if (furthest < 0) return episodes.firstOrNull()
        val episode = episodes[furthest]
        if (!PlayerEpisodes.isWatched(episode.watched)) return episode
        // The furthest one is finished: the next one, or the first again when the viewer has seen them all.
        return episodes.getOrNull(furthest + 1) ?: episodes.first()
    }
}
