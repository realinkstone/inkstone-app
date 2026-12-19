package moe.boundless.data.account.leaderboard

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LeaderboardParseTest {
    private fun root(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `a board is read as the server sent it`() {
        val page =
            parseLeaderboard(
                root(
                    """{"category":"time","period":{"key":"week","label":"Last 7 days"},
                    "periods":[{"key":"day","label":"Today"},{"key":"week","label":"Last 7 days"},{"nokey":1}],"total":40,
                    "entries":[{"position":1,"name":"Ann","username":"ann","avatarUrl":"https://x/a.png","accent":"#ff6b1a","value":7200000,
                      "valueLabel":"2h","unit":"ms","secondary":"x","badge":{"name":"Regular","color":"#fff"}},
                      {"position":2,"name":"","value":1},{"name":"No position","value":1},{"position":3,"name":"Bo","value":5}],
                    "me":{"position":9,"name":"Me","value":3,"valueLabel":"3"}}""",
                ),
                LeaderboardCategory.Discord,
            )!!

        assertEquals(LeaderboardCategory.Time, page.category)
        assertEquals("week", page.periodKey)
        assertEquals(listOf("day", "week"), page.periods.map { it.key })
        assertEquals(40, page.total)
        assertEquals(listOf(1, 3), page.entries.map { it.position })
        assertEquals("2h", page.entries[0].valueLabel)
        assertEquals("Regular", page.entries[0].badgeName)
        assertNull(page.entries[1].username)
        assertEquals(9, assertNotNull(page.me).position)
    }

    @Test
    fun `a streak board has no windows and an answer without entries is no answer`() {
        val streak =
            parseLeaderboard(
                root("""{"category":"streak","periods":[{"key":"day","label":"Today"}],"entries":[]}"""),
                LeaderboardCategory.Streak,
            )!!
        assertEquals(emptyList(), streak.periods)
        assertNull(parseLeaderboard(root("""{"error":"x"}"""), LeaderboardCategory.Discord))
    }
}
