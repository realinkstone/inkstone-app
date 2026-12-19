package moe.boundless.feature.tracking

import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.tracking.TrackerTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TrackerRotatedTokenAndProgressTest {
    private suspend fun kotlinx.coroutines.test.TestScope.refreshingRig(): Rig {
        val rig = Rig(this)
        rig.cloud.accounts[TrackerId.MyAnimeList] =
            TrackerAccount(TrackerId.MyAnimeList, "old", "ref1", "2026-10-22T10:30:00Z", "u1", "reader")
        rig.adapter().refreshes = true
        rig.adapter().expired = { it == "2026-10-22T10:30:00Z" }
        rig.adapter().refreshAnswers += Outcome.Success(TrackerTokens("new", "ref2", "2026-10-22T20:00:00Z"))
        rig.service.load()
        advanceUntilIdle()
        return rig
    }

    @Test
    fun `a refused save of a rotated token is tried again and lands`() =
        runTest {
            val rig = refreshingRig()
            rig.cloud.saveFailures = 2

            rig.service.search(TrackerId.MyAnimeList, "x")
            advanceUntilIdle()

            assertEquals(
                "new/ref2",
                rig.cloud.accounts
                    .getValue(TrackerId.MyAnimeList)
                    .let { "${it.accessToken}/${it.refreshToken}" },
            )
            assertEquals(3, rig.cloud.calls.count { it.startsWith("save") && it.endsWith("new/ref2") })
        }

    @Test
    fun `a rotated token the server never takes is kept for the session and logged`() =
        runTest {
            val rig = refreshingRig()
            rig.cloud.saveFailures = 3

            rig.service.search(TrackerId.MyAnimeList, "x")
            advanceUntilIdle()

            assertTrue("search x with new" in rig.adapter().calls)
            assertTrue(rig.log.entries.any { it.message.contains("could not be saved") })
            // Not refreshed again: the new token is the one in use, and the next call saves it.
            rig.service.search(TrackerId.MyAnimeList, "y")
            assertTrue("search y with new" in rig.adapter().calls)
            assertEquals(1, rig.adapter().calls.count { it.startsWith("refresh") })
            assertEquals(
                "new/ref2",
                rig.cloud.accounts
                    .getValue(TrackerId.MyAnimeList)
                    .let { "${it.accessToken}/${it.refreshToken}" },
            )
        }

    @Test
    fun `a chapter number that is a date is not pushed`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 5, "Reading", null, null)

            rig.service.chapterFinished(SERIES, 20240101.0, 20)
            rig.service.chapterFinished(SERIES, 20240101.0, null)

            assertTrue(rig.adapter().calls.none { it.startsWith("update") })
        }

    @Test
    fun `a chapter number past the count of chapters by gaps is still pushed`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 5, "Reading", null, null)

            rig.service.chapterFinished(SERIES, 120.0, 100)

            assertTrue(rig.adapter().calls.any { it.startsWith("update 77 120") })
        }
}
