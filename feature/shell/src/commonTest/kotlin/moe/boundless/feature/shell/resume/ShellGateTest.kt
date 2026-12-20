package moe.boundless.feature.shell.resume

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.forLibrary
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testLibraryRow
import moe.boundless.feature.shell.SRC
import moe.boundless.feature.shell.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The content rules of the Library surface, as the shell applies them to a record and to a row. */
class ShellGateTest {
    private fun gate(
        rules: ContentRules = ContentRules(),
        actions: LibraryContentSettings = LibraryContentSettings(),
        sources: List<InstalledSource> = emptyList(),
    ): ShellGate = ShellGate.of(rules.forLibrary(actions), sources)

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = LibraryContentSettings(matureAction = ContentAction.Hide)

    @Test
    fun `a signed out reader has restricted titles hidden mature ones blurred and the rest shown`() {
        val gate = gate()

        assertFalse(gate.hides(record("a", at = 1, rating = ContentRating.Mature)))
        assertEquals(ContentAction.Blur, gate.actionOf(SRC, ContentRating.Mature))
        assertTrue(gate.hides(record("a", at = 1, rating = ContentRating.Restricted)))
        assertFalse(gate.hides(record("a", at = 1, rating = ContentRating.Unknown)))
        assertFalse(gate.hides(record("a", at = 1, rating = null)))
    }

    @Test
    fun `a signed in reader has mature titles blurred and not hidden`() {
        val gate = gate(ContentRules(signedIn = true))

        assertFalse(gate.hides(record("a", at = 1, rating = ContentRating.Mature)))
        assertEquals(ContentAction.Blur, gate.actionOf(SRC, ContentRating.Mature))
    }

    @Test
    fun `the Library actions replace the browse ones`() {
        val gate = gate(actions = LibraryContentSettings(unknownAction = ContentAction.Hide))

        assertTrue(gate.hides(record("a", at = 1, rating = ContentRating.Unknown)))
    }

    @Test
    fun `the floor of an installed source raises the rating of its titles`() {
        val raised = testInstalled(SRC, rating = SourceContentRating.Safe, ratingOverride = SourceContentRating.Mature)
        val gate = gate(actions = hideMature, sources = listOf(raised))

        assertTrue(gate.hides(record("a", at = 1, rating = null)))
        assertFalse(gate.hides(record("a", at = 1, rating = null, source = "other")))
    }

    @Test
    fun `a lower override lifts no gate`() {
        val lowered = testInstalled(SRC, rating = SourceContentRating.Restricted, ratingOverride = SourceContentRating.Safe)
        val gate = gate(sources = listOf(lowered))

        assertTrue(gate.hides(record("a", at = 1, rating = ContentRating.Restricted)))
    }

    @Test
    fun `the page rule is the shared all visible rule when nothing can be hidden`() {
        val open = ContentRules(settings = ContentRules().settings.copy(unrestrictedUnlocked = true), signedIn = true)

        assertSame(LibraryVisibility.All, gate(open, LibraryContentSettings(restrictedAction = ContentAction.Show)).visibility)
    }

    @Test
    fun `the page rule drops the rows the rules hide`() {
        val visibility = gate(actions = hideMature).visibility

        assertFalse(visibility.isVisible(testLibraryRow("a", rating = ContentRating.Restricted)))
        assertFalse(visibility.isVisible(testLibraryRow("a", rating = ContentRating.Mature)))
        assertTrue(visibility.isVisible(testLibraryRow("a", rating = null)))
    }

    @Test
    fun `a floor makes the page rule hide titles with no rating`() {
        val raised = testInstalled(SRC, rating = SourceContentRating.Safe, ratingOverride = SourceContentRating.Mature)
        val visibility = gate(actions = hideMature, sources = listOf(raised)).visibility

        assertFalse(visibility.isVisible(testLibraryRow("a", sourceId = SRC, rating = null)))
        assertTrue(visibility.isVisible(testLibraryRow("a", sourceId = "other", rating = null)))
    }

    @Test
    fun `gates that decide alike are equal and gates that differ are not`() {
        val a = gate()
        val sameDecisions = gate(sources = listOf(testInstalled(SRC), testInstalled("other")))
        val different = gate(actions = hideMature)

        assertEquals(a, sameDecisions)
        assertNotEquals(a, different)
    }

    @Test
    fun `the stock gate is a fresh install`() {
        assertEquals(gate(), ShellGate.Stock)
    }
}
