package moe.boundless.feature.reader.novel.marks

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.chaptersOf
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import kotlin.test.assertTrue

/** The first words of a chapter's paragraphs, so a phrase can be picked out of one and out of nothing else. */
internal fun storyParagraphs(
    chapterId: String,
    count: Int = 12,
): List<String> = List(count) { i -> "Tale of $chapterId, paragraph number $i. ${List(14) { w -> "word$w" }.joinToString(" ")}" }

/** The text a source sends for [paragraphs]. */
internal fun storyText(paragraphs: List<String>): ChapterContent = ChapterContent(emptyList(), null, paragraphs.joinToString("\n\n"))

internal class MarksHostHolder {
    lateinit var host: ReaderHost
}

/**
 * What the sheets controller does with `CloseSheet`, which its task fills in: the sheet goes. It stands behind the marks controller,
 * as the real one does, and answers nothing.
 */
internal class ClosesSheets(
    private val host: ReaderHost,
) : ReaderController {
    override suspend fun handle(event: ReaderEvent): Boolean {
        if (event == ReaderEvent.CloseSheet) host.update { it.copy(sheet = null) }
        return false
    }
}

/** A controller behind all of the real ones that records what reaches it. */
internal class MarksBehind : ReaderController {
    val seen = mutableListOf<ReaderEvent>()

    override suspend fun handle(event: ReaderEvent): Boolean {
        seen += event
        return false
    }
}

/**
 * The novel reader over the real holder, session and controllers, over fakes, with the host in hand. [texts] is what the source
 * answers for each chapter and a test may edit it before a reload; a chapter it holds nothing for answers [storyParagraphs].
 */
internal class MarksRig(
    val fixture: ReaderFixture,
    private val holder: MarksHostHolder,
    val texts: MutableMap<String, List<String>>,
    /** The chapters whose pages the source fails to give. */
    val failing: MutableSet<String>,
    /** A chapter's pages are not given until its gate is opened, so a test can hold the text back while the marks arrive. */
    val gates: MutableMap<String, CompletableDeferred<Unit>>,
) {
    val host: ReaderHost get() = holder.host
    val state: ReaderUiState get() = fixture.state

    /** The novel on screen. */
    val text: NovelText get() = (state.body as ReaderBody.Novel).text

    val paragraphs: List<String> get() = text.paragraphs

    /** The store the reader writes to. */
    val store get() = fixture.marks

    /** The marks of the title now, oldest first. */
    val saved: List<NovelMark> get() = store.marksOf(SERIES)

    /** The chapter on screen. */
    val chapterId: String get() = state.chapter?.id.orEmpty()

    /** The settings document as stored. */
    val stored: NovelReaderSettings get() = fixture.preferences.current.novels

    fun start() = fixture.settle()

    fun settle() = fixture.settle()

    /** Sends [event] and lets the lane run what is due. */
    fun send(event: ReaderEvent) {
        fixture.send(event)
        fixture.settle()
    }

    /**
     * A scrolling renderer reports the first visible place at about [fraction] of the characters. As a real renderer does, it
     * reports the share of that place itself, so the place and the share agree to the character.
     */
    fun scrolled(
        fraction: Double,
        extent: Double = 1000.0,
    ) {
        val document = ProseDocument(paragraphs)
        val anchor = document.anchorAt(fraction)
        val share = document.fractionOf(anchor)
        send(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, share, -1, 0, extent, share * extent))
    }

    /** The place [fraction] of the characters stands for in the text on screen. */
    fun placeAt(fraction: Double) = ProseDocument(paragraphs).anchorAt(fraction)

    /** A paged renderer reports that it is on [page] of [pageCount], its first character at about [fraction] of the characters. */
    fun paged(
        page: Int,
        pageCount: Int,
        fraction: Double,
    ) {
        val document = ProseDocument(paragraphs)
        val anchor = document.anchorAt(fraction)
        send(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, document.fractionOf(anchor), page, pageCount))
    }

    /** A scrolling renderer reports text that fits its viewport. */
    fun fits() = scrolled(fraction = 0.0, extent = 0.0)

    /** The first layout of the text on screen has been reported, which is when the marks are put into it. */
    fun laidOut() = scrolled(0.0)

    /** The paragraph index and the range of the [occurrence]th [phrase] in the text on screen. */
    fun find(
        phrase: String,
        occurrence: Int = 0,
        inParagraph: Int? = null,
    ): Triple<Int, Int, Int> {
        var left = occurrence
        for ((index, paragraph) in paragraphs.withIndex()) {
            if (inParagraph != null && index != inParagraph) continue
            var at = paragraph.indexOf(phrase)
            while (at >= 0) {
                if (left == 0) return Triple(index, at, at + phrase.length)
                left--
                at = paragraph.indexOf(phrase, at + 1)
            }
        }
        error("'$phrase' is not in the text on screen")
    }

    /** The platform reports [phrase] selected. */
    fun select(
        phrase: String,
        occurrence: Int = 0,
        inParagraph: Int? = null,
    ) {
        val (paragraph, start, end) = find(phrase, occurrence, inParagraph)
        send(ReaderEvent.Selection(paragraph, start, end))
    }

    /** A mark the reader did not make, as another device or an earlier session left it. */
    suspend fun seed(
        quote: String,
        chapter: String = "c2",
        kind: MarkKind = MarkKind.Highlight,
        paragraph: Int = 0,
        prefix: String = "",
        occurrence: Int = 0,
        note: String = "",
        color: MarkColor = MarkColor.Yellow,
        style: MarkStyle = MarkStyle.Highlighter,
        progress: Double = 0.0,
        series: SeriesRef = SERIES,
    ): NovelMark {
        val draft =
            NovelMarkDraft(
                chapter,
                quote,
                prefix,
                occurrence,
                paragraph,
                note = note,
                color = color,
                style = style,
                progress = progress,
                kind = kind,
            )
        val outcome = store.add(series, draft)
        assertTrue(outcome is Outcome.Success, "the seed was written")
        return outcome.value
    }

    /** The marks sheet in front, or null. */
    val marksSheet: ReaderSheet.Marks? get() = state.sheet as? ReaderSheet.Marks

    /** The view handed the message back. */
    fun acknowledgeMessage() {
        state.message?.let { send(ReaderEvent.MessageShown(it.id)) }
    }
}

/** The texts of [chapters], c1 to c5 by default. */
private fun defaultTexts(chapters: List<SourceChapter>): MutableMap<String, List<String>> =
    chapters
        .associate {
            it.id to
                storyParagraphs(it.id)
        }.toMutableMap()

/** The novel reader over the real holder with `c2` of five chapters open unless a test says otherwise. */
internal fun runMarksTest(
    novel: NovelReaderSettings = NovelReaderSettings(showActionsOnLongTap = false),
    navigation: ChapterNavigationSettings = ChapterNavigationSettings(),
    chapters: List<SourceChapter> = chaptersOf(5),
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    texts: MutableMap<String, List<String>> = defaultTexts(chapters),
    behind: List<ReaderController> = emptyList(),
    block: suspend MarksRig.() -> Unit,
) {
    val holder = MarksHostHolder()
    val failing = mutableSetOf<String>()
    val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
    runReaderTest(
        chapters = chapters,
        opened = opened,
        details = testManga(MANGA, medium = SourceMedium.Novel),
        settings = ReaderSettings(comics = ComicReaderSettings(chapterNavigation = navigation), novels = novel),
        configure = {
            pagesHandler = { _, chapterId, _ ->
                gates[chapterId]?.await()
                if (chapterId in failing) {
                    Outcome.Failure(FAILURE)
                } else {
                    Outcome.Success(storyText(texts[chapterId] ?: storyParagraphs(chapterId)))
                }
            }
        },
        controllers = { host ->
            holder.host = host
            defaultControllers(host) + ClosesSheets(host) + behind
        },
    ) {
        MarksRig(this, holder, texts, failing, gates).block()
    }
}
