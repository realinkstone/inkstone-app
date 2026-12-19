package moe.boundless.kmp.benchmark

/**
 * The resource ids the reader journeys find nodes by, which the app exposes from its test tags. This module has no code
 * dependency on the app, so these strings are the contract and a rename changes both sides. The reader's own names live in
 * `reader/common/ReaderTags.kt` of the app and `ReaderTagsTest` pins them; the few that belong to the chrome, the comic and
 * the novel are pinned by `ChromeTagsTest`, `ComicTagsTest` and `NovelTagsTest`.
 */
internal object ReaderTags {
    /** The root of the reader screen: present while the reader is open, gone when it has closed. */
    const val SCREEN = "reader_screen"

    /** The first page of a comic, once it has produced a decoded frame. A placeholder never carries it. */
    const val FIRST_PAGE = "reader_first_page"

    /** The long strip list, which the scroll benchmark flings. */
    const val STRIP = "reader_strip"

    /** `reader_page_<index>`, one page of a comic that is not the decoded first page. */
    const val PAGE_PREFIX = "reader_page_"

    /** The novel body. */
    const val NOVEL = "reader_novel"

    /** The page or scroll view of the novel, whose first frame ends the novel open span. */
    const val NOVEL_VIEWPORT = "reader_novel_viewport"

    /** The progress scrubber of the dock, which a touch moves at once. */
    const val SCRUBBER = "reader_scrubber"

    /** The round close button of the top edge. */
    const val CLOSE = "reader_close"

    /** The play and pause disc of the dock: it starts the auto scroll of a strip. */
    const val DOCK_PLAY = "reader_dock_play"

    /** The end of chapter block at the bottom of a strip. */
    const val END_BLOCK = "reader_end_block"

    /** The capsule action that switches a novel between Scroll and Paged. Its tag is `reader_action_` and `TopActionId.Layout`'s part. */
    const val LAYOUT_ACTION = "reader_action_layout"

    /** The capsule action that turns the page direction. The capsule has it only while a novel is Paged, which is how a journey tells. */
    const val DIRECTION_ACTION = "reader_action_direction"
}
