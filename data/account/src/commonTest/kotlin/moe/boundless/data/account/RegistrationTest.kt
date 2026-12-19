package moe.boundless.data.account

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val REGISTER_URL = "$ACCOUNT_API/register"
private const val PROFILE_URL = "$ACCOUNT_API/me/profile"

class RegistrationTest {
    private val input =
        RegisterInput(" ann@example.com ", " ann ", "pw-secret", "pw-secret", "captcha-1", notifyReleases = true, notifyMarketing = false)

    private suspend fun AccountRig.storing(): AccountRig {
        SessionStore(secrets).write(session())
        repository.restore()
        return this
    }

    private fun server(
        register: Outcome<moe.boundless.core.network.TransportResponse> = response("""{"pendingEmail":"ann@example.com"}"""),
        delete: Outcome<moe.boundless.core.network.TransportResponse> = response("", 204),
    ) = AccountRig { request ->
        when {
            request.path == REGISTER_URL -> register
            request.path == ME_URL && request.method == "DELETE" -> delete
            request.path == ME_URL -> response(ME_JSON)
            request.path == PROFILE_URL -> response("", 204)
            request.path == "$ACCOUNT_API/me/avatar" || request.path == "$ACCOUNT_API/me/banner" -> response("""{"url":"u"}""")
            request.path == TOKEN_URL -> response(grantJson())
            else -> response("{}")
        }
    }

    @Test
    fun `a sign up sends the typed form and the check trimmed and waits for the email when the site asks`() =
        runTest {
            val rig = server()
            rig.repository.restore()

            val result = rig.repository.register(input)

            assertEquals(Outcome.Success(RegisterResult.PendingEmail("ann@example.com")), result)
            val sent = rig.transport.requests.single { it.path == REGISTER_URL }
            assertEquals("POST", sent.method)
            for (part in listOf(
                "\"email\":\"ann@example.com\"",
                "\"username\":\"ann\"",
                "\"captchaToken\":\"captcha-1\"",
                "\"notifyReleases\":true",
            )) {
                assertTrue(sent.body!!.contains(part), part)
            }
            assertEquals(false, rig.repository.signedIn.value, "nothing is signed in before the address is confirmed")
        }

    @Test
    fun `a sign up that comes back with a session signs this device in`() =
        runTest {
            val rig = server(register = response("""{"session":{"access_token":"a","refresh_token":"r"}}"""))
            rig.repository.restore()

            val result = rig.repository.register(input)

            assertEquals(Outcome.Success(RegisterResult.SignedIn), result)
            assertEquals(true, rig.repository.signedIn.value)
        }

    @Test
    fun `a form that does not pass comes back with a message for each field and creates nothing`() =
        runTest {
            val rig =
                server(
                    register =
                        response(
                            """{"errors":{"username":"That username is taken.","passwordConfirm":"Passwords do not match.","form":"Check failed."}}""",
                            409,
                        ),
                )
            rig.repository.restore()

            val result = (rig.repository.register(input) as Outcome.Success).value

            val invalid = assertIs<RegisterResult.Invalid>(result)
            assertEquals("That username is taken.", invalid.errors.username)
            assertEquals("Passwords do not match.", invalid.errors.passwordConfirm)
            assertEquals("Check failed.", invalid.errors.form)
            assertEquals(null, invalid.errors.email)
            assertEquals(false, rig.repository.signedIn.value)
        }

    @Test
    fun `a refusal that names no field is the server's own words and an empty form never reaches the network`() =
        runTest {
            val rig = server(register = response("""{"error":"Sign ups are closed."}""", 403))
            rig.repository.restore()

            val refused = rig.repository.register(input) as Outcome.Failure
            assertEquals(AppError.Http(403, "Sign ups are closed."), refused.error)

            val empty = rig.repository.register(input.copy(email = " ", password = "")) as Outcome.Failure
            assertIs<AppError.InvalidInput>(empty.error)
            assertEquals(1, rig.transport.requests.count { it.path == REGISTER_URL })
        }

    @Test
    fun `deleting the account sends the password with the bearer token and signs out here on the server's yes`() =
        runTest {
            val rig = server().storing()

            val result = rig.repository.deleteAccount("pw-secret")

            assertEquals(Outcome.Success(Unit), result)
            val sent = rig.transport.requests.single { it.method == "DELETE" }
            assertEquals(ME_URL, sent.path)
            assertEquals("Bearer access-1", sent.headers["Authorization"])
            assertTrue(sent.body!!.contains("\"password\":\"pw-secret\""))
            assertEquals(false, rig.repository.signedIn.value)
            assertEquals(false, rig.sink.values.last())
        }

    @Test
    fun `a wrong password keeps the reader signed in and says why`() =
        runTest {
            val rig = server(delete = response("""{"error":"That password is not right."}""", 400)).storing()

            val result = rig.repository.deleteAccount("nope") as Outcome.Failure

            assertEquals(AppError.Http(400, "That password is not right."), result.error)
            assertEquals(true, rig.repository.signedIn.value)
            assertIs<AppError.InvalidInput>((rig.repository.deleteAccount("") as Outcome.Failure).error)
        }

    @Test
    fun `saving the profile sends only the fields that changed and loads the profile again`() =
        runTest {
            val rig = server().storing()

            val result = rig.repository.updateProfile(ProfileChanges(displayName = "Ann B", bio = null, accent = "violet"))

            assertEquals(Outcome.Success(Unit), result)
            val sent = rig.transport.requests.single { it.path == PROFILE_URL }
            assertEquals("POST", sent.method)
            assertTrue(sent.body!!.contains("\"displayName\":\"Ann B\"") && sent.body!!.contains("\"accent\":\"violet\""))
            assertTrue(!sent.body!!.contains("bio"), "a field left alone is not sent")
            assertTrue(rig.transport.requests.any { it.path == ME_URL && it.method == "GET" })
        }

    @Test
    fun `a picture goes up as raw bytes with its type and a removal is a delete and the profile is read again`() =
        runTest {
            val rig = server().storing()

            val put = rig.repository.setProfileImage(ProfileImageKind.Avatar, byteArrayOf(1, 2, 3), "image/jpeg")
            val gone = rig.repository.removeProfileImage(ProfileImageKind.Banner)

            assertEquals(Outcome.Success(Unit), put)
            assertEquals(Outcome.Success(Unit), gone)
            val up = rig.transport.requests.single { it.path == "$ACCOUNT_API/me/avatar" }
            assertEquals("POST", up.method)
            assertEquals("image/jpeg", up.headers["Content-Type"])
            assertTrue(up.bodyBytes!!.contentEquals(byteArrayOf(1, 2, 3)))
            assertEquals(null, up.body)
            assertEquals(
                "DELETE",
                rig.transport.requests
                    .single { it.path == "$ACCOUNT_API/me/banner" }
                    .method,
            )
            assertTrue(rig.transport.requests.count { it.path == ME_URL && it.method == "GET" } >= 2)
        }
}
