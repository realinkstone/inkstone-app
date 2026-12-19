package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ChapterNavigationSettings

/** Where Next or Previous leads. */
internal sealed interface ChapterStep {
    /** Opens chapter [index] of the reader's list. [skipped] read chapters were passed over on the way. */
    data class To(
        val index: Int,
        val skipped: Int,
    ) : ChapterStep

    /**
     * There is no chapter that way. Going forward off the end still finishes the open chapter ([finishesChapter]) so the last
     * chapter of a series gets its read mark. The reader says [message].
     */
    data class End(
        val forward: Boolean,
    ) : ChapterStep {
        /** Whether this step finishes the chapter on screen. */
        val finishesChapter: Boolean get() = forward

        /** The toast text. */
        val message: String get() = if (forward) ALL_CAUGHT_UP else FIRST_CHAPTER
    }

    /** Fixed texts of the two ends. */
    companion object {
        /** Shown when Next has nothing left to open. */
        const val ALL_CAUGHT_UP: String = "You're all caught up. No newer chapters yet."

        /** Shown when Previous has nothing before it. */
        const val FIRST_CHAPTER: String = "This is the first chapter."
    }
}

/** Next and Previous, from every button, key, tap zone, pull and auto advance (the Flutter `_stepChapter` and `_stepTarget`). */
internal object ChapterNavigator {
    /**
     * The chapter Next ([forward]) or Previous opens from [current] among [count] chapters in reading order. With Skip Read
     * Chapters on it is the first unread one that way, and the number passed over is reported for the toast.
     */
    fun step(
        current: Int,
        count: Int,
        forward: Boolean,
        nav: ChapterNavigationSettings,
        isRead: (index: Int) -> Boolean,
    ): ChapterStep {
        val target = nav.stepIndex(current, count, forward, isRead) ?: return ChapterStep.End(forward)
        return ChapterStep.To(target, skipped = kotlin.math.abs(target - current) - 1)
    }

    /** "Skipped 2 read chapters". Null when nothing was skipped. */
    fun skippedMessage(skipped: Int): String? =
        if (skipped <=
            0
        ) {
            null
        } else {
            "Skipped $skipped read ${if (skipped == 1) "chapter" else "chapters"}"
        }

    /**
     * Whether stepping from [current] to [target] counts as finishing [current]: exactly the next chapter, or a skip read step
     * that goes forward. A jump from the chapter sheet claims nothing about the chapters it skips over.
     */
    fun stepsForward(
        current: Int,
        target: Int,
        skipped: Int,
    ): Boolean = target == current + 1 || (skipped > 0 && target > current)
}
