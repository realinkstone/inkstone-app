package moe.boundless.feature.reader.open

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderTitle

/** What a successful open shows before any pages: the title card and the chapter with its neighbours. Pure. */
internal object OpenedState {
    fun title(
        ready: OpenResult.Ready,
        route: ChapterRef,
        incognito: Boolean,
    ): ReaderTitle =
        ReaderTitle(
            series = route.series,
            title = ready.details.title,
            sourceName = ready.source.name,
            cover = ready.details.image?.let { ImageRef(it, ready.source.id, ready.details.headers) },
            coverBlurred = false,
            incognito = incognito || ready.source.alwaysIncognito,
        )

    /** The chapter at the open index, labelled by its place in the source's own list and with its neighbours in the reader's. */
    fun chapter(ready: OpenResult.Ready): ReaderChapter {
        val current = ready.list.chapters[ready.index]
        val raw = ready.list.rawIndexOf(current.id)
        val previous = ready.list.chapters.getOrNull(ready.index - 1)
        val next = ready.list.chapters.getOrNull(ready.index + 1)
        return ReaderChapter(
            id = current.id,
            label = current.labelAt(if (raw >= 0) raw else ready.index),
            number = current.number,
            position = ready.index,
            count = ready.list.chapters.size,
            hasPrevious = previous != null,
            hasNext = next != null,
            nextLabel = next?.labelAt(ready.index + 1),
            previousLabel = previous?.labelAt(ready.index - 1),
        )
    }
}
