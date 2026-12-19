package moe.boundless.data.social

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CommunityHttpTest {
    @Test
    fun `a signed out call fails as unauthorized without a request`() =
        runTest {
            val rig = Rig(token = null)
            val result = rig.http.get("/social/state")
            assertEquals(CommunityResult.Failure(CommunityError.Unauthorized()), result)
            assertTrue(rig.transport.requests.isEmpty())
        }

    @Test
    fun `an optional call goes without a token and a signed in one carries it`() =
        runTest {
            val out = Rig(token = null)
            out.http.get("/leaderboard", mode = Auth.Optional)
            assertEquals(null, out.last.headers["Authorization"])
            val signed = Rig()
            signed.http.get("/guilds")
            assertEquals("Bearer tok", signed.last.headers["Authorization"])
        }

    @Test
    fun `a body is sent as json to the contract path`() =
        runTest {
            val rig = Rig()
            rig.http.put("/guilds/x/goal", kotlinx.serialization.json.JsonObject(emptyMap()))
            assertEquals("PUT", rig.last.method)
            assertEquals("$BASE/guilds/x/goal", rig.last.url)
            assertEquals("application/json", rig.last.headers["Content-Type"])
        }

    @Test
    fun `a firewall page is blocked and not an answer`() =
        runTest {
            val rig = Rig { _, _ -> 403 to "<html>no</html>" }
            val failure = assertIs<CommunityResult.Failure>(rig.http.get("/guilds"))
            assertIs<AppError.Blocked>(assertIs<CommunityError.Failed>(failure.error).error)
        }

    @Test
    fun `a json refusal is read by its code even on a 429`() =
        runTest {
            val rig = Rig { _, _ -> 429 to """{"error":"limit","message":"3 pending"}""" }
            val failure = assertIs<CommunityResult.Failure>(rig.http.post("/guilds/x/apply"))
            assertEquals(CommunityError.Limit(null, "3 pending"), failure.error)
        }

    @Test
    fun `no answer at all is a failed call`() =
        runTest {
            val http = CommunityHttp({ "t" }, FakeHttpTransport { FakeHttpTransport.unreachable("offline") }, "UA")
            val failure = assertIs<CommunityResult.Failure>(http.get("/guilds"))
            assertEquals(CommunityError.Failed(AppError.Network("offline")), failure.error)
        }

    @Test
    fun `path pieces and query values are percent encoded`() {
        assertEquals("a%20b%2Fc%C3%A9", encode("a b/cé"))
        assertEquals("?q=a%26b&x=1", queryString(listOf("q" to "a&b", "skip" to null, "x" to "1")))
        assertEquals("", queryString(listOf("a" to null)))
    }
}
