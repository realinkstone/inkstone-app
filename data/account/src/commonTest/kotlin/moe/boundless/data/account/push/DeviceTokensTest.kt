package moe.boundless.data.account.push

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.push.DevicePlatform
import moe.boundless.data.account.AccountRig
import moe.boundless.data.account.SessionStore
import moe.boundless.data.account.response
import moe.boundless.data.account.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DeviceTokensTest {
    private suspend fun signedIn(status: Int = 201): Pair<AccountRig, DeviceTokens> {
        val rig = AccountRig { response("", status) }
        SessionStore(rig.secrets).write(session())
        rig.repository.restore()
        return rig to DefaultDeviceTokens(rig.repository, rig.transport, "Test/1.0", rig.clock)
    }

    @Test
    fun `a token is upserted on its own value with the platform in lowercase`() =
        runTest {
            val (rig, tokens) = signedIn()

            val result = tokens.register("tok-1", DevicePlatform.Ios)

            assertIs<Outcome.Success<Unit>>(result)
            val request = rig.transport.requests.single()
            assertEquals("POST", request.method)
            assertTrue(request.url.endsWith("device_tokens?on_conflict=token"))
            assertTrue(request.body!!.contains("\"token\":\"tok-1\""))
            assertTrue(request.body!!.contains("\"user_id\":\"u1\""))
            assertTrue(request.body!!.contains("\"platform\":\"ios\""))
            assertEquals("resolution=merge-duplicates,return=minimal", request.headers["Prefer"])
        }

    @Test
    fun `removing deletes the row of that token only`() =
        runTest {
            val (rig, tokens) = signedIn(204)

            tokens.remove("a b+c")

            val request = rig.transport.requests.single()
            assertEquals("DELETE", request.method)
            assertTrue(request.url.contains("device_tokens?token=eq.a%20b%2Bc"), request.url)
        }

    @Test
    fun `nobody signed in means nothing is sent and nothing fails`() =
        runTest {
            val rig = AccountRig { response("", 201) }
            rig.repository.restore()
            val tokens = DefaultDeviceTokens(rig.repository, rig.transport, "Test/1.0", rig.clock)

            assertIs<Outcome.Success<Unit>>(tokens.register("tok", DevicePlatform.Android))
            assertIs<Outcome.Success<Unit>>(tokens.remove("tok"))
            assertTrue(rig.transport.requests.isEmpty())
        }

    @Test
    fun `a refusal comes back as a failure`() =
        runTest {
            val (_, tokens) = signedIn(403)

            assertIs<Outcome.Failure>(tokens.register("tok", DevicePlatform.Android))
        }
}
