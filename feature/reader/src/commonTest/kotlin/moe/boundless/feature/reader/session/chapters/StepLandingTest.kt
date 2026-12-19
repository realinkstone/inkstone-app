package moe.boundless.feature.reader.session.chapters

import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.feature.reader.rules.LandingPlace
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.StepCause
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where a chapter loaded by a step, a jump or a reload is put on screen. */
class StepLandingTest {
    private fun position(fraction: Double) = ReadingPosition(fraction, timeReadMs = 0L)

    @Test
    fun `a saved position is the landing and the seed that is held until the view lands`() {
        val resolved = StepLandings.resolve(StepLanding.Saved, position(0.4), markedRead = false)

        assertEquals(0.4, resolved.fraction)
        assertEquals(0.4, resolved.seed)
        assertNull(resolved.page)
    }

    @Test
    fun `a chapter never opened or read to its end starts at the top and holds nothing`() {
        val never = StepLandings.resolve(StepLanding.Saved, null, markedRead = false)
        val finished = StepLandings.resolve(StepLanding.Saved, position(0.99), markedRead = false)

        listOf(never, finished).forEach {
            assertEquals(0.0, it.fraction)
            assertNull(it.seed)
        }
    }

    @Test
    fun `a read chapter left halfway resumes halfway`() {
        val resolved = StepLandings.resolve(StepLanding.Saved, position(0.5), markedRead = true)

        assertEquals(0.5, resolved.fraction)
        assertEquals(0.5, resolved.seed)
    }

    @Test
    fun `a reload keeps the place and holds no seed of its own`() {
        val resolved = StepLandings.resolve(StepLanding.Keep(0.62), position = null, markedRead = false)

        assertEquals(0.62, resolved.fraction)
        assertNull(resolved.seed)
        assertEquals(0.0, StepLandings.resolve(StepLanding.Keep(-3.0), null, false).fraction)
        assertEquals(1.0, StepLandings.resolve(StepLanding.Keep(7.0), null, false).fraction)
    }

    @Test
    fun `backing in lands at the end with nothing to hold`() {
        val resolved = StepLandings.resolve(StepLanding.End, position(0.2), markedRead = false)

        assertEquals(1.0, resolved.fraction)
        assertNull(resolved.seed)
    }

    @Test
    fun `a picked page is the landing`() {
        val resolved = StepLandings.resolve(StepLanding.Page(3), position(0.2), markedRead = false)

        assertEquals(3, resolved.page)
        assertNull(resolved.seed)
    }

    @Test
    fun `a paged comic lands on the cell its share stands for and a strip or a novel on the share`() {
        val half = StepLandings.resolve(StepLanding.Keep(0.5), null, false)

        assertEquals(LandingPlace(page = 2, fraction = null), StepLandings.place(half, ReaderKind.Comic, pagedComic = true, pageCount = 4))
        assertEquals(
            LandingPlace(page = null, fraction = 0.5),
            StepLandings.place(half, ReaderKind.Comic, pagedComic = false, pageCount = 4),
        )
        assertEquals(
            LandingPlace(page = null, fraction = 0.5),
            StepLandings.place(half, ReaderKind.Novel, pagedComic = false, pageCount = 0),
        )
    }

    @Test
    fun `the top lands nowhere`() {
        val top = StepLandings.resolve(StepLanding.Saved, null, false)

        assertNull(StepLandings.place(top, ReaderKind.Comic, pagedComic = true, pageCount = 4))
        assertNull(StepLandings.place(top, ReaderKind.Novel, pagedComic = false, pageCount = 0))
    }

    @Test
    fun `a picked page is held inside the chapter and means nothing to a novel`() {
        val far = StepLandings.resolve(StepLanding.Page(40), null, false)
        val negative = StepLandings.resolve(StepLanding.Page(-2), null, false)

        assertEquals(LandingPlace(3, null), StepLandings.place(far, ReaderKind.Comic, pagedComic = false, pageCount = 4))
        assertEquals(LandingPlace(0, null), StepLandings.place(negative, ReaderKind.Comic, pagedComic = true, pageCount = 4))
        assertNull(StepLandings.place(far, ReaderKind.Comic, pagedComic = false, pageCount = 0))
        assertNull(StepLandings.place(far, ReaderKind.Novel, pagedComic = false, pageCount = 0))
    }

    @Test
    fun `only a novel backed into by a gesture lands at its end`() {
        val gestures = listOf(StepCause.Key, StepCause.Pull, StepCause.AutoAdvance, StepCause.InfiniteScroll)
        gestures.forEach { assertTrue(StepLandings.landsAtEnd(ReaderKind.Novel, forward = false, cause = it)) }

        assertFalse(StepLandings.landsAtEnd(ReaderKind.Novel, forward = false, cause = StepCause.Button))
        assertFalse(StepLandings.landsAtEnd(ReaderKind.Novel, forward = false, cause = StepCause.TapZone))
        gestures.forEach { assertFalse(StepLandings.landsAtEnd(ReaderKind.Novel, forward = true, cause = it)) }
        gestures.forEach { assertFalse(StepLandings.landsAtEnd(ReaderKind.Comic, forward = false, cause = it)) }
    }
}
