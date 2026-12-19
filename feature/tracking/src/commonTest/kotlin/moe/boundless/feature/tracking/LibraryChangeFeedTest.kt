package moe.boundless.feature.tracking

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.tracking.LibraryChange
import moe.boundless.data.tracking.LibraryChangesPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val BAKA = TrackerId.MangaBaka
private val OTHER = SeriesRef("ext", "m2")

private fun page(
    cursor: String,
    more: Boolean = false,
    vararg changes: LibraryChange,
): Outcome<LibraryChangesPage> = Outcome.Success(LibraryChangesPage(changes.toList(), cursor, more))

private fun up(
    id: String,
    progress: Int = 1,
    status: String = "Reading",
    score: Int? = null,
) = LibraryChange.Upsert(id, TrackLibraryEntry(id, progress, status, score, null))

private fun Rig.feed(): Rig {
    connect(BAKA)
    adapter(BAKA).hasLibraryChanges = true
    return this
}

private fun Rig.progress(series: SeriesRef = SERIES) =
    service.state.value
        .entryOf(series, BAKA)
        ?.progress

private fun Rig.changeCalls() = adapter(BAKA).calls.filter { it.startsWith("changes") }

private fun Rig.finds() = adapter(BAKA).calls.filter { it.startsWith("find") }

/** A first walk of an empty list: the bootstrap page, then the delta pass from its end cursor. */
private fun Rig.bootstrapped(
    first: String = "b0",
    vararg changes: LibraryChange,
) {
    adapter(BAKA).feedAnswers += page(first, false, *changes)
    adapter(BAKA).feedAnswers += page("b1")
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryChangeFeedTest {
    private suspend fun TestScope.loaded(setup: Rig.() -> Unit): Rig {
        val rig = Rig(this).feed()
        rig.link(BAKA, "1", SERIES)
        rig.link(BAKA, "2", OTHER)
        rig.setup()
        rig.service.load()
        advanceUntilIdle()
        return rig
    }

    @Test
    fun `the first pass bootstraps from no cursor and reads no title one by one`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4, score = 80)) }

            assertEquals(listOf("changes -", "changes b0"), rig.changeCalls())
            assertTrue(rig.finds().isEmpty())
            val seen =
                rig.service.state.value
                    .entryOf(SERIES, BAKA)!!
            assertTrue(seen.onList)
            assertEquals(4, seen.progress)
            assertEquals(LocalTrackStatus.Reading, seen.status)
            assertTrue(rig.scores.notes.any { it.first == SERIES })
            // A linked title the list does not hold is not on the list.
            assertFalse(
                rig.service.state.value
                    .entryOf(OTHER, BAKA)!!
                    .onList,
            )
        }

    @Test
    fun `a bootstrap spread over pages is applied once the last page is in and follows more not the page size`() =
        runTest {
            val rig =
                loaded {
                    adapter(BAKA).feedAnswers += page("p1", true, up("1", progress = 2))
                    adapter(BAKA).feedAnswers += page("p2", true)
                    adapter(BAKA).feedAnswers += page("p3", false, up("2", progress = 8))
                    adapter(BAKA).feedAnswers += page("p4")
                }

            assertEquals(listOf(null, "p1", "p2", "p3"), rig.adapter(BAKA).feedCursors)
            assertEquals(2, rig.progress(SERIES))
            assertEquals(8, rig.progress(OTHER))
        }

    @Test
    fun `an incremental pass sends the saved cursor and applies an upsert`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.adapter(BAKA).feedAnswers += page("i1", false, up("1", progress = 9, status = "Completed", score = 90))

            rig.service.refresh(SERIES, force = true)

            assertEquals(listOf(null, "b0", "b1"), rig.adapter(BAKA).feedCursors)
            assertTrue(rig.finds().isEmpty())
            val seen =
                rig.service.state.value
                    .entryOf(SERIES, BAKA)!!
            assertEquals(9, seen.progress)
            assertEquals(LocalTrackStatus.Completed, seen.status)
        }

    @Test
    fun `an empty page changes nothing and its cursor is the one to send next`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.adapter(BAKA).feedAnswers += page("e1")
            rig.adapter(BAKA).feedAnswers += page("e2")

            rig.service.refresh(SERIES, force = true)
            rig.service.refresh(SERIES, force = true)

            assertEquals(listOf(null, "b0", "b1", "e1"), rig.adapter(BAKA).feedCursors)
            assertEquals(4, rig.progress())
        }

    @Test
    fun `a page that has more is followed at once and each page lands before the next is asked for`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            val seenWhenAsked = mutableListOf<Pair<String?, Int?>>()
            rig.adapter(BAKA).onFeedRequest = { cursor -> seenWhenAsked += cursor to rig.progress() }
            rig.adapter(BAKA).feedAnswers += page("i1", true, up("1", progress = 6))
            rig.adapter(BAKA).feedAnswers += page("i2", false, up("1", progress = 7))

            rig.service.refresh(SERIES, force = true)

            assertEquals(listOf<Pair<String?, Int?>>("b1" to 4, "i1" to 6), seenWhenAsked)
            assertEquals(7, rig.progress())
        }

    @Test
    fun `a delete means the title is no longer on the list as a missing entry does`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.adapter(BAKA).feedAnswers += page("i1", false, LibraryChange.Delete("1"))

            rig.service.refresh(SERIES, force = true)

            assertFalse(
                rig.service.state.value
                    .entryOf(SERIES, BAKA)!!
                    .onList,
            )
            assertTrue(rig.finds().isEmpty())
        }

    @Test
    fun `a title linked after the walk is answered from the replica`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1"), up("40", progress = 12)) }
            val late = SeriesRef("ext", "late")
            rig.cloud.links += TrackingLink(late, BAKA.storedName, "40")
            rig.service.load()
            advanceUntilIdle()

            assertEquals(12, rig.progress(late))
            assertTrue(rig.finds().isEmpty())
        }

    @Test
    fun `a cursor the tracker refuses starts the list over`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.adapter(BAKA).feedAnswers += Outcome.Failure(AppError.Http(400, "MangaBaka: Invalid cursor"))
            rig.adapter(BAKA).feedAnswers += page("r0", false, up("1", progress = 11))
            rig.adapter(BAKA).feedAnswers += page("r1")

            rig.service.refresh(SERIES, force = true)

            assertEquals(listOf(null, "b0", "b1", null, "r0"), rig.adapter(BAKA).feedCursors)
            assertEquals(11, rig.progress())
            assertTrue(rig.finds().isEmpty())
        }

    @Test
    fun `a feed that fails falls back to one read a title and is logged once`() =
        runTest {
            val rig =
                loaded {
                    adapter(BAKA).entries["1"] = TrackLibraryEntry("1", 5, "Reading", null, null)
                    adapter(BAKA).feedAnswers += Outcome.Failure(AppError.Http(503, "MangaBaka: HTTP 503"))
                }

            assertEquals(listOf("changes -"), rig.changeCalls())
            assertEquals(listOf("find 1", "find 2"), rig.finds())
            assertEquals(5, rig.progress())
            val entry = rig.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals(
                "Tracking could not read the MangaBaka change feed: MangaBaka: HTTP 503. Reading titles one at a time.",
                entry.message,
            )
        }

    @Test
    fun `a tracker without a feed is still read one title at a time`() =
        runTest {
            val rig = Rig(this)
            rig.connect(TrackerId.AniList)
            rig.adapter(TrackerId.AniList).entries["9"] = TrackLibraryEntry("9", 3, "Reading", null, null)
            rig.link(TrackerId.AniList, "9")
            rig.service.load()
            advanceUntilIdle()

            assertEquals(listOf("find 9"), rig.adapter(TrackerId.AniList).calls)
        }

    @Test
    fun `a walk that stops partway keeps the cursor of its last applied page`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.adapter(BAKA).feedAnswers += page("i1", true, up("1", progress = 6))
            rig.adapter(BAKA).feedAnswers += Outcome.Failure(AppError.Network("offline"))
            rig.adapter(BAKA).entries["1"] = TrackLibraryEntry("1", 6, "Reading", null, null)
            rig.service.refresh(SERIES, force = true)
            assertEquals(6, rig.progress())

            rig.adapter(BAKA).feedAnswers += page("i2")
            rig.service.refresh(SERIES, force = true)

            assertEquals(listOf(null, "b0", "b1", "i1", "i1"), rig.adapter(BAKA).feedCursors)
        }

    @Test
    fun `a bootstrap that stops partway applies nothing and the next walk starts over`() =
        runTest {
            val rig =
                loaded {
                    adapter(BAKA).entries["1"] = TrackLibraryEntry("1", 2, "Reading", null, null)
                    adapter(BAKA).feedAnswers += page("p1", true, up("1", progress = 9))
                    adapter(BAKA).feedAnswers += Outcome.Failure(AppError.Network("offline"))
                }
            // The page that arrived was not shown: the title was read by itself.
            assertEquals(2, rig.progress())

            rig.adapter(BAKA).feedAnswers += page("q0", false, up("1", progress = 3))
            rig.adapter(BAKA).feedAnswers += page("q1")
            rig.service.refresh(SERIES, force = true)

            assertEquals(listOf(null, "p1", null, "q0"), rig.adapter(BAKA).feedCursors)
            assertEquals(3, rig.progress())
        }

    @Test
    fun `a 429 holds the feed back for its Retry-After and does not fall back to a read a title`() =
        runTest {
            val rig = loaded { adapter(BAKA).feedAnswers += Outcome.Failure(AppError.Http(429, "MangaBaka: too many requests", 120)) }
            assertTrue(rig.finds().isEmpty())
            assertEquals(1, rig.log.entries.size)

            rig.service.refresh(SERIES, force = true)
            rig.clock.advance(119.seconds)
            rig.service.refresh(SERIES, force = true)
            assertEquals(listOf("changes -"), rig.changeCalls())
            assertTrue(rig.finds().isEmpty())

            rig.clock.advance(2.seconds)
            rig.bootstrapped("b0", up("1", progress = 5))
            rig.service.refresh(SERIES, force = true)
            assertEquals(listOf("changes -", "changes -", "changes b0"), rig.changeCalls())
            assertEquals(5, rig.progress())
        }

    @Test
    fun `a refused token flags the account and does not fall back`() =
        runTest {
            val rig = loaded { adapter(BAKA).feedAnswers += Outcome.Failure(AppError.Http(401, "MangaBaka: unauthorized (401)")) }

            assertEquals(listOf(BAKA), rig.cloud.reauth)
            assertTrue(rig.finds().isEmpty())
        }

    @Test
    fun `the automatic pass waits fifteen minutes between feed requests`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.adapter(BAKA).feedAnswers += page("i1", false, up("1", progress = 5))

            rig.clock.advance(14.minutes)
            rig.service.load()
            advanceUntilIdle()
            assertEquals(listOf("changes -", "changes b0"), rig.changeCalls())

            rig.clock.advance(2.minutes)
            rig.service.load()
            advanceUntilIdle()
            assertEquals(listOf("changes -", "changes b0", "changes b1"), rig.changeCalls())
            assertEquals(5, rig.progress())
        }

    @Test
    fun `opening a title within a minute of a pass asks the tracker for nothing`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            val before = rig.adapter(BAKA).calls.size

            rig.service.refresh(SERIES)

            assertEquals(before, rig.adapter(BAKA).calls.size)
            assertEquals(4, rig.progress())
        }

    @Test
    fun `a write of ours is not undone by a replica older than it`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 3)) }
            rig.adapter(BAKA).entries["1"] = TrackLibraryEntry("1", 3, "Reading", null, null)
            rig.clock.advance(10.seconds)

            rig.service.chapterFinished(SERIES, 5.0, null)
            rig.service.refresh(SERIES)

            assertEquals(5, rig.progress())
            assertTrue(rig.adapter(BAKA).calls.any { it.startsWith("update 1 5") })
            // The title was read for itself, because the replica had not seen the write.
            assertEquals(2, rig.finds().size)
        }

    @Test
    fun `signing out drops the replica and the next pass bootstraps again`() =
        runTest {
            val rig = loaded { bootstrapped("b0", up("1", progress = 4)) }
            rig.service.clear()
            rig.bootstrapped("c0", up("1", progress = 8))

            rig.service.load()
            advanceUntilIdle()

            assertEquals(listOf(null, "b0", null, "c0"), rig.adapter(BAKA).feedCursors)
            assertEquals(8, rig.progress())
        }
}
