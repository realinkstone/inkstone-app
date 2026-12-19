package moe.boundless.kmp.player.logic

/**
 * Whether the viewer wants the video playing, so that a pause the viewer made stays paused and a pause the system made (a call took
 * the audio focus for good) is undone when the viewer comes back. A short loss of focus never reaches here as a pause: the player
 * holds the wish and plays again on its own. Pure, so a test pins it.
 */
internal class ResumeIntent {
    private var wantsPlay = false

    /** The player's play when ready flag changed, for [reason] (one of the `PLAY_WHEN_READY_CHANGE_REASON_*` values of Media3). */
    fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        wantsPlay =
            when {
                playWhenReady -> true
                reason == AUDIO_FOCUS_LOSS -> wantsPlay
                else -> false
            }
    }

    /** Whether the viewer coming back should find the video playing although the player is paused. */
    fun shouldResume(
        playWhenReady: Boolean,
        ended: Boolean,
    ): Boolean = wantsPlay && !playWhenReady && !ended

    companion object {
        /** `Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS`. */
        const val AUDIO_FOCUS_LOSS = 2

        /** `Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST`. */
        const val USER_REQUEST = 1

        /** `Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY`. */
        const val AUDIO_BECOMING_NOISY = 3
    }
}
