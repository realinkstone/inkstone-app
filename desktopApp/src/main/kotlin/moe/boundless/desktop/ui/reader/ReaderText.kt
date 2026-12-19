package moe.boundless.desktop.ui.reader

import moe.boundless.desktop.reader.PageErrorKind
import moe.boundless.desktop.ui.common.Tr

/** The words the pages and the desktop's own page actions say. The controls and the sheets are the shared Mint ones. */
internal object ReaderText {
    // Pages
    val RETRY: String get() = Tr.t("Retry")

    fun pageLoading(page: Int): String = Tr.f("Loading page {0}", page)

    fun pageError(
        page: Int,
        kind: PageErrorKind,
    ): String =
        Tr.f("Page {0}: ", page) +
            when (kind) {
                PageErrorKind.NoConnection -> Tr.t("No connection")
                PageErrorKind.TimedOut -> Tr.t("Timed out")
                PageErrorKind.ServerError -> Tr.t("Server error")
                PageErrorKind.Unknown -> Tr.t("Couldn’t load this page")
            }

    // The end of a chapter and the break between two
    fun endOf(label: String): String = Tr.f("End of {0}", label)

    val END_OF_SERIES: String get() = Tr.t("End of series")
    val NEXT_CHAPTER_FALLBACK: String get() = Tr.t("the next chapter")

    fun next(label: String): String = Tr.f("Next: {0}", label)

    fun pullUp(label: String): String = Tr.f("Pull up for {0}", label)

    val ZOOM_IN: String get() = Tr.t("Zoom in")
    val ZOOM_OUT: String get() = Tr.t("Zoom out")
    val STRIP_DESCRIPTION: String get() = Tr.t("Comic pages")

    // The picture out of the reader
    val COPY_IMAGE: String get() = Tr.t("Copy image")
    val OPEN_IMAGE: String get() = Tr.t("Open in image viewer")
    val IMAGE_COPIED: String get() = Tr.t("Image copied.")
    val IMAGE_COPY_FAILED: String get() = Tr.t("The image could not be copied.")

    fun imageSaved(name: String): String = Tr.f("Saved {0}.", name)

    val IMAGE_NOT_READY: String get() = Tr.t("That page has not loaded yet.")
    val IMAGE_OPEN_FAILED: String get() = Tr.t("The image could not be opened.")
}
