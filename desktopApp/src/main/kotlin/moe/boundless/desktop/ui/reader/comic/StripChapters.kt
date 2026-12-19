package moe.boundless.desktop.ui.reader.comic

/**
 * Which chapter of a stitched strip is in view. The holder cannot compute it, because the tops of the chapters are layout, so the
 * renderer names it in `ComicViewport.chapterId`. This is the rule of the shared stitched strip (the last chapter whose top is
 * at or above the viewport top, with a pixel of slack), kept here in pixels because that task's file is not part of this branch.
 */
internal object StripChapters {
    private const val TOP_SLACK = 1.0

    /**
     * The index of the chapter in view. [tops] are the tops of the stitched chapters in reading order and [viewportTop] the scroll
     * offset, in the same unit. The first chapter is in view until another reaches the top, and an empty list answers 0.
     */
    fun inView(
        tops: List<Double>,
        viewportTop: Double,
    ): Int {
        var current = 0
        for (i in tops.indices) {
            if (tops[i] <= viewportTop + TOP_SLACK) current = i
        }
        return current
    }
}
