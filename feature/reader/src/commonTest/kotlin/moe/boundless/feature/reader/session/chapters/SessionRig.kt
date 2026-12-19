package moe.boundless.feature.reader.session.chapters

import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.ChapterSteps
import moe.boundless.feature.reader.session.ProgressSink
import moe.boundless.feature.reader.session.ReaderHost

/** Holds the host the fixture builds, which the controllers' own factory hands over. */
internal class HostBox {
    lateinit var host: ReaderHost
}

/**
 * The reader over fakes, with the host in hand: a test calls what the other controllers call (`host.steps`, `host.progress`) on
 * the lane, then lets the lane run, so the order of controllers and the lane stay part of what is tested.
 */
internal class SessionRig(
    val fixture: ReaderFixture,
    private val box: HostBox,
) {
    val host: ReaderHost get() = box.host
    val state: ReaderUiState get() = fixture.state
    val steps: ChapterSteps get() = host.steps
    val progress: ProgressSink get() = host.progress

    /** Builds the holder and runs what is due now: the chapter is open, its body shown. */
    fun start() = fixture.settle()

    fun settle() = fixture.settle()

    suspend fun advance(millis: Long) = fixture.advance(millis)

    fun send(event: ReaderEvent) = fixture.send(event)

    /** Runs [block] on the lane as another controller would, then lets the lane run what is due. */
    fun onLane(block: suspend () -> Unit) {
        host.scope.launch(host.lane) { block() }
        fixture.settle()
    }

    /** The viewport reports [fraction] of the chapter on screen (or of [chapterId]). */
    fun moveTo(
        fraction: Double,
        chapterId: String = state.chapter?.id.orEmpty(),
        page: Int? = null,
    ) = onLane { progress.moved(chapterId, fraction, page) }

    val client: FakeSourceClient get() = fixture.client

    /** The history row of [chapterId] of the title, or null. */
    suspend fun row(chapterId: String): HistoryRecord? = fixture.history.recordsFor(SERIES).firstOrNull { it.chapterId == chapterId }

    /** The id of the chapter on screen, as the dock names it. */
    val chapterId: String get() = state.chapter?.id.orEmpty()

    /** The pages of the comic on screen, or empty. */
    val pageCount: Int
        get() =
            (state.body as? ReaderBody.Comic)
                ?.book
                ?.chapters
                ?.firstOrNull()
                ?.pages
                ?.size ?: 0
}

/** [runReaderTest] with a [SessionRig] in place of the bare fixture. The holder is built when the test calls [SessionRig.start]. */
internal fun runSessionTest(
    chapters: List<SourceChapter> = chaptersOf(5),
    details: SourceManga = testManga(MANGA),
    source: InstalledSource = testInstalled(SRC),
    rules: ContentRules = ContentRules(),
    settings: ReaderSettings = ReaderSettings(),
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    configure: FakeSourceClient.() -> Unit = {
        pagesHandler = { _, _, _ -> Outcome.Success(comicPages()) }
    },
    block: suspend SessionRig.() -> Unit,
) {
    val box = HostBox()
    runReaderTest(
        chapters = chapters,
        details = details,
        source = source,
        rules = rules,
        settings = settings,
        opened = opened,
        configure = configure,
        controllers = { host ->
            box.host = host
            defaultControllers(host)
        },
    ) {
        SessionRig(this, box).block()
    }
}

/** Pages for a chapter whose text a novel shows. */
internal fun novelText(text: String = "He walked home.\n\nShe waited."): ChapterContent = ChapterContent(emptyList(), null, text)

/** The share of a row a test writes straight to the history, to show later that nothing wrote over it. */
internal const val SENTINEL_FRACTION: Double = 0.123

/** A history row for chapter `c2` at [SENTINEL_FRACTION]. */
internal fun sentinelSession(): ReadingSession =
    ReadingSession(
        series = SERIES,
        chapterId = "c2",
        sourceLabel = SRC,
        title = "Title m1",
        chapterLabel = "Chapter 2",
        chapterIndex = 1,
        chapterNumber = 2.0,
        progressFraction = SENTINEL_FRACTION,
        isNovel = false,
        coverUrl = null,
        sourceAlwaysIncognito = false,
    )
