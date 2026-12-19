package moe.boundless.data.account

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AccountExtrasTest {
    private suspend fun AccountRig.storing(session: AccountSession = session()): AccountRig {
        SessionStore(secrets).write(session)
        repository.restore()
        return this
    }

    private fun server(
        redeem: Outcome<moe.boundless.core.network.TransportResponse> = response("{}", 204),
        me: String = ME_JSON,
    ) = AccountRig { request ->
        when (request.path) {
            REDEEM_URL -> redeem
            LINK_CODE_URL -> response("""{"code":"AB12CD","expiresAt":"2026-10-20T10:00:00Z"}""")
            UNLINK_URL -> response("", 204)
            ME_URL -> response(me)
            else -> response("{}")
        }
    }

    // MARK: redeeming

    @Test
    fun `a redemption code is sent with the bearer token and unlocks restricted content on the server's yes`() =
        runTest {
            val rig = server().storing()

            val result = rig.repository.redeemUnrestrictedCode("  CODE-1 ")

            assertEquals(Outcome.Success(Unit), result)
            val request = rig.transport.requests.first { it.path == REDEEM_URL }
            assertEquals("POST", request.method)
            assertEquals("Bearer access-1", request.headers["Authorization"])
            assertTrue(request.body!!.contains("\"token\":\"CODE-1\""))
            assertEquals(true, rig.sink.values.first())
            assertTrue(rig.transport.requests.any { it.path == ME_URL }, "the profile is read again")
        }

    @Test
    fun `a refused code says why and unlocks nothing`() =
        runTest {
            val rig = server(redeem = response("""{"error":"That code was already used."}""", 400)).storing()

            val result = rig.repository.redeemUnrestrictedCode("CODE-1")

            assertEquals(AppError.Http(400, "That code was already used."), (result as Outcome.Failure).error)
            assertTrue(rig.sink.values.isEmpty())
        }

    @Test
    fun `an empty code and a signed out reader never reach the network`() =
        runTest {
            val rig = server().storing()
            assertIs<AppError.InvalidInput>((rig.repository.redeemUnrestrictedCode("  ") as Outcome.Failure).error)

            val signedOut = server()
            signedOut.repository.restore()
            assertIs<AppError.InvalidInput>((signedOut.repository.redeemUnrestrictedCode("CODE") as Outcome.Failure).error)

            assertTrue(rig.transport.requests.isEmpty() && signedOut.transport.requests.isEmpty())
        }

    // MARK: Discord

    @Test
    fun `a link code is asked for with the bearer token and read`() =
        runTest {
            val rig = server().storing()

            val code = (rig.repository.requestDiscordLinkCode() as Outcome.Success).value

            assertEquals(DiscordLinkCode("AB12CD", "2026-10-20T10:00:00Z"), code)
            assertEquals(
                "Bearer access-1",
                rig.transport.requests
                    .single()
                    .headers["Authorization"],
            )
        }

    @Test
    fun `a link answer with no code is unreadable`() =
        runTest {
            val rig = AccountRig { response("""{"expiresAt":"x"}""") }.storing()

            assertIs<AppError.Parse>((rig.repository.requestDiscordLinkCode() as Outcome.Failure).error)
        }

    @Test
    fun `unlinking asks the server and reads the profile again`() =
        runTest {
            val rig = server().storing()

            val result = rig.repository.unlinkDiscord()

            assertEquals(Outcome.Success(Unit), result)
            assertEquals(listOf(UNLINK_URL, ME_URL), rig.transport.requests.map { it.path })
        }

    @Test
    fun `link and unlink need a signed in reader`() =
        runTest {
            val rig = server()
            rig.repository.restore()

            assertIs<AppError.InvalidInput>((rig.repository.requestDiscordLinkCode() as Outcome.Failure).error)
            assertIs<AppError.InvalidInput>((rig.repository.unlinkDiscord() as Outcome.Failure).error)
            assertTrue(rig.transport.requests.isEmpty())
        }

    // MARK: the gate the content rules read

    @Test
    fun `signed in follows the account`() =
        runTest {
            val rig = server().storing()
            assertTrue(rig.repository.signedIn.value)

            rig.repository.signOut()

            assertFalse(rig.repository.signedIn.value)
        }

    @Test
    fun `nobody signed in at start locks restricted content`() =
        runTest {
            val rig = server()

            rig.repository.restore()

            assertEquals(listOf(false), rig.sink.values)
            assertFalse(rig.repository.signedIn.value)
        }

    @Test
    fun `the profile decides what the device unlocks`() =
        runTest {
            val unlocked = server().storing()
            unlocked.repository.refreshProfile()
            assertEquals(listOf(true), unlocked.sink.values)

            val locked = server(me = """{"user":{"id":"u1","username":"ann","advancedContentUnlocked":false}}""").storing()
            locked.repository.refreshProfile()
            assertEquals(listOf(false), locked.sink.values)
        }

    @Test
    fun `signing out locks restricted content again`() =
        runTest {
            val rig = server().storing()

            rig.repository.signOut()

            assertEquals(false, rig.sink.values.last())
        }

    @Test
    fun `a failed unreachable network keeps what the device already unlocked`() =
        runTest {
            val rig = AccountRig { FakeHttpTransport.unreachable() }.storing()

            rig.repository.refreshProfile()

            assertTrue(rig.sink.values.isEmpty())
        }
}
