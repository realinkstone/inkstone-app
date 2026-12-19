package moe.boundless.desktop.ui.reader

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.desktop.ui.reader.comic.ComicFixtures
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderChrome
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderTitle
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind

/** States of the chrome for the tests of the pure rules. */
internal object ChromeFixtures {
    fun title(incognito: Boolean = false): ReaderTitle =
        ReaderTitle(
            series = SeriesRef("source", "series"),
            title = "A Series",
            sourceName = "Source",
            cover = null,
            coverBlurred = false,
            incognito = incognito,
        )

    fun chapter(
        position: Int = 2,
        count: Int = 10,
        label: String = "Chapter 3",
    ): ReaderChapter =
        ReaderChapter(
            id = "c$position",
            label = label,
            number = position + 1.0,
            position = position,
            count = count,
            hasPrevious = position > 0,
            hasNext = position < count - 1,
            nextLabel = null,
            previousLabel = null,
        )

    /** A comic open on a chapter of [pages] pages. */
    fun comic(
        mode: ComicReadingMode = ComicReadingMode.LongStrip,
        pages: Int = 20,
        progress: ReaderProgress = ReaderProgress(),
        chapter: ReaderChapter = chapter(),
        settings: ComicReaderSettings = ComicReaderSettings(),
        chromeVisible: Boolean = true,
        incognito: Boolean = false,
    ): ReaderUiState =
        ReaderUiState(
            phase = ReaderPhase.Ready,
            kind = ReaderKind.Comic,
            title = title(incognito),
            chapter = chapter,
            body = ReaderBody.Comic(ComicFixtures.book(ComicFixtures.chapter(chapter.id, pages))),
            progress = progress,
            chrome = ReaderChrome(chromeVisible),
            comicSettings = settings.copy(readingMode = mode),
        )

    /** A novel open on a chapter with [paragraphs] paragraphs. */
    fun novel(
        mode: NovelReadingMode = NovelReadingMode.Scroll,
        paragraphs: List<String> = listOf("Once upon a time."),
        progress: ReaderProgress = ReaderProgress(),
        chapter: ReaderChapter = chapter(),
        settings: NovelReaderSettings = NovelReaderSettings(),
        chromeVisible: Boolean = true,
    ): ReaderUiState =
        ReaderUiState(
            phase = ReaderPhase.Ready,
            kind = ReaderKind.Novel,
            title = title(),
            chapter = chapter,
            body = ReaderBody.Novel(NovelText(chapter.id, "Chapter", paragraphs, landing = null, marks = emptyList())),
            progress = progress,
            chrome = ReaderChrome(chromeVisible),
            novelSettings = settings.copy(readingMode = mode),
        )
}
