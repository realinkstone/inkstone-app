package moe.boundless.feature.reader.sheets

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeChapterListPreferences
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.ChapterPagesView
import moe.boundless.feature.reader.ChapterSheetState
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.ReaderHost
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** Holds the host the fixture builds, which the controllers' own factory hands over. */
internal class SheetsHostBox {
    lateinit var host: ReaderHost
}

/** One `chapterPages` call the source was asked for. A held call waits for the test to answer it. */
internal class PagesCall(
    val chapterId: String,
    val bypassCache: Boolean,
) {
    val answer = CompletableDeferred<Outcome<ChapterContent>>()
}

/** What the source answers for a chapter's pages, with the calls it saw and the chapters whose calls wait for the test. */
internal class PagesScript {
    /** Every call, in order. The open of the reader makes the first. */
    val calls = mutableListOf<PagesCall>()

    /** The chapters whose calls wait to be answered through [PagesCall.answer]. */
    val held = mutableSetOf<String>()

    /** The chapters the source fails for. */
    val failing = mutableSetOf<String>()

    /** What the source answers for a chapter, [fallback] when it holds nothing. */
    val answers = mutableMapOf<String, ChapterContent>()
    var fallback: (String) -> ChapterContent = { comicPages(3) }

    suspend fun serve(
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        val call = PagesCall(chapterId, bypassCache)
        calls += call
        if (chapterId in held) return call.answer.await()
        if (chapterId in failing) return Outcome.Failure(FAILURE)
        return Outcome.Success(answers[chapterId] ?: fallback(chapterId))
    }

    /** The calls made for [chapterId], in order. */
    fun callsFor(chapterId: String): List<PagesCall> = calls.filter { it.chapterId == chapterId }
}

/**
 * The reader over the real holder, session and controllers, over fakes, with the host in hand. A test sends the events a view
 * would and reads the sheet from the state. The reader opens on `c2` of five chapters unless a test says otherwise.
 */
internal class SheetsRig(
    val fixture: ReaderFixture,
    private val box: SheetsHostBox,
    val script: PagesScript,
) {
    val host: ReaderHost get() = box.host
    val state: ReaderUiState get() = fixture.state
    val chapterList: FakeChapterListPreferences get() = fixture.chapterList
    val readMarks: FakeReadMarks get() = fixture.readMarks

    /** Builds the holder and runs what is due now: the chapter is open, its body shown. */
    fun start() = fixture.settle()

    fun settle() = fixture.settle()

    /** Sends [event] and lets the lane run what is due. */
    fun send(event: ReaderEvent) {
        fixture.send(event)
        fixture.settle()
    }

    /** Runs [block] on the lane as another part of the reader would, then lets the lane run what is due. */
    fun onLane(block: suspend () -> Unit) {
        host.scope.launch(host.lane) { block() }
        fixture.settle()
    }

    /** The read chapters of the title, as the library holds them. */
    fun markRead(vararg ids: String) {
        readMarks.set(SERIES, ReadState(readChapterIds = ids.toSet()))
        fixture.settle()
    }

    /** The chapter sheet in front, or null. */
    val sheet: ReaderSheet.Chapters? get() = state.sheet as? ReaderSheet.Chapters

    /** The state of the chapter sheet, failing the test when another sheet or none is in front. */
    val chapters: ChapterSheetState get() = assertIs<ReaderSheet.Chapters>(state.sheet).state

    /** Opens the chapter sheet as the dock's title does. */
    fun openChapters(): ChapterSheetState {
        send(ReaderEvent.OpenChapterSheet)
        return chapters
    }

    /** The Pages tab of the sheet in front, failing the test before it was shown. */
    val pages: ChapterPagesView get() = assertNotNull(chapters.pages)

    /** The ids of the rows, in the order the sheet shows them. */
    val rowIds: List<String> get() = chapters.rows.map { it.chapterId }

    /** The chapter on screen. */
    val chapterId: String get() = state.chapter?.id.orEmpty()

    /** The dock's progress, as the comic flow writes it: the page of a paged comic, the share of a strip. */
    fun progressIs(progress: ReaderProgress) =
        onLane {
            host.update { it.copy(progress = progress) }
        }

    /** The pages of the comic on screen. */
    val pageCount: Int
        get() =
            (state.body as? ReaderBody.Comic)
                ?.book
                ?.chapters
                ?.firstOrNull()
                ?.pages
                ?.size ?: 0

    /** The reference of the series, for a test of another title's marks. */
    val series: SeriesRef get() = SERIES
}

/** A paged comic: the Jump To Page dialog belongs to it. */
internal val PAGED = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr))

/** A long strip: it has no page to jump to. */
internal val STRIP = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.LongStrip))

/** [runReaderTest] with a [SheetsRig]. The holder is built when the test calls [SheetsRig.start]. */
internal fun runSheetsTest(
    chapters: List<SourceChapter> = chaptersOf(5),
    settings: ReaderSettings = PAGED,
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    novel: Boolean = false,
    block: suspend SheetsRig.() -> Unit,
) {
    val box = SheetsHostBox()
    val script = PagesScript()
    if (novel) script.fallback = { ChapterContent(emptyList(), null, "First paragraph.\n\nSecond paragraph.") }
    runReaderTest(
        chapters = chapters,
        details = testManga(MANGA, medium = if (novel) SourceMedium.Novel else SourceMedium.Comics),
        settings = settings,
        opened = opened,
        configure = { pagesHandler = { _, chapterId, bypass -> script.serve(chapterId, bypass) } },
        controllers = { host ->
            box.host = host
            defaultControllers(host)
        },
    ) {
        SheetsRig(this, box, script).block()
    }
}
