package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.core.model.tracking.TrackLibraryEntry
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.data.tracking.TrackerCallback
import moe.boundless.data.tracking.TrackerMarkOutcome
import moe.boundless.data.tracking.TrackerRegistry
import moe.boundless.data.tracking.TrackerSignInMethod
import moe.boundless.data.tracking.TrackerTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultTrackingServiceTest {
    @Test
    fun `signed out load leaves nothing and says so`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.signedIn = false
            rig.service.load()
            assertFalse(rig.service.state.value.signedIn)
            assertTrue(
                rig.service.state.value.connections
                    .isEmpty(),
            )
        }

    @Test
    fun `a tracker that fails the score refresh is tried once and logged once`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.adapter().failWith = AppError.Network("offline")
            rig.link(media = "1", series = SeriesRef("ext", "a"))
            rig.link(media = "2", series = SeriesRef("ext", "b"))
            rig.link(media = "3", series = SeriesRef("ext", "c"))
            rig.service.load()
            advanceUntilIdle()

            assertEquals(listOf("find 1"), rig.adapter().calls)
            val entry = rig.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("Tracking could not refresh the score of a at MyAnimeList: offline. 2 more titles were not tried.", entry.message)
        }

    @Test
    fun `a failing tracker does not stop another from refreshing`() =
        runTest {
            val rig = Rig(this)
            rig.connect(TrackerId.MyAnimeList)
            rig.connect(TrackerId.AniList)
            rig.adapter(TrackerId.MyAnimeList).failWith = AppError.Network("offline")
            rig.adapter(TrackerId.AniList).entries["9"] = TrackLibraryEntry("9", 3, "Reading", 8, null, null)
            rig.link(TrackerId.MyAnimeList, "1", SeriesRef("ext", "a"))
            rig.link(TrackerId.AniList, "9", SeriesRef("ext", "a"))
            rig.service.load()
            advanceUntilIdle()

            assertEquals(1, rig.log.entries.size)
            assertTrue("find 9" in rig.adapter(TrackerId.AniList).calls)
        }

    @Test
    fun `load brings the connections and links and a failed read is flagged`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            assertEquals(
                listOf(TrackerId.MyAnimeList),
                rig.service.state.value.connections.keys
                    .toList(),
            )
            assertEquals(1, rig.service.state.value.links.size)
            assertTrue(rig.service.state.value.loaded)

            rig.cloud.failLoad = AppError.Network("offline")
            rig.service.load()
            assertTrue(rig.service.state.value.loadFailed)
        }

    @Test
    fun `binding a title the tracker lacks creates it with the furthest read chapter`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.service.load()
            val done = rig.service.bind(SERIES, TrackerId.MyAnimeList, "77", chapters(read = 4))
            assertIs<Outcome.Success<Unit>>(done)
            assertTrue("create 77 4 Reading" in rig.adapter().calls)
            assertEquals(listOf(TrackingLink(SERIES, "mal", "77")), rig.cloud.links)
            val snapshot =
                rig.service.state.value
                    .entryOf(SERIES, TrackerId.MyAnimeList)!!
            assertEquals(4, snapshot.progress)
            assertEquals(LocalTrackStatus.Reading, snapshot.status)
        }

    @Test
    fun `binding with nothing read plans to read`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.service.load()
            rig.service.bind(SERIES, TrackerId.MyAnimeList, "77", chapters(read = 0))
            assertTrue("create 77 0 PlanToRead" in rig.adapter().calls)
        }

    @Test
    fun `binding a title the tracker has pulls its progress into the read marks and pushes ours when ahead`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.service.load()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 3, "PlanToRead", 8, null)
            val done = rig.service.bind(SERIES, TrackerId.MyAnimeList, "77", chapters(read = 6))
            assertIs<Outcome.Success<Unit>>(done)
            // Chapters 1 to 3 the tracker has are marked read here only when they were not read already: 1 to 6 are.
            assertTrue(rig.marks.calls.none { it.startsWith("read") })
            assertTrue("update 77 6 Reading score=null done=null start=null" in rig.adapter().calls)
            assertEquals(
                8.0 / 10 * 10,
                rig.scores.notes
                    .single()
                    .second,
            )
        }

    @Test
    fun `binding a title the tracker is ahead on marks the missing chapters read`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.service.load()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 5, "Reading", null, null)
            rig.service.bind(SERIES, TrackerId.MyAnimeList, "77", chapters(read = 2))
            assertEquals("read ext:m1 c3,c4,c5", rig.marks.calls.single())
            assertTrue(rig.adapter().calls.none { it.startsWith("update") })
        }

    @Test
    fun `a link to a title this app does not hold is not looked up`() =
        runTest {
            val rig = Rig(this)
            val player = SeriesRef("video", "anime1")
            rig.connect()
            rig.link()
            rig.link(media = "88", series = player)
            rig.scores.foreign += player
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 3, "Reading", 8, null)
            rig.adapter().entries["88"] = TrackLibraryEntry("88", 1, "Reading", 9, null)
            rig.service.load()
            advanceUntilIdle()
            assertEquals(listOf("find 77"), rig.adapter().calls.filter { it.startsWith("find") })
            assertTrue(rig.scores.notes.none { it.first == player })
        }

    @Test
    fun `a title the tracker does not know does not stop the pass`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link(media = "55", series = SeriesRef("ext", "gone"))
            rig.link()
            rig.adapter().failFor["55"] = AppError.Http(404, "Not Found")
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 3, "Reading", 8, null)
            rig.service.load()
            advanceUntilIdle()
            assertEquals(listOf("find 55", "find 77"), rig.adapter().calls.filter { it.startsWith("find") })
            assertEquals(1, rig.scores.notes.size)
            assertTrue(rig.log.entries.isEmpty())
        }

    @Test
    fun `a failed bind leaves no link`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.service.load()
            rig.adapter().failWith = AppError.Network("down")
            val done = rig.service.bind(SERIES, TrackerId.MyAnimeList, "77", chapters())
            assertIs<Outcome.Failure>(done)
            assertTrue(rig.cloud.links.isEmpty())
        }

    @Test
    fun `an edit shows at once and is kept when the tracker takes it`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 3, "Reading", null, null)
            rig.service.refresh(SERIES, force = true)

            val done = rig.service.update(SERIES, TrackerId.MyAnimeList, TrackEntryPatch(score = 8))
            assertIs<Outcome.Success<Unit>>(done)
            assertEquals(
                8,
                rig.service.state.value
                    .entryOf(SERIES, TrackerId.MyAnimeList)!!
                    .score,
            )
            assertEquals(
                8,
                rig
                    .adapter()
                    .entries
                    .getValue("77")
                    .score,
            )
            assertTrue(
                rig.scores.notes
                    .last()
                    .third,
            )
        }

    @Test
    fun `an edit the tracker refuses puts the snapshot back`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 3, "Reading", 5, null)
            rig.service.refresh(SERIES, force = true)
            rig.adapter().failWith = AppError.Http(500, "boom")

            val done = rig.service.update(SERIES, TrackerId.MyAnimeList, TrackEntryPatch(score = 9))
            assertIs<Outcome.Failure>(done)
            assertEquals(
                5,
                rig.service.state.value
                    .entryOf(SERIES, TrackerId.MyAnimeList)!!
                    .score,
            )
        }

    @Test
    fun `an edit of a title that left the list says so`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            val done = rig.service.update(SERIES, TrackerId.MyAnimeList, TrackEntryPatch(progress = 4))
            assertTrue((done as Outcome.Failure).error.message.contains("no longer on your MyAnimeList list"))
            assertFalse(
                rig.service.state.value
                    .entryOf(SERIES, TrackerId.MyAnimeList)!!
                    .onList,
            )
        }

    @Test
    fun `finishing a chapter pushes forward only`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 5, "Reading", null, null)

            rig.service.chapterFinished(SERIES, 4.0, 20)
            assertTrue(rig.adapter().calls.none { it.startsWith("update") })
            rig.service.chapterFinished(SERIES, 6.5, 20)
            assertTrue("update 77 6 Reading score=null done=null start=null" in rig.adapter().calls)
            rig.service.chapterFinished(SERIES, 20.0, 20)
            assertTrue(
                rig
                    .adapter()
                    .calls
                    .last()
                    .contains("Completed"),
            )
        }

    @Test
    fun `a chapter finished later is pushed on the service's scope and the caller waits for no tracker`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 5, "Reading", null, null)

            rig.service.chapterFinishedLater(SERIES, 6.0, 20)
            assertTrue(rig.adapter().calls.none { it.startsWith("update") }, "the caller is back before any tracker is asked")

            advanceUntilIdle()
            assertTrue("update 77 6 Reading score=null done=null start=null" in rig.adapter().calls)
        }

    @Test
    fun `a push held back by incognito does nothing`() =
        runTest {
            val rig = Rig(this, paused = true)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            val before = rig.adapter().calls.size
            rig.service.chapterFinished(SERIES, 6.0, 20)
            assertEquals(before, rig.adapter().calls.size)
        }

    @Test
    fun `mark up to marks the chapters and moves the tracker once`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 2, "Reading", null, null)

            val result = rig.service.markUpTo(SERIES, chapters(read = 2), 5.0, 20)
            assertEquals(listOf("c3", "c4", "c5"), result.markedChapterIds)
            assertEquals(TrackerMarkOutcome.Updated, result.trackers.single().outcome)
            assertEquals(
                5,
                rig
                    .adapter()
                    .entries
                    .getValue("77")
                    .progress,
            )

            val again = rig.service.markUpTo(SERIES, chapters(read = 5), 5.0, 20)
            assertEquals(TrackerMarkOutcome.AlreadyThere, again.trackers.single().outcome)
        }

    @Test
    fun `an unauthorized answer asks the reader to connect again`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().failWith = AppError.Http(401, "MyAnimeList: unauthorized (401)")
            rig.service.update(SERIES, TrackerId.MyAnimeList, TrackEntryPatch(progress = 1))
            assertTrue(
                rig.service.state.value.connections
                    .getValue(TrackerId.MyAnimeList)
                    .needsReauth,
            )
            assertEquals(listOf(TrackerId.MyAnimeList), rig.cloud.reauth)
            assertTrue(rig.service.markUpToTargets(SERIES).isEmpty())
        }

    @Test
    fun `an expired token is refreshed and saved before the call`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.accounts[TrackerId.MyAnimeList] =
                TrackerAccount(TrackerId.MyAnimeList, "old", "ref1", "2026-10-22T10:30:00Z", "u1", "reader")
            rig.adapter().refreshes = true
            rig.adapter().expired = { it == "2026-10-22T10:30:00Z" }
            rig.adapter().refreshAnswers += Outcome.Success(TrackerTokens("new", "ref2", "2026-10-22T20:00:00Z"))
            rig.service.load()
            advanceUntilIdle()

            rig.service.search(TrackerId.MyAnimeList, "x")
            assertTrue("search x with new" in rig.adapter().calls)
            assertEquals(
                "new/ref2",
                rig.cloud.accounts
                    .getValue(TrackerId.MyAnimeList)
                    .let { "${it.accessToken}/${it.refreshToken}" },
            )
        }

    @Test
    fun `a refresh another device already did is picked up from the server`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.accounts[TrackerId.MyAnimeList] =
                TrackerAccount(TrackerId.MyAnimeList, "old", "ref1", "2026-10-22T10:30:00Z", "u1", "reader")
            rig.adapter().refreshes = true
            rig.adapter().expired = { it == "2026-10-22T10:30:00Z" }
            rig.service.load()
            advanceUntilIdle()
            // The first refresh is refused; the server row now holds a rotated token that is still good.
            rig.cloud.accounts[TrackerId.MyAnimeList] =
                TrackerAccount(TrackerId.MyAnimeList, "rotated", "ref9", "2026-10-22T20:00:00Z", "u1", "reader")

            rig.service.search(TrackerId.MyAnimeList, "x")
            assertTrue("search x with rotated" in rig.adapter().calls)
        }

    @Test
    fun `a refresh the tracker rejects marks the account for reconnecting`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.accounts[TrackerId.MyAnimeList] =
                TrackerAccount(TrackerId.MyAnimeList, "old", "ref1", "2026-10-22T10:30:00Z", "u1", "reader")
            rig.adapter().refreshes = true
            rig.adapter().expired = { true }
            rig.service.load()
            advanceUntilIdle()
            val found = rig.service.search(TrackerId.MyAnimeList, "x")
            assertIs<Outcome.Failure>(found)
            assertTrue(
                rig.service.state.value.connections
                    .getValue(TrackerId.MyAnimeList)
                    .needsReauth,
            )
        }

    @Test
    fun `a MyAnimeList redirect is exchanged and saved`() =
        runTest {
            val rig = Rig(this)
            rig.adapter().challenge =
                moe.boundless.data.tracking
                    .TrackerAuthChallenge("https://x", verifier = "verif", state = "st")
            rig.adapter().exchange = Outcome.Success(signIn())
            rig.service.load()
            val challenge = (rig.service.begin(TrackerId.MyAnimeList) as Outcome.Success).value
            assertEquals(TrackerId.MyAnimeList, rig.service.state.value.connecting)
            assertEquals("https://x", challenge.url)

            val done = rig.service.complete(TrackerCallback(TrackerId.MyAnimeList, "the-code", null, "st", null))
            assertIs<Outcome.Success<Unit>>(done)
            assertTrue("exchange the-code verif" in rig.adapter().calls)
            assertNull(rig.service.state.value.connecting)
            assertEquals(
                "reader",
                rig.service.state.value.connections
                    .getValue(TrackerId.MyAnimeList)
                    .username,
            )
            assertEquals(
                "tok/ref",
                rig.cloud.accounts
                    .getValue(TrackerId.MyAnimeList)
                    .let { "${it.accessToken}/${it.refreshToken}" },
            )
        }

    @Test
    fun `a MangaBaka redirect with the wrong state is refused and the pending sign in is spent`() =
        runTest {
            val rig = Rig(this)
            rig.adapter(TrackerId.MangaBaka).challenge =
                moe.boundless.data.tracking
                    .TrackerAuthChallenge("https://mb", verifier = "v", state = "good")
            rig.adapter(TrackerId.MangaBaka).exchange = Outcome.Success(signIn())
            rig.service.load()
            rig.service.begin(TrackerId.MangaBaka)

            val bad = rig.service.complete(TrackerCallback(TrackerId.MangaBaka, "c", null, "evil", null))
            assertTrue((bad as Outcome.Failure).error.message.contains("could not be verified"))
            assertTrue(rig.secrets.values.isEmpty())

            rig.service.begin(TrackerId.MangaBaka)
            val wrongIssuer = rig.service.complete(TrackerCallback(TrackerId.MangaBaka, "c", null, "good", "https://evil"))
            assertIs<Outcome.Failure>(wrongIssuer)

            rig.service.begin(TrackerId.MangaBaka)
            val ok = rig.service.complete(TrackerCallback(TrackerId.MangaBaka, "c", null, "good", "https://mangabaka.org/auth"))
            assertIs<Outcome.Success<Unit>>(ok)
        }

    @Test
    fun `an AniList redirect is exchanged by the server`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.exchangeAnswer = Outcome.Success(TrackerAccount(TrackerId.AniList, "t", "r", null, "5", "ani"))
            rig.adapter(TrackerId.AniList).challenge =
                moe.boundless.data.tracking
                    .TrackerAuthChallenge("https://a", state = "s1")
            rig.service.load()
            rig.service.begin(TrackerId.AniList)
            val done = rig.service.complete(TrackerCallback(TrackerId.AniList, "code", null, "s1", null))
            assertIs<Outcome.Success<Unit>>(done)
            assertEquals(
                "ani",
                rig.service.state.value.connections
                    .getValue(TrackerId.AniList)
                    .username,
            )
        }

    @Test
    fun `a redirect that carries an error is refused with the tracker named`() =
        runTest {
            val rig = Rig(this)
            rig.service.load()
            val done = rig.service.complete(TrackerCallback(TrackerId.MyAnimeList, null, "access_denied", null, null))
            assertEquals("MyAnimeList: access_denied", (done as Outcome.Failure).error.message)
        }

    @Test
    fun `a password sign in saves the account`() =
        runTest {
            val rig = Rig(this, kinds = listOf(TrackerId.Kitsu))
            rig.adapter(TrackerId.Kitsu).loginAnswer = Outcome.Success(signIn(access = "k-tok", refresh = "k-ref", name = "kit"))
            rig.service.load()
            val done = rig.service.login(TrackerId.Kitsu, " me@example.com ", "pw")
            assertIs<Outcome.Success<Unit>>(done)
            assertTrue("login me@example.com" in rig.adapter(TrackerId.Kitsu).calls)
            assertEquals(
                "k-tok/k-ref",
                rig.cloud.accounts
                    .getValue(TrackerId.Kitsu)
                    .let { "${it.accessToken}/${it.refreshToken}" },
            )
            assertEquals(
                "kit",
                rig.service.state.value.connections
                    .getValue(TrackerId.Kitsu)
                    .username,
            )
        }

    @Test
    fun `without a Boundless account nothing connects`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.signedIn = false
            val begun = rig.service.begin(TrackerId.MyAnimeList)
            assertIs<AppError.InvalidInput>((begun as Outcome.Failure).error)
            assertIs<Outcome.Failure>(rig.service.login(TrackerId.MyAnimeList, "a", "b"))
        }

    @Test
    fun `disconnecting removes the account the links and the snapshots of that tracker only`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.connect(TrackerId.AniList)
            rig.link()
            rig.link(TrackerId.AniList, "9")
            rig.service.load()
            advanceUntilIdle()
            rig.adapter(TrackerId.AniList).entries["9"] = TrackLibraryEntry("9", 1, "Reading", null, null)
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 1, "Reading", null, null)
            rig.service.refresh(SERIES, force = true)

            rig.service.disconnect(TrackerId.MyAnimeList)
            val state = rig.service.state.value
            assertEquals(listOf(TrackerId.AniList), state.connections.keys.toList())
            assertEquals(listOf("anilist"), state.links.map { it.tracker })
            assertNull(state.entryOf(SERIES, TrackerId.MyAnimeList))
            assertEquals("remove mal", rig.cloud.calls.last())
        }

    @Test
    fun `a tracker with no network is asked once and the rest of the library is left alone`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            val titles = (1..30).map { SeriesRef("src", "title-$it") }
            for (title in titles) rig.link(media = title.mangaId, series = title)
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().failWith = AppError.Network("Unable to resolve host")
            val before = rig.adapter().calls.count { it.startsWith("find") }
            for (title in titles) rig.service.refresh(title, force = true)
            advanceUntilIdle()
            assertEquals(1, rig.adapter().calls.count { it.startsWith("find") } - before, "one request found the network down")
            assertTrue(rig.service.isPaused(TrackerId.MyAnimeList))
            val said = rig.log.entries.filter { it.message.contains("could not refresh") }
            assertEquals(1, said.size, "and said so once, not once per title")
            assertTrue(said.single().message.contains("Paused for 90 s"))
        }

    @Test
    fun `a rate limit pauses the tracker for the wait it asked for`() =
        runTest {
            val rig = Rig(this)
            rig.connect(TrackerId.AniList)
            rig.link(TrackerId.AniList, "9")
            rig.service.load()
            advanceUntilIdle()
            rig.adapter(TrackerId.AniList).failWith = AppError.Http(429, "AniList: Too Many Requests.", retryAfterSeconds = 45)
            rig.service.refresh(SERIES, force = true)
            advanceUntilIdle()
            assertTrue(rig.service.isPaused(TrackerId.AniList))
            rig.clock.advance(kotlin.time.Duration.parse("46s"))
            assertFalse(rig.service.isPaused(TrackerId.AniList))
        }

    @Test
    fun `a failure that is the title's own is written once a minute rather than for every title`() =
        runTest {
            val rig = Rig(this)
            rig.connect(TrackerId.AniList)
            val titles = (1..10).map { SeriesRef("src", "t-$it") }
            for (title in titles) rig.link(TrackerId.AniList, title.mangaId, title)
            rig.service.load()
            advanceUntilIdle()
            rig.adapter(TrackerId.AniList).failWith = AppError.Http(400, "AniList: validation")
            for (title in titles) rig.service.refresh(title, force = true)
            advanceUntilIdle()
            assertFalse(rig.service.isPaused(TrackerId.AniList), "a refused field is not a reason to stop asking")
            assertEquals(1, rig.log.entries.count { it.message.contains("could not refresh AniList: AniList: validation") })
        }

    @Test
    fun `refresh reads each link once a minute unless forced`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 1, "Reading", null, null)
            val before = rig.adapter().calls.size
            rig.service.refresh(SERIES)
            rig.service.refresh(SERIES)
            assertEquals(1, rig.adapter().calls.size - before)
            rig.service.refresh(SERIES, force = true)
            assertEquals(2, rig.adapter().calls.size - before)
        }

    @Test
    fun `removing from the list deletes the entry and unlinks`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.link()
            rig.service.load()
            advanceUntilIdle()
            rig.adapter().entries["77"] = TrackLibraryEntry("77", 1, "Reading", null, null)
            rig.service.remove(SERIES, TrackerId.MyAnimeList)
            assertTrue(rig.adapter().entries.isEmpty())
            assertTrue(rig.cloud.links.isEmpty())
            assertTrue(
                rig.service.state.value.links
                    .isEmpty(),
            )
        }

    @Test
    fun `link all binds the connected trackers that have an id and skips Bangumi`() =
        runTest {
            val rig = Rig(this)
            rig.connect()
            rig.connect(TrackerId.AniList)
            rig.service.load()
            advanceUntilIdle()
            val results =
                rig.service.linkAll(
                    SERIES,
                    mapOf(
                        TrackerId.MyAnimeList to "1",
                        TrackerId.AniList to "2",
                        TrackerId.Bangumi to "3",
                        TrackerId.Kitsu to "4",
                    ),
                    chapters(read = 1),
                )
            assertEquals(listOf(TrackerId.AniList, TrackerId.MyAnimeList), results.map { it.first }.sortedBy { it.ordinal })
            assertTrue(results.all { it.second == null })
        }
}
