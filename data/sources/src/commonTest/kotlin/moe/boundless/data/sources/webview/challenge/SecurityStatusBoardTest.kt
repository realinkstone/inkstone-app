package moe.boundless.data.sources.webview.challenge

import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

private const val SITE = "https://a.example"

class SecurityStatusBoardTest {
    private val clock = FakeClock()
    private val board = SecurityStatusBoard(clock)

    @Test
    fun `a site nobody has failed is not held`() {
        assertFalse(board.holds(SITE, browserMayOpen = false))
        assertNull(board.standingOf(SITE))
    }

    @Test
    fun `a site that needs a person is held twenty minutes or two with Open the Browser for Me`() {
        board.needsYou(SITE)

        clock.advance(1.minutes)
        assertTrue(board.holds(SITE, browserMayOpen = false))
        assertTrue(board.holds(SITE, browserMayOpen = true))
        clock.advance(2.minutes)
        assertTrue(board.holds(SITE, browserMayOpen = false))
        assertFalse(board.holds(SITE, browserMayOpen = true))
        clock.advance(18.minutes)
        assertFalse(board.holds(SITE, browserMayOpen = false))
    }

    @Test
    fun `a site that keeps failing backs off for longer each time`() {
        val windows = listOf(2, 5, 15, 30, 30)
        for ((index, minutes) in windows.withIndex()) {
            board.failed(SITE)
            assertEquals(index + 1, board.standingOf(SITE)?.strikes)
            clock.advance((minutes - 1).minutes)
            assertTrue(board.holds(SITE, browserMayOpen = false), "strike ${index + 1} holds for $minutes minutes")
            clock.advance(2.minutes)
            assertFalse(board.holds(SITE, browserMayOpen = false), "strike ${index + 1} is over after $minutes minutes")
        }
    }

    @Test
    fun `a different kind of setback starts the count again`() {
        board.failed(SITE)
        board.failed(SITE)
        board.needsYou(SITE)

        assertEquals(Setback.NeedsYou, board.standingOf(SITE)?.setback)
        assertEquals(1, board.standingOf(SITE)?.strikes)
    }

    @Test
    fun `clearing a site and resetting the board forget what is held`() {
        board.failed(SITE)
        board.needsYou("https://b.example")

        board.clear(SITE)
        assertNull(board.standingOf(SITE))
        assertEquals(Setback.NeedsYou, board.standingOf("https://b.example")?.setback)

        board.reset()
        assertNull(board.standingOf("https://b.example"))
    }

    @Test
    fun `the retry time is when the hold ends`() {
        board.failed(SITE)
        val standing = checkNotNull(board.standingOf(SITE))

        assertEquals(standing.sinceEpochMillis + 2.minutes.inWholeMilliseconds, board.retryAtEpochMillis(standing, browserMayOpen = false))
    }
}
