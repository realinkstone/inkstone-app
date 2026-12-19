package moe.boundless.feature.reader.comic.flow

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import kotlin.math.max

/** A device of the tier a test asks for. */
internal class FlowDevice(
    override val tier: PerformanceTier = PerformanceTier.Standard,
) : ReaderDevice {
    override val isLargeWindow: Boolean = false
    override val supportsEink: Boolean = false
    override val rotationLockIgnored: Boolean = false
}

/**
 * A page warmer that records what it was asked for, in the order the gate started it. While [hold] is set every warm waits for it,
 * which shows how many run at once and what the gate keeps back.
 */
internal class RecordingWarmer : PageWarmer {
    val warmed = mutableListOf<String>()
    var hold: CompletableDeferred<Unit>? = null
    var running = 0
        private set
    var peak = 0
        private set

    override suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit> {
        warmed += ref.url
        running += 1
        peak = max(peak, running)
        try {
            hold?.await()
        } finally {
            running -= 1
        }
        return Outcome.Success(Unit)
    }
}

/** A connection a test changes. Like the real ones it emits when the class changes. */
internal class SwitchNetwork(
    override var current: NetworkClass = NetworkClass.Other,
) : NetworkClassSource {
    private val events = MutableSharedFlow<NetworkClass>(extraBufferCapacity = 8)
    override val changes: Flow<NetworkClass> = events

    override suspend fun refresh(): NetworkClass = current

    fun change(to: NetworkClass) {
        current = to
        events.tryEmit(to)
    }
}

/** A controller behind the flow that records what reaches it. */
internal class Behind : ReaderController {
    val seen = mutableListOf<ReaderEvent>()

    override suspend fun handle(event: ReaderEvent): Boolean {
        seen += event
        return false
    }
}

internal class FlowHolder {
    lateinit var host: ReaderHost
}

/** The settings of a chapter navigation mode, with the knobs the flow tests turn. */
internal fun navigation(
    mode: ChapterNavigationMode,
    sensitivity: PullSensitivity = PullSensitivity.Normal,
    preload: Boolean = true,
    skipRead: Boolean = false,
): ChapterNavigationSettings =
    ChapterNavigationSettings(
        mode = mode,
        pullSensitivity = sensitivity,
        preloadNextChapter = preload,
        skipReadChapters = skipRead,
    )

/** The reader over fakes with the host in hand: a test sends what a renderer sends and reads what the holder shows. */
internal class FlowRig(
    val fixture: ReaderFixture,
    private val holder: FlowHolder,
) {
    val host: ReaderHost get() = holder.host
    val state: ReaderUiState get() = fixture.state
    val client: FakeSourceClient get() = fixture.client

    /** The chapter the dock names. */
    val chapterId: String get() = state.chapter?.id.orEmpty()

    /** The ids of the chapters the renderer is given, in order. */
    val bookIds: List<String>
        get() =
            (state.body as? ReaderBody.Comic)
                ?.book
                ?.chapters
                ?.map { it.chapterId }
                .orEmpty()

    /** The chapter [id] of the book on screen. */
    fun chapter(id: String): ComicChapter? = (state.body as? ReaderBody.Comic)?.book?.chapters?.firstOrNull { it.chapterId == id }

    /** Builds the holder and runs what is due: the chapter is open and its body shown. */
    fun start() = fixture.settle()

    fun settle() = fixture.settle()

    suspend fun advance(millis: Long) = fixture.advance(millis)

    /** Sends [event] and lets the lane run what is due. */
    fun send(event: ReaderEvent) {
        fixture.send(event)
        fixture.settle()
    }

    /** A strip renderer reports its extent and offset. */
    fun strip(
        offset: Double,
        extent: Double,
        decoded: Boolean = true,
        chapterId: String = this.chapterId,
        page: Int = 0,
        chapterStart: Double = -1.0,
        chapterExtent: Double = -1.0,
    ) = send(
        ReaderEvent.ComicViewport(
            chapterId,
            page = page,
            cell = 0,
            cellCount = 0,
            extent = extent,
            offset = offset,
            lastPageDecoded = decoded,
            chapterStart = chapterStart,
            chapterExtent = chapterExtent,
        ),
    )

    /** A paged renderer reports that it is on [cell] of [cellCount]. */
    fun paged(
        cell: Int,
        cellCount: Int,
        chapterId: String = this.chapterId,
        decoded: Boolean = false,
    ) = send(ReaderEvent.ComicViewport(chapterId, page = cell, cell = cell, cellCount = cellCount, lastPageDecoded = decoded))

    /** A page of a chapter decoded. */
    fun decoded(
        page: Int,
        chapterId: String = this.chapterId,
        aspect: Double = 0.7,
    ) = send(ReaderEvent.PageDecoded(chapterId, page, aspect))

    /** The last page of the chapter on screen decoded. */
    fun lastDecoded(chapterId: String = this.chapterId) = decoded((chapter(chapterId)?.pages?.size ?: 1) - 1, chapterId)

    fun pull(
        direction: PullDirection,
        distance: Double,
    ) = send(ReaderEvent.PullReleased(direction, distance))

    fun overscroll(
        forward: Boolean,
        distance: Double,
    ) = send(ReaderEvent.PagedOverscroll(forward, distance))

    /** The history row of [chapterId], or null. */
    suspend fun row(chapterId: String): HistoryRecord? = fixture.history.recordsFor(SERIES).firstOrNull { it.chapterId == chapterId }
}

/**
 * The flow over the real holder and session, with the other controllers as the stubs they are and [behind] after it. Each chapter
 * has [pages] pages unless [pageCounts] says otherwise, and the chapters of [scrambled] are marked so.
 */
internal fun runFlowTest(
    comic: ComicReaderSettings = ComicReaderSettings(),
    settings: ReaderSettings = ReaderSettings(comics = comic),
    chapters: List<SourceChapter> = chaptersOf(5),
    details: SourceManga = testManga(MANGA),
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    pages: Int = 5,
    pageCounts: Map<String, Int> = emptyMap(),
    scrambled: Set<String> = emptySet(),
    device: ReaderDevice? = null,
    network: NetworkClassSource? = null,
    warmer: PageWarmer? = null,
    behind: List<ReaderController> = emptyList(),
    configure: FakeSourceClient.() -> Unit = {},
    block: suspend FlowRig.() -> Unit,
) {
    val holder = FlowHolder()
    runReaderTest(
        chapters = chapters,
        details = details,
        opened = opened,
        settings = settings,
        configure = {
            pagesHandler = { _, chapterId, _ ->
                val count = pageCounts[chapterId] ?: pages
                Outcome.Success(
                    ChapterContent(
                        pages = List(count) { "https://cdn.example.com/$chapterId/p$it.jpg" },
                        headers = null,
                        text = null,
                        scrambled = chapterId in scrambled,
                    ),
                )
            }
            configure()
        },
        controllers = { host ->
            holder.host = host
            defaultControllers(host) + behind
        },
    ) {
        if (device != null) this.device = device
        if (network != null) this.network = network
        if (warmer != null) this.warmer = warmer
        FlowRig(this, holder).block()
    }
}

/** A deferred a test completes to let a held source call answer. */
internal fun gate(): CompletableDeferred<Unit> = CompletableDeferred()
