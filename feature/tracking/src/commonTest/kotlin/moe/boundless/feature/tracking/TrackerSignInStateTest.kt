package moe.boundless.feature.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.tracking.TrackerAuthChallenge
import moe.boundless.data.tracking.TrackerCallback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** A tracker redirect links an account only to a sign in this device began: its state, once, in time. */
class TrackerSignInStateTest {
    private fun Rig.aniList() {
        cloud.exchangeAnswer = Outcome.Success(TrackerAccount(TrackerId.AniList, "t", "r", null, "5", "ani"))
        adapter(TrackerId.AniList).challenge = TrackerAuthChallenge("https://a", state = "s1")
    }

    private fun callback(
        state: String?,
        tracker: TrackerId = TrackerId.AniList,
    ) = TrackerCallback(tracker, "code", null, state, null)

    @Test
    fun `a redirect with no sign in begun here is refused and nothing is exchanged`() =
        runTest {
            val rig = Rig(this)
            rig.aniList()
            rig.service.load()

            val done = rig.service.complete(callback("s1"))

            assertTrue((done as Outcome.Failure).error.message.contains("could not be verified"))
            assertNull(rig.service.state.value.connections[TrackerId.AniList])
        }

    @Test
    fun `a redirect for MyAnimeList with no sign in begun makes no exchange call`() =
        runTest {
            val rig = Rig(this)
            rig.service.load()

            val done = rig.service.complete(callback("st", TrackerId.MyAnimeList))

            assertIs<Outcome.Failure>(done)
            assertTrue(rig.adapter().calls.none { it.startsWith("exchange") })
        }

    @Test
    fun `a redirect with another state or none is refused and the sign in is spent`() =
        runTest {
            val rig = Rig(this)
            rig.aniList()
            rig.service.load()
            rig.service.begin(TrackerId.AniList)

            assertIs<Outcome.Failure>(rig.service.complete(callback("evil")))
            assertIs<Outcome.Failure>(rig.service.complete(callback("s1")))
            rig.service.begin(TrackerId.AniList)
            assertIs<Outcome.Failure>(rig.service.complete(callback(null)))
            assertTrue(rig.secrets.values.isEmpty())
        }

    @Test
    fun `a redirect with the right state links once and a replay is refused`() =
        runTest {
            val rig = Rig(this)
            rig.aniList()
            rig.service.load()
            rig.service.begin(TrackerId.AniList)

            assertIs<Outcome.Success<Unit>>(rig.service.complete(callback("s1")))
            assertIs<Outcome.Failure>(rig.service.complete(callback("s1")))
        }

    @Test
    fun `a sign in that waited more than ten minutes is refused`() =
        runTest {
            val rig = Rig(this)
            rig.aniList()
            rig.service.load()
            rig.service.begin(TrackerId.AniList)
            rig.clock.advance(10.minutes + 1.minutes)

            assertIs<Outcome.Failure>(rig.service.complete(callback("s1")))
            assertNull(rig.service.state.value.connections[TrackerId.AniList])
            assertEquals(emptyMap(), rig.secrets.values)
        }

    @Test
    fun `a sign in that is just inside the ten minutes still links`() =
        runTest {
            val rig = Rig(this)
            rig.aniList()
            rig.service.load()
            rig.service.begin(TrackerId.AniList)
            rig.clock.advance(9.minutes)

            assertIs<Outcome.Success<Unit>>(rig.service.complete(callback("s1")))
        }
}
