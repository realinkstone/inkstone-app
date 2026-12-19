package moe.boundless.ui.app.reader

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate
import moe.boundless.feature.reader.ShareCardRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelEditorRulesTest {
    private val request = ShareCardRequest("A short quote.", "The Novel", "Chapter 3", MarkColor.Green)

    @Test
    fun `the note limit is the store limit`() = assertEquals(5000, NoteText.LIMIT)

    @Test
    fun `a typed note is cut to the limit`() {
        assertEquals(NoteText.LIMIT, NoteText.limit("a".repeat(NoteText.LIMIT + 40)).length)
        assertEquals("short", NoteText.limit("short"))
    }

    @Test
    fun `a note is saved trimmed and a blank one clears it`() {
        assertEquals("kept", NoteText.toSave("  kept \n"))
        assertEquals("", NoteText.toSave("   "))
        assertEquals(NoteText.LIMIT, NoteText.toSave("c".repeat(NoteText.LIMIT + 10)).length)
    }

    @Test
    fun `the counter warns within a tenth of the limit`() {
        assertFalse(NoteText.nearLimit("x".repeat(100)))
        assertFalse(NoteText.nearLimit("x".repeat(NoteText.LIMIT - NoteText.LIMIT / 10 - 1)))
        assertTrue(NoteText.nearLimit("x".repeat(NoteText.LIMIT - NoteText.LIMIT / 10)))
    }

    @Test
    fun `the card editor starts from the reader's own font and page with the plain template and no name`() {
        val choice =
            ShareCardChoice.initial(NovelReaderSettings(font = NovelFont.Kalam, textBackground = TextBackground.Sepia), appIsDark = false)

        assertEquals(ExcerptTemplate.Plain, choice.template)
        assertEquals(NovelFont.Kalam, choice.font)
        assertEquals(TextBackground.Sepia, choice.page)
        assertEquals("", choice.name)
    }

    @Test
    fun `the card page follows the dark choice while auto dark page is on and the app is dark`() {
        val settings = NovelReaderSettings(textBackground = TextBackground.Paper, autoDarkPage = true, darkPage = TextBackground.Dusk)

        assertEquals(TextBackground.Dusk, ShareCardChoice.initial(settings, appIsDark = true).page)
        assertEquals(TextBackground.Paper, ShareCardChoice.initial(settings, appIsDark = false).page)
    }

    @Test
    fun `the card name keeps to the limit`() {
        val choice = ShareCardChoice.initial(NovelReaderSettings(), false).withName("x".repeat(100))

        assertEquals(ExcerptCard.NAME_MAX, choice.name.length)
    }

    @Test
    fun `a card can be shared only when there is a quote to print`() {
        assertTrue(ShareCardChoice.canShare(request))
        assertFalse(ShareCardChoice.canShare(request.copy(quote = "  ")))
    }
}
