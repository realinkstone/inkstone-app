package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CardMenuRulesTest {
    private val labels =
        CardMenuLabels(
            open = "Open",
            resume = "Resume",
            editDetails = "Edit",
            select = "Select",
            deselect = "Deselect",
            selectAll = "All",
            cancelSelection = "Cancel",
        )
    private val sent = mutableListOf<LibraryEvent>()

    private fun card(blurred: Boolean = false): LibraryCard = libraryCard(key = "src:1", blurred = blurred)

    private fun entries(
        card: LibraryCard = card(),
        selecting: Boolean = false,
        selected: Boolean = false,
        picked: Int = 0,
    ) = CardMenuRules.entries(card, selecting, selected, picked, labels) { sent += it }

    @Test
    fun `outside a selection the menu opens resumes edits selects and selects all`() {
        assertEquals(listOf("Open", "Resume", "Edit", "Select", "All"), entries().map { it.label })
    }

    @Test
    fun `open opens the title and a hidden one is revealed first`() {
        entries()[0].onClick()
        entries(card(blurred = true))[0].onClick()
        assertEquals(listOf(LibraryEvent.OpenTitle("src:1"), LibraryEvent.RevealCover("src:1")), sent)
    }

    @Test
    fun `resume is off for a hidden title`() {
        assertTrue(entries()[1].enabled)
        assertFalse(entries(card(blurred = true))[1].enabled)
    }

    @Test
    fun `edit details picks the title first because the holder edits the one picked`() {
        entries()[2].onClick()
        assertEquals(listOf(LibraryEvent.StartSelection("src:1"), LibraryEvent.EditDetails), sent)
    }

    @Test
    fun `in a selection a picked title offers deselect and a loose one select`() {
        assertEquals("Deselect", entries(selecting = true, selected = true, picked = 2)[0].label)
        assertEquals("Select", entries(selecting = true, selected = false, picked = 2)[0].label)
    }

    @Test
    fun `edit details is offered for the one title picked and for no other case`() {
        assertEquals(listOf("Deselect", "Edit", "All", "Cancel"), entries(selecting = true, selected = true, picked = 1).map { it.label })
        assertEquals(listOf("Deselect", "All", "Cancel"), entries(selecting = true, selected = true, picked = 2).map { it.label })
        assertEquals(listOf("Select", "All", "Cancel"), entries(selecting = true, selected = false, picked = 1).map { it.label })
    }

    @Test
    fun `select all and cancel send their events`() {
        val menu = entries(selecting = true, selected = true, picked = 2)
        menu[1].onClick()
        menu[2].onClick()
        assertEquals(listOf(LibraryEvent.SelectAll, LibraryEvent.ClearSelection), sent)
    }

    @Test
    fun `toggle sends the key`() {
        entries(selecting = true, selected = true, picked = 2)[0].onClick()
        assertEquals(listOf<LibraryEvent>(LibraryEvent.ToggleSelected("src:1")), sent)
    }
}
