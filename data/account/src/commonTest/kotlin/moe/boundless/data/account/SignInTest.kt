package moe.boundless.data.account

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SignInTest {
    private fun rig(
        grant: String = grantJson(),
        status: Int = 200,
    ) = AccountRig { request ->
        when (request.path) {
            TOKEN_URL -> response(grant, status)
            RESOLVE_URL -> response("""{"email":"ann@example.com"}""")
            else -> response("{}")
        }
    }

    @Test
    fun `an email signs in with the password grant the publishable key and the captcha token`() =
        runTest {
            val rig = rig()

            val result = rig.repository.signIn("  Ann@Example.com ", "pw", "captcha-1")

            assertEquals(Outcome.Success(Unit), result)
            val request = rig.transport.requests.single()
            assertEquals("POST", request.method)
            assertEquals("password", request.grant)
            assertEquals(SUPABASE_PUBLISHABLE_KEY, request.headers["apikey"])
            assertTrue(request.body!!.contains("\"email\":\"ann@example.com\""))
            assertTrue(request.body!!.contains("\"password\":\"pw\""))
            assertTrue(request.body!!.contains("\"gotrue_meta_security\":{\"captcha_token\":\"captcha-1\"}"))
            val state = rig.repository.state.value
            assertIs<AccountState.SignedIn>(state)
            assertEquals("ann@example.com", state.session.email)
            assertEquals(NOW_SECONDS + 3_600, state.session.expiresAtEpochSeconds)
            assertTrue(SESSION_KEY in rig.secrets.values)
        }

    @Test
    fun `a blank captcha token leaves the security field out`() =
        runTest {
            val rig = rig()

            rig.repository.signIn("ann@example.com", "pw", " ")

            assertTrue(
                !rig.transport.requests
                    .single()
                    .body!!
                    .contains("gotrue_meta_security"),
            )
        }

    @Test
    fun `a username is resolved to its email before the grant`() =
        runTest {
            val rig = rig()

            rig.repository.signIn("Ann", "pw", "c")

            assertEquals(listOf(RESOLVE_URL, TOKEN_URL), rig.transport.requests.map { it.path })
            assertTrue(
                rig.transport.requests[0]
                    .body!!
                    .contains("\"identifier\":\"ann\""),
            )
            assertTrue(
                rig.transport.requests[1]
                    .body!!
                    .contains("\"email\":\"ann@example.com\""),
            )
        }

    @Test
    fun `a refusal shows the server's own words and signs nobody in`() =
        runTest {
            val rig = rig(grant = """{"code":400,"error_code":"invalid_credentials","msg":"Invalid login credentials"}""", status = 400)

            val result = rig.repository.signIn("ann@example.com", "wrong", "c")

            val error = (result as Outcome.Failure).error
            assertEquals(AppError.Http(400, "Invalid login credentials"), error)
            assertTrue(rig.repository.state.value !is AccountState.SignedIn)
            assertTrue(rig.secrets.values.isEmpty())
        }

    @Test
    fun `a failed captcha is reported as the server words it`() =
        runTest {
            val rig =
                rig(grant = """{"code":400,"error_code":"captcha_failed","msg":"captcha verification process failed"}""", status = 400)

            val error = (rig.repository.signIn("ann@example.com", "pw", "bad") as Outcome.Failure).error

            assertEquals("captcha verification process failed", error.message)
        }

    @Test
    fun `empty fields never reach the network`() =
        runTest {
            val rig = rig()

            assertIs<AppError.InvalidInput>((rig.repository.signIn(" ", "pw", "c") as Outcome.Failure).error)
            assertIs<AppError.InvalidInput>((rig.repository.signIn("ann@example.com", "", "c") as Outcome.Failure).error)
            assertTrue(rig.transport.requests.isEmpty())
        }

    @Test
    fun `an unknown username stops before any grant`() =
        runTest {
            val rig = AccountRig { response("""{"error":"No account uses that username."}""", status = 404) }

            val error = (rig.repository.signIn("nobody", "pw", "c") as Outcome.Failure).error

            assertEquals(AppError.Http(404, "No account uses that username."), error)
            assertEquals(1, rig.transport.requests.size)
        }

    @Test
    fun `an anonymous session is not an account and is signed out at once`() =
        runTest {
            val rig = rig(grant = grantJson(email = null, anonymous = true))

            val result = rig.repository.signIn("ann@example.com", "pw", "c")

            assertIs<AppError.InvalidInput>((result as Outcome.Failure).error)
            assertTrue(rig.secrets.values.isEmpty())
            assertEquals(
                LOGOUT_URL,
                rig.transport.requests
                    .last()
                    .url,
            )
        }

    @Test
    fun `a session the keychain will not keep is not a sign in`() =
        runTest {
            val rig = rig()
            rig.secrets.failWrites = true

            val result = rig.repository.signIn("ann@example.com", "pw", "c")

            assertIs<AppError.Storage>((result as Outcome.Failure).error)
            assertTrue(rig.repository.state.value !is AccountState.SignedIn)
            assertEquals(
                LOGOUT_URL,
                rig.transport.requests
                    .last()
                    .url,
            )
        }

    @Test
    fun `an answer that is a firewall page is reported as blocked`() =
        runTest {
            val rig = rig(grant = "<html>Unauthorized Access</html>", status = 200)

            val error = (rig.repository.signIn("ann@example.com", "pw", "c") as Outcome.Failure).error

            assertIs<AppError.Blocked>(error)
        }

    @Test
    fun `no answer at all is a network failure`() =
        runTest {
            val rig =
                AccountRig {
                    moe.boundless.core.testing.FakeHttpTransport
                        .unreachable("offline")
                }

            val error = (rig.repository.signIn("ann@example.com", "pw", "c") as Outcome.Failure).error

            assertEquals(AppError.Network("offline"), error)
        }

    @Test
    fun `tokens never reach a log line`() {
        val text = session().toString()

        assertTrue("access-1" !in text && "refresh-1" !in text)
    }
}
