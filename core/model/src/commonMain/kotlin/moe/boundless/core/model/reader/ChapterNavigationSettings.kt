package moe.boundless.core.model.reader

/**
 * How the readers move from one chapter to the next or the previous one, for the comic and the novel reader alike (the
 * Flutter `ChapterNavigationSettings`). It replaces the old Chapter Transition and Pull to Change Chapter pair, and a saved
 * copy of those carries over (see the legacy functions).
 *
 * Buttons ends a long strip chapter with a card holding Next; a paged comic and a novel have the bar buttons. Pull adds a
 * drag past either end with a hint ("Pull for Chapter 31", then "Release for Chapter 31") and one haptic tick at the
 * threshold on a touch screen. Auto Advance opens the next chapter by itself at the end. Infinite Scroll stitches the next
 * chapter onto a long strip under a divider and acts as Auto Advance where there is no strip to continue.
 */
public data class ChapterNavigationSettings(
    val mode: ChapterNavigationMode = ChapterNavigationMode.Buttons,
    /** Pull only. */
    val pullSensitivity: PullSensitivity = PullSensitivity.Normal,
    /** Pull only, touch screens only: a tick when the pull reaches the threshold. */
    val pullHaptics: Boolean = true,
    /** Starts loading the next chapter before the end. Infinite Scroll always loads ahead and ignores it. */
    val preloadNextChapter: Boolean = true,
    /** Next, Previous and a pull pass over chapters already read, when an unread one lies that way. */
    val skipReadChapters: Boolean = false,
) {
    /** Buttons mode. */
    val isButtons: Boolean get() = mode == ChapterNavigationMode.Buttons

    /** Pull mode. */
    val isPull: Boolean get() = mode == ChapterNavigationMode.Pull

    /** Auto Advance mode. */
    val isAuto: Boolean get() = mode == ChapterNavigationMode.AutoAdvance

    /** Infinite Scroll mode. */
    val isInfinite: Boolean get() = mode == ChapterNavigationMode.InfiniteScroll

    /** The next chapter opens by itself at the end: Auto Advance, and Infinite Scroll in a reader with no strip to run on. */
    val advancesByItself: Boolean get() = isAuto || isInfinite

    /** Whether the next chapter should be fetched ahead of the end. */
    val preloadsNext: Boolean get() = preloadNextChapter && !isInfinite

    /**
     * Whether a view shorter than its viewport still lets the finger drag past its ends (`alwaysBounceVertical` on Apple,
     * `overScrollMode` always on Android, an allowed scroll elasticity on the Mac). Pull needs the drag to measure, and Auto Advance
     * and Infinite Scroll step on a drag past the end, so a one page chapter must not refuse it. The Flutter screens pass
     * `AlwaysScrollableScrollPhysics` for these modes; a long strip did so in Buttons mode too, which is [strip].
     */
    public fun overscrollsShortContent(strip: Boolean): Boolean = strip || !isButtons

    /** The pull distance in dp or points for the chosen sensitivity. */
    val pullThreshold: Double get() = pullSensitivity.threshold

    /** How far along a pull of [distance] is, 0 to 1. */
    public fun pullProgress(distance: Double): Double = (distance / pullThreshold).coerceIn(0.0, 1.0)

    /** Whether letting go after a pull of [distance] opens the chapter. */
    public fun pullArmed(distance: Double): Boolean = distance >= pullThreshold

    /**
     * The index Next ([forward]) or Previous opens from [current] among [count] chapters in reading order, or null when
     * there is none that way. With [skipReadChapters] on it is the first chapter that way for which [isRead] is false; when
     * every chapter that way is read it is the plain neighbour, so the button never goes missing.
     */
    public fun stepIndex(
        current: Int,
        count: Int,
        forward: Boolean,
        isRead: (index: Int) -> Boolean,
    ): Int? {
        val step = if (forward) 1 else -1
        val neighbour = current + step
        if (neighbour < 0 || neighbour >= count) return null
        if (!skipReadChapters) return neighbour
        var i = neighbour
        while (i in 0 until count) {
            if (!isRead(i)) return i
            i += step
        }
        return neighbour
    }

    /** The old Chapter Transition value this mode stands for. Pull is Manual. */
    val legacyTransition: ChapterTransitionMode
        get() =
            when (mode) {
                ChapterNavigationMode.Buttons, ChapterNavigationMode.Pull -> ChapterTransitionMode.Manual
                ChapterNavigationMode.AutoAdvance -> ChapterTransitionMode.AutoAdvance
                ChapterNavigationMode.InfiniteScroll -> ChapterTransitionMode.InfiniteScroll
            }

    /** Set as the old Chapter Transition would be. Manual keeps Pull when it is already chosen. */
    public fun withLegacyTransition(value: ChapterTransitionMode): ChapterNavigationSettings =
        copy(
            mode =
                when (value) {
                    ChapterTransitionMode.Manual -> if (isPull) ChapterNavigationMode.Pull else ChapterNavigationMode.Buttons
                    ChapterTransitionMode.AutoAdvance -> ChapterNavigationMode.AutoAdvance
                    ChapterTransitionMode.InfiniteScroll -> ChapterNavigationMode.InfiniteScroll
                },
        )

    /** Set as the old Pull to Change Chapter toggle would be. It did nothing outside Manual, so outside Buttons and Pull this changes nothing. */
    public fun withLegacyPull(value: Boolean): ChapterNavigationSettings {
        if (!isButtons && !isPull) return this
        return copy(mode = if (value) ChapterNavigationMode.Pull else ChapterNavigationMode.Buttons)
    }

    /** Reading the stored form. */
    public companion object {
        /**
         * The mode the old comic keys stand for: Manual with the pull toggle on is Pull, Manual otherwise is Buttons,
         * Auto-Advance and Infinite Scroll keep their names. An unknown old value is Manual.
         */
        public fun legacyMode(
            transition: ChapterTransitionMode,
            pullToChangeChapter: Boolean,
        ): ChapterNavigationMode =
            when (transition) {
                ChapterTransitionMode.Manual -> if (pullToChangeChapter) ChapterNavigationMode.Pull else ChapterNavigationMode.Buttons
                ChapterTransitionMode.AutoAdvance -> ChapterNavigationMode.AutoAdvance
                ChapterTransitionMode.InfiniteScroll -> ChapterNavigationMode.InfiniteScroll
            }
    }
}
