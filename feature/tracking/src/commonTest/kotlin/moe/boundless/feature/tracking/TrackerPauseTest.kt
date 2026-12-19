package moe.boundless.feature.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.model.tracking.TrackerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackerPauseTest {
    private var now = 1_000L
    private val pause = TrackerPause { now }

    @Test
    fun `a tracker is paused for the seconds it was given and then resumes`() =
        runTest {
            assertFalse(pause.isPaused(TrackerId.AniList))
            assertTrue(pause.pause(TrackerId.AniList, 90), "the first pause is news")
            assertTrue(pause.isPaused(TrackerId.AniList))
            assertFalse(pause.isPaused(TrackerId.MyAnimeList), "another tracker is not held")
            now += 89_000
            assertTrue(pause.isPaused(TrackerId.AniList))
            now += 2_000
            assertFalse(pause.isPaused(TrackerId.AniList))
        }

    @Test
    fun `a second pause while paused is not news and never shortens the first`() =
        runTest {
            assertTrue(pause.pause(TrackerId.AniList, 120))
            assertFalse(pause.pause(TrackerId.AniList, 5))
            now += 60_000
            assertTrue(pause.isPaused(TrackerId.AniList))
        }

    @Test
    fun `the same words are spoken once a minute`() =
        runTest {
            assertTrue(pause.shouldSpeak("k"))
            assertFalse(pause.shouldSpeak("k"))
            assertTrue(pause.shouldSpeak("other"))
            now += 61_000
            assertTrue(pause.shouldSpeak("k"))
        }

    @Test
    fun `only failures more requests will not cure ask for a rest`() {
        assertEquals(90, TrackerPause.restFor(AppError.Network("no route")))
        assertEquals(60, TrackerPause.restFor(AppError.Http(429, "Too Many Requests")))
        assertEquals(47, TrackerPause.restFor(AppError.Http(429, "Too Many Requests", retryAfterSeconds = 47)))
        assertEquals(30, TrackerPause.restFor(AppError.Http(503, "down")))
        assertNull(TrackerPause.restFor(AppError.Http(400, "validation")))
        assertNull(TrackerPause.restFor(AppError.Http(401, "unauthorized")))
        assertNull(TrackerPause.restFor(AppError.Parse("odd")))
    }
}
