package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class TapRulesTest {
    @Test
    fun `a tap on a shown cover opens the title`() {
        assertEquals(LibraryEvent.OpenTitle("a:1"), TapRules.tap(libraryCard("a:1"), selecting = false))
    }

    @Test
    fun `a tap on a hidden cover shows it first`() {
        assertEquals(LibraryEvent.RevealCover("a:1"), TapRules.tap(libraryCard("a:1", blurred = true), selecting = false))
    }

    @Test
    fun `a tap while selecting picks or unpicks the title`() {
        assertEquals(LibraryEvent.ToggleSelected("a:1"), TapRules.tap(libraryCard("a:1"), selecting = true))
    }

    @Test
    fun `a tap on a hidden cover while selecting still picks it`() {
        assertEquals(LibraryEvent.ToggleSelected("a:1"), TapRules.tap(libraryCard("a:1", blurred = true), selecting = true))
    }

    @Test
    fun `a long press starts selection with that title`() {
        assertEquals(LibraryEvent.StartSelection("a:2"), TapRules.longPress(libraryCard("a:2")))
    }

    @Test
    fun `a tap on the Continue rail resumes the title`() {
        assertEquals(LibraryEvent.Resume("a:1"), TapRules.tapContinue(continueCard("a:1")))
    }

    @Test
    fun `a tap on a hidden Continue cover shows it first`() {
        assertEquals(LibraryEvent.RevealCover("a:1"), TapRules.tapContinue(continueCard("a:1", blurred = true)))
    }
}
