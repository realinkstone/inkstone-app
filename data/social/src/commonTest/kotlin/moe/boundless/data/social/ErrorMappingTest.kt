package moe.boundless.data.social

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.model.community.BarKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ErrorMappingTest {
    private fun map(
        status: Int,
        body: String,
    ) = communityError(status, Json.parseToJsonElement(body) as JsonObject)

    @Test
    fun `a cooldown carries the time it ends`() {
        val error = map(403, """{"error":"cooldown","message":"wait","cooldownUntil":"2026-12-01T00:00:00Z"}""")
        assertEquals(CommunityError.Cooldown(1_796_083_200_000, "wait"), error)
        assertEquals("cooldown", error.code)
    }

    @Test
    fun `bars not met list each check`() {
        val error =
            map(
                403,
                """{"error":"bars_not_met","barChecks":[{"kind":"chapters","need":50,"have":20,"met":false},{"kind":"bogus","need":1}]}""",
            )
        val checks = assertIs<CommunityError.BarsNotMet>(error).checks
        assertEquals(1, checks.size)
        assertEquals(BarKind.Chapters, checks[0].kind)
        assertEquals(20, checks[0].have)
    }

    @Test
    fun `a filtered answer names the field`() {
        assertEquals(CommunityError.Filtered("answer", ""), map(422, """{"error":"filtered","field":"answer"}"""))
    }

    @Test
    fun `each plain code maps to its own type`() {
        assertIs<CommunityError.Banned>(map(403, """{"error":"banned"}"""))
        assertIs<CommunityError.Full>(map(409, """{"error":"full"}"""))
        assertIs<CommunityError.Pending>(map(409, """{"error":"pending"}"""))
        assertIs<CommunityError.Leader>(map(409, """{"error":"leader"}"""))
        assertIs<CommunityError.Limit>(map(429, """{"error":"limit"}"""))
        assertIs<CommunityError.NotFound>(map(404, """{"error":"not_found"}"""))
        assertIs<CommunityError.Forbidden>(map(403, """{"error":"forbidden"}"""))
        assertIs<CommunityError.Unauthorized>(map(401, """{"error":"unauthorized"}"""))
        assertIs<CommunityError.RankLimit>(map(422, """{"error":"rank_limit"}"""))
        assertIs<CommunityError.NotAccepting>(map(403, """{"error":"not_accepting"}"""))
        assertIs<CommunityError.NudgeToday>(map(429, """{"error":"nudge_today"}"""))
        assertIs<CommunityError.Invalid>(map(422, """{"error":"invalid"}"""))
    }

    @Test
    fun `an unknown code on 401 403 and 404 still follows the status`() {
        assertIs<CommunityError.Unauthorized>(map(401, """{"error":"token_expired"}"""))
        assertIs<CommunityError.Forbidden>(map(403, """{"error":"odd"}"""))
        assertIs<CommunityError.NotFound>(map(404, """{"error":"odd"}"""))
    }

    @Test
    fun `an unknown code is kept and a missing code follows the status`() {
        assertEquals(CommunityError.Other("odd", 418, "m"), map(418, """{"error":"odd","message":"m"}"""))
        assertIs<CommunityError.Unauthorized>(map(401, """{"message":"x"}"""))
        assertIs<CommunityError.Limit>(map(429, """{"message":"x"}"""))
        assertTrue(map(500, """{"message":"boom"}""") is CommunityError.Failed)
        assertEquals("boom", map(500, """{"message":"boom"}""").message)
        assertIs<AppError.Http>((map(500, "{}") as CommunityError.Failed).error)
    }
}
