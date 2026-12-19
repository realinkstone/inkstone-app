package moe.boundless.kmp.player.logic

import moe.boundless.data.library.ReadState
import moe.boundless.kmp.player.model.EpisodeEntry

/** How far an episode is watched, from what the app's History and marks say. Pure, so a test pins it. */
internal object WatchedMarks {
    /** 1 for an episode marked watched, the share for one in the middle, 0 for the rest. */
    fun fraction(
        state: ReadState,
        episodeId: String,
    ): Float =
        when {
            episodeId in state.readChapterIds -> 1f
            else -> (state.inProgress[episodeId] ?: 0.0).coerceIn(0.0, 1.0).toFloat()
        }

    /** [episodes] with the watched share of each from [state]. The same list when nothing changes. */
    fun apply(
        episodes: List<EpisodeEntry>,
        state: ReadState,
    ): List<EpisodeEntry> {
        var changed = false
        val next =
            episodes.map { episode ->
                val share = fraction(state, episode.id)
                if (share == episode.watched) {
                    episode
                } else {
                    changed = true
                    episode.copy(watched = share)
                }
            }
        return if (changed) next else episodes
    }
}
