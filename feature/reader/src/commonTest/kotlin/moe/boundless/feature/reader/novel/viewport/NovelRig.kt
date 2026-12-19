package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.ChromeControl
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost

/** A device a test describes: what the novel controller asks of it and nothing else. */
internal class NovelDevice(
    override val supportsEink: Boolean = false,
    override val rotationLockIgnored: Boolean = false,
    override val supportsVolumeKeys: Boolean = false,
    override val selectsWithPointer: Boolean = false,
) : ReaderDevice {
    override val tier: PerformanceTier = PerformanceTier.Standard
    override val isLargeWindow: Boolean = false
}

/** A Mac: a mouse selects text, the Mac shortcuts exist. */
internal val Mac = NovelDevice(rotationLockIgnored = true, selectsWithPointer = true)

/** An Android phone with an e-ink panel and the volume keys. */
internal val AndroidEink = NovelDevice(supportsEink = true, supportsVolumeKeys = true)

/** A controller behind the novel's that records what reaches it. */
internal class NovelBehind : ReaderController {
    val seen = mutableListOf<ReaderEvent>()

    override suspend fun handle(event: ReaderEvent): Boolean {
        seen += event
        return false
    }
}

internal class NovelHostHolder {
    lateinit var host: ReaderHost
}

internal fun chapterRef(id: String): ChapterRef = ChapterRef(SERIES, id)

/** [count] paragraphs the way the Flutter find tests build them: a number, then words. */
internal fun storyParagraphs(count: Int = 30): List<String> =
    List(count) { i -> "Story paragraph number $i. ${List(14) { w -> "word$w" }.joinToString(" ")}" }

/** The chapter text a source sends for [paragraphs]. */
internal fun storyText(paragraphs: List<String> = storyParagraphs()): ChapterContent =
    ChapterContent(emptyList(), null, paragraphs.joinToString("\n\n"))

/** The reader over fakes with the host in hand, so a test reads what the controller left and calls what the others call. */
internal class NovelRig(
    val fixture: ReaderFixture,
    private val holder: NovelHostHolder,
) {
    val host: ReaderHost get() = holder.host
    val state: ReaderUiState get() = fixture.state

    /** The command waiting for the view, or null. */
    val command: ReaderCommand? get() = state.command?.command

    /** The chapter on screen. */
    val chapterId: String get() = state.chapter?.id.orEmpty()

    /** The novel on screen. */
    val text: NovelText get() = (state.body as ReaderBody.Novel).text

    /** The paragraphs the renderer lays out. */
    val paragraphs: List<String> get() = text.paragraphs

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
    ) = send(ReaderEvent.Tap(x, y, longTap = longTap, secondary = secondary))

    fun key(
        key: ReaderKey,
        shift: Boolean = false,
        command: Boolean = false,
    ) = send(ReaderEvent.Key(KeyPress(key, shift, command)))

    /** The view performed the command, so the slot is empty again. */
    fun acknowledge() {
        state.command?.let { send(ReaderEvent.CommandHandled(it.id)) }
    }

    /** The view placed the landing, so the text has none waiting. */
    fun land() {
        text.landing?.let { send(ReaderEvent.LandingHandled(it.id)) }
    }

    /**
     * A scrolling renderer reports the place [fraction] of the characters stands for, [scrollOffset] into text that scrolls
     * [extent] points (0 when it fits).
     */
    fun scrolled(
        fraction: Double,
        extent: Double = 1000.0,
        scrollOffset: Double = fraction * extent,
    ) {
        val anchor = ProseDocument(paragraphs).anchorAt(fraction)
        send(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, fraction, -1, 0, extent, scrollOffset))
    }

    /** A scrolling renderer reports text that fits its viewport, at the top. */
    fun fits() = scrolled(fraction = 0.0, extent = 0.0, scrollOffset = 0.0)

    /** A paged renderer reports that it is on [page] of [pageCount], at the place [fraction] stands for. */
    fun paged(
        page: Int,
        pageCount: Int,
        fraction: Double = if (pageCount > 1) page.toDouble() / pageCount else 0.0,
    ) {
        val anchor = ProseDocument(paragraphs).anchorAt(fraction)
        send(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, fraction, page, pageCount))
    }

    /** The settings in force as the stored document holds them. */
    val stored: NovelReaderSettings get() = fixture.preferences.current.novels

    /** Changes the stored novel settings and lets the lane see it. */
    suspend fun changeNovels(change: (NovelReaderSettings) -> NovelReaderSettings) {
        fixture.preferences.update { it.copy(novels = change(it.novels)) }
        settle()
    }
}

/**
 * The novel reader over the real holder, session and controllers, with [between] right after the novel's and [behind] after all. Each chapter has the text of
 * [paragraphs] paragraphs, and `c2` of five chapters is open unless a test says otherwise.
 */
internal fun runNovelTest(
    novel: NovelReaderSettings = NovelReaderSettings(showActionsOnLongTap = false),
    navigation: ChapterNavigationSettings = ChapterNavigationSettings(),
    chapters: List<SourceChapter> = chaptersOf(5),
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    paragraphs: List<String> = storyParagraphs(),
    device: ReaderDevice? = null,
    behind: List<ReaderController> = emptyList(),
    between: List<ReaderController> = emptyList(),
    configure: ReaderFixture.() -> Unit = {},
    block: suspend NovelRig.() -> Unit,
) {
    val holder = NovelHostHolder()
    val comic = ComicReaderSettings(chapterNavigation = navigation)
    runReaderTest(
        chapters = chapters,
        opened = opened,
        details = testManga(MANGA, medium = SourceMedium.Novel),
        settings = ReaderSettings(comics = comic, novels = novel),
        configure = { pagesHandler = { _, _, _ -> Outcome.Success(storyText(paragraphs)) } },
        controllers = { host ->
            holder.host = host
            // The novel is the fifth part (Read Aloud comes first, so that it can take the auto scroll button), and [between] hears what it leaves, ahead of the marks and the sheets.
            defaultControllers(host).let { it.take(NOVEL_PLACE) + between + it.drop(NOVEL_PLACE) } + behind
        },
    ) {
        if (device != null) this.device = device
        configure()
        NovelRig(this, holder).block()
    }
}

private const val NOVEL_PLACE = 5

/** The settings of a paged novel turning left to right. */
internal val PagedNovel = NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr)

/** A chrome that counts what the controller asks of it and passes it on. */
internal class CountingChrome(
    private val inner: ChromeControl,
) : ChromeControl {
    var toggles = 0
    var activity = 0

    override fun toggle() {
        toggles += 1
        inner.toggle()
    }

    override fun activity() {
        activity += 1
        inner.activity()
    }
}
