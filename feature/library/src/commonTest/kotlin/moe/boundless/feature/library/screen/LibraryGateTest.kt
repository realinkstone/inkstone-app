package moe.boundless.feature.library.screen

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.forLibrary
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testLibraryRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LibraryGateTest {
    private val signedIn = ContentRules(ContentSettings(), signedIn = true)

    private fun gate(
        rules: ContentRules = signedIn,
        actions: LibraryContentSettings = LibraryContentSettings(),
        sources: List<InstalledSource> = emptyList(),
    ): LibraryGate = LibraryGate.of(rules.forLibrary(actions), sources)

    @Test
    fun `the gate decides a row by its rating and the floor of its installed source`() {
        val gate = gate(sources = listOf(testInstalled("raised", ratingOverride = SourceContentRating.Mature)))

        assertEquals(ContentAction.Show, gate.actionOf(testLibraryRow(sourceId = "plain")))
        assertEquals(ContentAction.Blur, gate.actionOf(testLibraryRow(sourceId = "plain", rating = ContentRating.Mature)))
        assertEquals(ContentAction.Hide, gate.actionOf(testLibraryRow(sourceId = "plain", rating = ContentRating.Restricted)))
        assertEquals(ContentAction.Blur, gate.actionOf(testLibraryRow(sourceId = "raised")))
        assertEquals(ContentAction.Blur, gate.actionOf(testLibraryRow(sourceId = "raised", rating = ContentRating.Unknown)))
        assertEquals(ContentAction.Show, gate.actionOf(testLibraryRow(sourceId = "not installed")))
    }

    @Test
    fun `a source floor below what the source declared lifts nothing`() {
        val gate =
            gate(sources = listOf(testInstalled("lowered", rating = SourceContentRating.Mature, ratingOverride = SourceContentRating.Safe)))

        assertEquals(ContentAction.Show, gate.actionOf(testLibraryRow(sourceId = "lowered")))
    }

    @Test
    fun `the gate is the all visible rule only when nothing can be hidden`() {
        val hiding = gate(rules = ContentRules(), actions = LibraryContentSettings(matureAction = ContentAction.Hide))
        assertTrue(hiding.hidesAnything)
        assertFalse(hiding.visibility === LibraryVisibility.All)
        assertFalse(hiding.visibility.isVisible(testLibraryRow(rating = ContentRating.Mature)))
        assertTrue(hiding.visibility.isVisible(testLibraryRow()))

        val open =
            gate(
                rules = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true),
                actions = LibraryContentSettings(ContentAction.Show, ContentAction.Show, ContentAction.Show),
            )
        assertFalse(open.hidesAnything)
        assertSame(LibraryVisibility.All, open.visibility)
    }

    @Test
    fun `two gates that decide alike are equal and a different decision is not`() {
        val a = gate(sources = listOf(testInstalled("one"), testInstalled("two", version = "9")))
        val b = gate(sources = listOf(testInstalled("one")))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())

        assertNotEquals(a, gate(sources = listOf(testInstalled("one", ratingOverride = SourceContentRating.Mature))))
        assertNotEquals(a, gate(actions = LibraryContentSettings(matureAction = ContentAction.Hide)))
        // Signing out decides nothing differently in Inkstone, the restricted lock still does.
        assertEquals(a, gate(rules = ContentRules()))
        val showRestricted = LibraryContentSettings(restrictedAction = ContentAction.Show)
        val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false), signedIn = true)
        assertNotEquals(gate(actions = showRestricted), gate(rules = locked, actions = showRestricted))
    }
}
