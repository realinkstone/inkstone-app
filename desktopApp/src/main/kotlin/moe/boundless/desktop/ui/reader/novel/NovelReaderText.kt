package moe.boundless.desktop.ui.reader.novel

import moe.boundless.desktop.ui.common.Tr

/** The words of the novel reader's own parts: the selection bar and the page place. The controls and the sheets are the shared Mint ones. */
internal object NovelReaderText {
    val FIND: String get() = Tr.t("Find in chapter")
    val BOOKMARK: String get() = Tr.t("Bookmark this page")
    val NEXT_CHAPTER: String get() = Tr.t("Next chapter")
    val HIGHLIGHT: String get() = Tr.t("Highlight")
    val NOTE: String get() = Tr.t("Add note")
    val COPY: String get() = Tr.t("Copy")
    val SHARE_CARD: String get() = Tr.t("Share as card")
    val CLEAR_SELECTION: String get() = Tr.t("Clear selection")
    val COPIED: String get() = Tr.t("Copied")
    val END_OF_SERIES: String get() = Tr.t("You are caught up")

    fun place(
        page: Int,
        count: Int,
    ): String = Tr.f("Page {0} of {1}", page + 1, count)
}
