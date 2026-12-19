package moe.boundless.feature.reader.activity

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.tts.ListenStatus
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderTitle
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.listen.ListenUi
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingCardsTest {
    private val cover = ImageRef("https://example.test/cover.jpg")
    private val title =
        ReaderTitle(
            series = SeriesRef("source", "manga"),
            title = "Solo Leveling",
            sourceName = "Source",
            cover = cover,
            coverBlurred = false,
            incognito = false,
        )
    private val chapter =
        ReaderChapter(
            id = "c12",
            label = "Chapter 12",
            number = 12.0,
            position = 11,
            count = 120,
            hasPrevious = true,
            hasNext = true,
            nextLabel = null,
            previousLabel = null,
        )
    private val reading =
        ReaderUiState(
            phase = ReaderPhase.Ready,
            kind = ReaderKind.Comic,
            title = title,
            chapter = chapter,
            progress = ReaderProgress(fraction = 0.25, page = 7, pageCount = 32),
        )

    @Test
    fun `an open chapter names the series the chapter and the page`() {
        val card = ReadingCards.of(reading, ReadingCardPrivacy.Open)!!

        assertEquals("Solo Leveling", card.title)
        assertEquals("Chapter 12", card.chapter)
        assertEquals(8, card.page)
        assertEquals(32, card.pageCount)
        assertEquals(12, card.chapterNumber)
        assertEquals(120, card.chapterCount)
        assertEquals(25, card.percent)
        assertEquals(cover, card.cover)
        assertFalse(card.generic)
    }

    @Test
    fun `a reader still opening has no card`() {
        assertNull(ReadingCards.of(reading.copy(phase = ReaderPhase.Opening), ReadingCardPrivacy.Open))
        assertNull(ReadingCards.of(reading.copy(phase = ReaderPhase.Blocked), ReadingCardPrivacy.Open))
        assertNull(ReadingCards.of(reading.copy(chapter = null), ReadingCardPrivacy.Open))
    }

    @Test
    fun `an incognito reading has no card`() {
        assertNull(ReadingCards.of(reading.copy(title = title.copy(incognito = true)), ReadingCardPrivacy.Open))
    }

    @Test
    fun `with App Lock on the card names nothing and shows no cover`() {
        val card = ReadingCards.of(reading, ReadingCardPrivacy(locked = true))!!

        assertEquals(ReadingCards.GENERIC_TITLE, card.title)
        assertEquals("", card.chapter)
        assertNull(card.cover)
        assertTrue(card.generic)
    }

    @Test
    fun `a blurred cover is not shown`() {
        assertNull(ReadingCards.of(reading.copy(title = title.copy(coverBlurred = true)), ReadingCardPrivacy.Open)!!.cover)
    }

    @Test
    fun `a long strip has no page number`() {
        val card = ReadingCards.of(reading.copy(progress = ReaderProgress(fraction = 0.5)), ReadingCardPrivacy.Open)!!

        assertEquals(0, card.page)
        assertEquals(0, card.pageCount)
        assertEquals(50, card.percent)
    }

    @Test
    fun `a fraction out of range or not a number is held to the chapter`() {
        assertEquals(100, ReadingCards.of(reading.copy(progress = ReaderProgress(fraction = 1.4)), ReadingCardPrivacy.Open)!!.percent)
        assertEquals(0, ReadingCards.of(reading.copy(progress = ReaderProgress(fraction = Double.NaN)), ReadingCardPrivacy.Open)!!.percent)
    }

    @Test
    fun `the series bar counts the chapters before and the share of this one`() {
        val card = ReadingCards.of(reading, ReadingCardPrivacy.Open)!!

        assertEquals((11 + 0.25) / 120, card.seriesFraction, 1e-9)
    }

    @Test
    fun `a novel read aloud says it is listening`() {
        val state = reading.copy(kind = ReaderKind.Novel, listen = ListenUi(available = true, status = ListenStatus.Playing))
        val card = ReadingCards.of(state, ReadingCardPrivacy.Open)!!

        assertTrue(card.listening)
        assertTrue(card.novel)
    }
}
