package moe.boundless.core.model.library

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.security.SourceSafetySettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverMarksTest {
    private val saved = setOf(libraryKey(SeriesRef("a", "1")), libraryKey(SeriesRef("a", "2")))
    private val marks = CoverMarks(saved = saved)

    @Test
    fun `a saved title is marked and an unsaved one is not`() {
        assertTrue(marks.isInLibrary("a", "1", null))
        assertFalse(marks.isInLibrary("a", "9", null))
        assertFalse(marks.isInLibrary("b", "1", null))
    }

    @Test
    fun `the mark is off when the switch is off`() {
        assertFalse(marks.copy(badges = LibraryBadges(inLibrary = false)).isInLibrary("a", "1", null))
    }

    @Test
    fun `a source the reader hid from the Library gives nothing away`() {
        val hidden = marks.copy(libraryRules = ContentRules(safety = SourceSafetySettings(hiddenSourceIds = setOf("a"))))

        assertFalse(hidden.isInLibrary("a", "1", null))
    }

    @Test
    fun `a rating the Library content settings hide gives nothing away`() {
        val rules = ContentRules(signedIn = true).forLibrary(LibraryContentSettings(matureAction = ContentAction.Hide))
        val hides = marks.copy(libraryRules = rules)

        assertFalse(hides.isInLibrary("a", "1", ContentRating.Mature))
        assertTrue(hides.isInLibrary("a", "1", null))
        assertTrue(hides.isInLibrary("a", "1", ContentRating.Unknown))
    }

    @Test
    fun `the optional Library hide of Source Safety removes mature titles from the mark`() {
        val rules = ContentRules(signedIn = true, safety = SourceSafetySettings(hideMatureFromLibrary = true))
        val hides = marks.copy(libraryRules = rules)

        assertFalse(hides.isInLibrary("a", "1", ContentRating.Mature))
        assertTrue(hides.isInLibrary("a", "1", ContentRating.Unknown))
    }

    @Test
    fun `a source floor raises a rating before the rules judge it`() {
        val rules = ContentRules(signedIn = true).forLibrary(LibraryContentSettings(matureAction = ContentAction.Hide))
        val floored = marks.copy(libraryRules = rules, floors = mapOf("a" to ContentRating.Mature))

        assertFalse(floored.isInLibrary("a", "1", null))
    }

    @Test
    fun `a rating the reader raised one title to hides only that title`() {
        val rules =
            ContentRules(signedIn = true, titleRatings = mapOf("a:1" to ContentRating.Mature))
                .forLibrary(LibraryContentSettings(matureAction = ContentAction.Hide))
        val raised = marks.copy(libraryRules = rules)

        assertFalse(raised.isInLibrary("a", "1", null))
        assertTrue(raised.isInLibrary("a", "2", null))
    }

    @Test
    fun `the marks come from the Library settings and the titles saved`() {
        val settings =
            LibrarySettings(
                browseGridScale = 1.2f,
                badges = LibraryBadges(inLibrary = false).withCorner(PosterBadgeKind.InLibrary, PosterBadgeCorner.TopLeft),
            )

        val from = CoverMarks.of(settings, saved)

        assertEquals(1.2f, from.gridScale)
        assertFalse(from.showInLibrary)
        assertEquals(PosterBadgeCorner.TopLeft, from.cornerOf(PosterBadgeKind.InLibrary))
        assertEquals(saved, from.saved)
    }
}
