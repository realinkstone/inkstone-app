package moe.boundless.data.account

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SessionLifecycleTest {
    private suspend fun AccountRig.storing(session: AccountSession): AccountRig {
        SessionStore(secrets).write(session)
        repository.restore()
        return this
    }

    private fun refreshing(grant: String = grantJson(access = "access-2", refresh = "refresh-2")) =
        AccountRig { request ->
            when {
                request.grant == "refresh_token" -> response(grant)
                request.url == LOGOUT_URL -> response("", status = 204)
                request.path == ME_URL -> response(ME_JSON)
                else -> response("{}")
            }
        }

    @Test
    fun `a stored real session is restored and an anonymous or damaged one is not`() =
        runTest {
            val signedIn = refreshing().storing(session())
            assertIs<AccountState.SignedIn>(signedIn.repository.state.value)

            val anonymous = refreshing().storing(session(anonymous = true))
            assertEquals(AccountState.SignedOut, anonymous.repository.state.value)

            val damaged = refreshing()
            damaged.secrets.values[SESSION_KEY] = "{not json"
            damaged.repository.restore()
            assertEquals(AccountState.SignedOut, damaged.repository.state.value)

            val empty = refreshing()
            empty.repository.restore()
            assertEquals(AccountState.SignedOut, empty.repository.state.value)
        }

    @Test
    fun `restore reads the store once`() =
        runTest {
            val rig = refreshing().storing(session())
            rig.secrets.values.clear()

            rig.repository.restore()

            assertIs<AccountState.SignedIn>(rig.repository.state.value)
        }

    @Test
    fun `a token with time left is used as it is`() =
        runTest {
            val rig = refreshing().storing(session())

            assertEquals("access-1", rig.repository.accessToken())
            assertTrue(rig.transport.requests.isEmpty())
        }

    @Test
    fun `a token about to end is refreshed first and the new session is kept`() =
        runTest {
            val rig = refreshing().storing(session(expiresAt = NOW_SECONDS + 30))

            assertEquals("access-2", rig.repository.accessToken())

            val request = rig.transport.requests.single()
            assertEquals("refresh_token", request.grant)
            assertTrue(request.body!!.contains("\"refresh_token\":\"refresh-1\""))
            val stored = SessionStore(rig.secrets).read()
            assertEquals("refresh-2", stored?.refreshToken)
            assertEquals("ann@example.com", stored?.email)
        }

    @Test
    fun `two callers at once refresh only once`() =
        runTest {
            val rig = refreshing().storing(session(expiresAt = NOW_SECONDS + 10))

            val tokens = List(4) { async { rig.repository.accessToken() } }.awaitAll()

            assertEquals(List(4) { "access-2" }, tokens)
            assertEquals(1, rig.transport.requests.count { it.grant == "refresh_token" })
        }

    @Test
    fun `a refresh token the server refuses ends the session`() =
        runTest {
            val rig =
                AccountRig { response("""{"code":400,"error_code":"refresh_token_not_found","msg":"Invalid Refresh Token"}""", 400) }
                    .storing(session(expiresAt = NOW_SECONDS + 5))

            assertNull(rig.repository.accessToken())

            assertEquals(AccountState.SignedOut, rig.repository.state.value)
            assertTrue(rig.secrets.values.isEmpty())
        }

    @Test
    fun `no signal keeps the session and the token that still works`() =
        runTest {
            val rig = AccountRig { FakeHttpTransport.unreachable("offline") }.storing(session(expiresAt = NOW_SECONDS + 30))

            assertEquals("access-1", rig.repository.accessToken())
            assertIs<AccountState.SignedIn>(rig.repository.state.value)

            rig.clock.advance(60.seconds)

            assertNull(rig.repository.accessToken())
            assertIs<AccountState.SignedIn>(rig.repository.state.value)
            assertTrue(SESSION_KEY in rig.secrets.values)
        }

    @Test
    fun `a server error on refresh keeps the session`() =
        runTest {
            val rig = AccountRig { response("""{"msg":"down"}""", 503) }.storing(session(expiresAt = NOW_SECONDS + 5))

            rig.repository.accessToken()

            assertIs<AccountState.SignedIn>(rig.repository.state.value)
        }

    @Test
    fun `nobody signed in has no token`() =
        runTest {
            val rig = refreshing()
            rig.repository.restore()

            assertNull(rig.repository.accessToken())
        }

    @Test
    fun `sign out clears the session first and tells the server after`() =
        runTest {
            val rig = refreshing().storing(session())

            rig.repository.signOut()

            assertEquals(AccountState.SignedOut, rig.repository.state.value)
            assertTrue(rig.secrets.values.isEmpty())
            val request = rig.transport.requests.single()
            assertEquals(LOGOUT_URL, request.url)
            assertEquals("Bearer access-1", request.headers["Authorization"])
        }

    @Test
    fun `sign out works with no signal at all`() =
        runTest {
            val rig = AccountRig { FakeHttpTransport.unreachable() }.storing(session())

            rig.repository.signOut()

            assertEquals(AccountState.SignedOut, rig.repository.state.value)
            assertTrue(rig.secrets.values.isEmpty())
        }

    @Test
    fun `the profile is read with the bearer token and lands in the state`() =
        runTest {
            val rig = refreshing().storing(session())

            val profile = (rig.repository.refreshProfile() as Outcome.Success).value

            val request = rig.transport.requests.single()
            assertEquals("Bearer access-1", request.headers["Authorization"])
            assertEquals("ann", profile.username)
            assertEquals("Ann", profile.displayName)
            assertEquals(AccountRole("creator", "Creator", "Makes things"), profile.role)
            assertEquals(listOf("early"), profile.tags.map { it.key })
            assertEquals("Supporter", profile.patreonLabel)
            assertTrue(profile.advancedContentUnlocked && profile.verified && profile.discordLinked)
            assertTrue(profile.canAnimate, "the server says this account may attach a GIF")
            assertEquals(AccountRank(7, 420, 25.5, "Regular"), profile.rank)
            assertEquals(profile, (rig.repository.state.value as AccountState.SignedIn).profile)
        }

    @Test
    fun `a profile with little in it still reads`() =
        runTest {
            val rig = AccountRig { response("""{"user":{"id":"u1","username":"ann"}}""") }.storing(session())

            val profile = (rig.repository.refreshProfile() as Outcome.Success).value

            assertEquals("ann", profile.displayName)
            assertNull(profile.role)
            assertNull(profile.rank)
            assertEquals(emptyList(), profile.tags)
            assertTrue(!profile.advancedContentUnlocked && !profile.discordLinked && !profile.canAnimate)
        }

    @Test
    fun `a failed profile leaves the reader signed in`() =
        runTest {
            val rig = AccountRig { response("<html>blocked</html>", 403) }.storing(session())

            val result = rig.repository.refreshProfile()

            assertIs<AppError.Blocked>((result as Outcome.Failure).error)
            val state = rig.repository.state.value
            assertIs<AccountState.SignedIn>(state)
            assertNull(state.profile)
        }

    @Test
    fun `a profile asked for while signed out is refused without a request`() =
        runTest {
            val rig = refreshing()
            rig.repository.restore()

            assertIs<AppError.InvalidInput>((rig.repository.refreshProfile() as Outcome.Failure).error)
            assertTrue(rig.transport.requests.isEmpty())
        }
}
