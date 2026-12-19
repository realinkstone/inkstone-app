package moe.boundless.data.account.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.data.account.AccountRig
import moe.boundless.data.account.SessionStore
import moe.boundless.data.account.response
import moe.boundless.data.account.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountStreakSourceTest {
    private val streakJson = """[{"current_streak":36,"longest_streak":60,"last_read_date":"2026-10-24"}]"""

    private val zoneRows = """[{"current_streak":3,"longest_streak":9,"last_read_date":"2026-10-28","timezone":"Asia/Tokyo"}]"""

    private suspend fun TestScope.signedIn(
        zone: String = "Europe/London",
        handler: suspend (TransportRequest) -> Outcome<TransportResponse>,
    ): Pair<AccountRig, DefaultAccountStreakSource> {
        val rig = AccountRig(handler)
        SessionStore(rig.secrets).write(session())
        rig.repository.restore()
        return rig to DefaultAccountStreakSource(rig.repository, rig.transport, "Test/1.0", backgroundScope, zoneId = { zone })
    }

    private val AccountRig.zoneCalls: List<TransportRequest> get() = transport.requests.filter { "rpc/set_streak_timezone" in it.url }

    @Test
    fun `a row of the server becomes the streak`() {
        val row = parseStreakRow(Json.parseToJsonElement(streakJson).let { it as JsonArray }.first() as JsonObject)

        assertEquals(36, row.current)
        assertEquals(60, row.longest)
        assertEquals(LocalDate(2026, 10, 24).toEpochDays().toInt(), row.lastReadEpochDay)
    }

    @Test
    fun `a signed in reader's streak is read from their own row`() =
        runTest {
            val (rig, source) = signedIn { response(streakJson) }
            advanceUntilIdle()

            val streak = source.streak.first()

            assertEquals(36, streak?.current)
            val ask = rig.transport.requests.last { "reading_streaks" in it.url }
            assertTrue("user_id=eq.u1" in ask.url, ask.url)
            assertEquals("Bearer access-1", ask.headers["Authorization"])
        }

    @Test
    fun `a refusal keeps the streak read before`() =
        runTest {
            var answer: Outcome<TransportResponse> = response(streakJson)
            val (_, source) = signedIn { answer }
            advanceUntilIdle()
            assertEquals(36, source.streak.first()?.current)

            answer = Outcome.Failure(AppError.Network("offline"))
            source.refresh()

            assertEquals(36, source.streak.first()?.current)
        }

    @Test
    fun `no account row means no streak`() =
        runTest {
            val (_, source) = signedIn { response("[]") }
            advanceUntilIdle()

            assertNull(source.streak.first())
        }

    @Test
    fun `signing out hides the streak`() =
        runTest {
            val (rig, source) = signedIn { response(streakJson) }
            advanceUntilIdle()
            assertEquals(36, source.streak.first()?.current)

            rig.repository.signOut()

            assertNull(source.streak.first())
        }

    @Test
    fun `a device zone the server does not have is saved`() =
        runTest {
            val (rig, source) =
                signedIn(zone = "Europe/London") { request ->
                    if ("rpc/" in request.url) response("", 204) else response(zoneRows)
                }
            source.refresh()

            val call = rig.zoneCalls.single()
            assertEquals("POST", call.method)
            assertEquals("""{"p_timezone":"Europe/London"}""", call.body)
            assertEquals("Bearer access-1", call.headers["Authorization"])
            assertEquals("application/json", call.headers["Content-Type"])
        }

    @Test
    fun `the zone the server already has is not sent again`() =
        runTest {
            val (rig, source) = signedIn(zone = "Asia/Tokyo") { response(zoneRows) }
            source.refresh()
            source.refresh()

            assertTrue(rig.zoneCalls.isEmpty())
        }

    @Test
    fun `a reader with no row yet still saves the zone`() =
        runTest {
            val (rig, source) =
                signedIn(zone = "America/Los_Angeles") { request ->
                    if ("rpc/" in request.url) response("", 204) else response("[]")
                }
            source.refresh()

            assertEquals(1, rig.zoneCalls.size)
        }

    @Test
    fun `a zone is sent once while the server accepts or refuses it`() =
        runTest {
            val (rig, source) =
                signedIn(zone = "Mars/Phobos") { request ->
                    if ("rpc/" in request.url) response("""{"message":"unknown time zone"}""", 400) else response(zoneRows)
                }
            source.refresh()
            source.refresh()
            source.refresh()

            assertEquals(1, rig.zoneCalls.size)
        }

    @Test
    fun `an unreachable server is asked again at the next read`() =
        runTest {
            var posts = 0
            val (rig, source) =
                signedIn(zone = "Europe/London") { request ->
                    when {
                        "rpc/" !in request.url -> response(zoneRows)
                        ++posts == 1 -> Outcome.Failure(AppError.Network("offline"))
                        else -> response("", 204)
                    }
                }
            source.refresh()
            source.refresh()
            source.refresh()

            assertEquals(2, rig.zoneCalls.size)
        }

    @Test
    fun `a refused zone does not hide the streak`() =
        runTest {
            val (_, source) =
                signedIn(zone = "Mars/Phobos") { request ->
                    if ("rpc/" in request.url) response("""{"message":"unknown time zone"}""", 400) else response(zoneRows)
                }
            source.refresh()

            assertEquals(3, source.streak.first()?.current)
        }
}
