package moe.boundless.feature.reader.comic.input

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost

/** A device a test describes: what the comic input asks of it and nothing else. */
internal class TestDevice(
    override val supportsEink: Boolean = false,
    override val rotationLockIgnored: Boolean = false,
    override val supportsVolumeKeys: Boolean = false,
    override val selectsWithPointer: Boolean = false,
) : ReaderDevice {
    override val tier: PerformanceTier = PerformanceTier.Standard
    override val isLargeWindow: Boolean = false
}

/** An Android phone with an e-ink panel and the volume keys. */
internal val AndroidEink = TestDevice(supportsEink = true, supportsVolumeKeys = true)

/** A Mac: a pointer selects, the Mac shortcuts exist, and an orientation lock means nothing. */
internal val MacDevice = TestDevice(rotationLockIgnored = true, selectsWithPointer = true)

/** A controller behind the comic input that records what reaches it. */
internal class Behind : ReaderController {
    val seen = mutableListOf<ReaderEvent>()

    override suspend fun handle(event: ReaderEvent): Boolean {
        seen += event
        return false
    }
}

internal class HostHolder {
    lateinit var host: ReaderHost
}

/** The reader over fakes with the host in hand, so a test reads and sets what the flow would. */
internal class InputRig(
    val fixture: ReaderFixture,
    private val holder: HostHolder,
) {
    val host: ReaderHost get() = holder.host
    val state: ReaderUiState get() = fixture.state

    /** The command waiting for the view, or null. */
    val command: ReaderCommand? get() = state.command?.command

    /** The chapter on screen. */
    val chapterId: String get() = state.chapter?.id.orEmpty()

    /** Builds the holder and runs what is due: the chapter is open and its body shown. */
    fun start() = fixture.settle()

    fun settle() = fixture.settle()

    suspend fun advance(millis: Long) = fixture.advance(millis)

    /** Sends [event] and lets the lane run what is due. */
    fun send(event: ReaderEvent) {
        fixture.send(event)
        fixture.settle()
    }

    fun tap(
        x: Double,
        y: Double,
        longTap: Boolean = false,
        secondary: Boolean = false,
        chapterId: String? = null,
        page: Int? = null,
    ) = send(ReaderEvent.Tap(x, y, longTap, chapterId, page, secondary))

    fun key(
        key: ReaderKey,
        shift: Boolean = false,
        command: Boolean = false,
    ) = send(ReaderEvent.Key(KeyPress(key, shift, command)))

    /** The view performed the command, so the slot is empty again. */
    fun acknowledge() {
        state.command?.let { send(ReaderEvent.CommandHandled(it.id)) }
    }

    /** A paged renderer reports that it is on [cell] of [cellCount]. */
    fun paged(
        cell: Int,
        cellCount: Int,
        chapterId: String = this.chapterId,
    ) = send(ReaderEvent.ComicViewport(chapterId, page = cell, cell = cell, cellCount = cellCount))

    /** A strip renderer reports its extent and offset. */
    fun strip(
        offset: Double,
        extent: Double,
        decoded: Boolean = true,
        chapterId: String = this.chapterId,
    ) = send(
        ReaderEvent.ComicViewport(
            chapterId,
            page = 0,
            cell = 0,
            cellCount = 0,
            extent = extent,
            offset = offset,
            lastPageDecoded = decoded,
        ),
    )

    /** What the flow would have written into the dock for a paged comic at [cell] of [cellCount]. */
    fun dock(
        cell: Int,
        cellCount: Int,
    ) {
        val fraction = PagedProgress.fractionOf(cell, cellCount)
        host.update { it.copy(progress = ReaderProgress(fraction = fraction, page = cell, pageCount = cellCount, cellCount = cellCount)) }
    }

    /** The number of pages of the comic on screen. */
    val pageCount: Int
        get() =
            (state.body as? ReaderBody.Comic)
                ?.book
                ?.chapters
                ?.firstOrNull()
                ?.pages
                ?.size ?: 0
}

/**
 * The comic input over the real holder and session, with the other controllers as the stubs they are, and [behind] after it.
 * Each chapter has [pages] pages unless [pageCounts] says otherwise.
 */
internal fun runInputTest(
    comic: ComicReaderSettings = ComicReaderSettings(),
    chapters: List<SourceChapter> = chaptersOf(5),
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    pages: Int = 5,
    pageCounts: Map<String, Int> = emptyMap(),
    device: ReaderDevice? = null,
    behind: List<ReaderController> = emptyList(),
    block: suspend InputRig.() -> Unit,
) {
    val holder = HostHolder()
    runReaderTest(
        chapters = chapters,
        opened = opened,
        settings = ReaderSettings(comics = comic),
        configure = {
            pagesHandler = { _, chapterId, _ ->
                val count = pageCounts[chapterId] ?: pages
                Outcome.Success(
                    ChapterContent(pages = List(count) { "https://cdn.example.com/$chapterId/p$it.jpg" }, headers = null, text = null),
                )
            }
        },
        controllers = { host ->
            holder.host = host
            defaultControllers(host) + behind
        },
    ) {
        if (device != null) this.device = device
        InputRig(this, holder).block()
    }
}
