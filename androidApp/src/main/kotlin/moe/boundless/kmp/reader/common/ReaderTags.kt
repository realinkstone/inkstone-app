package moe.boundless.kmp.reader.common

import androidx.compose.ui.Modifier
import moe.boundless.kmp.ui.tag

/**
 * The tag names of the reader and the helper every reader tags file builds on. The benchmark module has no code dependency on the
 * app, so the names the journeys find nodes by are a contract: a rename here breaks them, and `ReaderTagsTest` pins each one. Every
 * other tag lives in the tags file of the task that draws it, built with [of] so they share the `reader_` prefix.
 */
internal object ReaderTags {
    /** Every reader tag starts with this. */
    const val PREFIX: String = "reader_"

    /** The root of the reader screen. */
    const val SCREEN: String = "reader_screen"

    /** The first page picture of a comic once it is on screen, which the open benchmark waits for. */
    const val FIRST_PAGE: String = "reader_first_page"

    /** The long strip list, which the scroll benchmark flings. */
    const val STRIP: String = "reader_strip"

    /** `reader_page_<index>`, one page of a comic. */
    const val PAGE_PREFIX: String = "reader_page_"

    /** The novel body. */
    const val NOVEL: String = "reader_novel"

    /** The page or scroll view of the novel, whose first frame ends the novel open span. */
    const val NOVEL_VIEWPORT: String = "reader_novel_viewport"

    /** The progress scrubber, which the benchmarks drag to a place. */
    const val SCRUBBER: String = "reader_scrubber"

    /** The round close button. */
    const val CLOSE: String = "reader_close"

    /** The pill of the chapter pull hint. */
    const val PULL_HINT: String = "reader_pull_hint"

    /** A tag under the reader prefix: `reader_<area>`, or `reader_<area>_<part>` for one of several. */
    fun of(
        area: String,
        part: String? = null,
    ): String = if (part == null) "$PREFIX$area" else "$PREFIX${area}_$part"

    /** The tag of the page at [index]. */
    fun page(index: Int): String = "$PAGE_PREFIX$index"
}

/** Marks a node for a test or a benchmark, through the app's one helper. */
internal fun Modifier.readerTag(tag: String): Modifier = tag(tag)
