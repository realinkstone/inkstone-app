package moe.boundless.data.social

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class BoardsRepositoryTest {
    private val row = """{"position":1,"name":"Ann","username":"ann","value":9,"valueLabel":"9"}"""

    @Test
    fun `the friends board sends its scope and needs the account`() =
        runTest {
            val rig =
                Rig { _, _ ->
                    200 to
                        """{"category":"chapters","period":{"key":"week"},"periods":[{"key":"week","label":"Week"}],"total":1,"entries":[$row],"me":$row}"""
                }
            val page =
                (
                    DefaultCommunityBoardsRepository(
                        rig.http,
                    ).readers(BoardScope.Friends, LeaderboardCategory.Chapters, "week", 0, 25) as CommunityResult.Success
                ).value
            assertEquals("week", page.periodKey)
            assertEquals(1, page.me?.position)
            assertEquals("$BASE/leaderboard?category=chapters&scope=friends&period=week&limit=25&offset=0", rig.last.url)
            val signedOut = Rig(token = null)
            val failure =
                DefaultCommunityBoardsRepository(
                    signedOut.http,
                ).readers(BoardScope.Friends, LeaderboardCategory.Chapters, null, 0, 25)
            assertIs<CommunityError.Unauthorized>((failure as CommunityResult.Failure).error)
        }

    @Test
    fun `the global board reads signed out and a streak board sends no window`() =
        runTest {
            val rig = Rig(token = null) { _, _ -> 200 to """{"category":"streak","entries":[$row]}""" }
            val repo = DefaultCommunityBoardsRepository(rig.http)
            val page = (repo.readers(BoardScope.Global, LeaderboardCategory.Streak, "week", 5, 500) as CommunityResult.Success).value
            assertEquals(1, page.entries.size)
            assertEquals("$BASE/leaderboard?category=streak&scope=global&limit=100&offset=5", rig.last.url)
        }

    @Test
    fun `the guild board reads a season and its times`() =
        runTest {
            val rig =
                Rig { _, _ ->
                    200 to
                        """{"season":"2026-11","startsAt":"2026-11-01T00:00:00Z","endsAt":"2026-12-01T00:00:00Z","total":2,
                        "entries":[{"position":1,"name":"Night","slug":"night","value":9,"valueLabel":"9 pts","medal":"gold"}],"me":null}"""
                }
            val page = (DefaultCommunityBoardsRepository(rig.http).guilds("2026-11") as CommunityResult.Success).value
            assertEquals("2026-11", page.season)
            assertEquals(1_796_083_200_000, page.endsAtMillis)
            assertEquals("night", page.entries.single().slug)
            assertNull(page.me)
            assertEquals("$BASE/guilds/board?season=2026-11", rig.last.url)
        }

    @Test
    fun `no last season is null and a season is read`() =
        runTest {
            assertNull((DefaultCommunityBoardsRepository(Rig { _, _ -> 200 to "null" }.http).lastSeason() as CommunityResult.Success).value)
            val rig = Rig { _, _ -> 200 to """{"season":"2026-10","winners":[$CARD],"mine":null}""" }
            val season = (DefaultCommunityBoardsRepository(rig.http).lastSeason() as CommunityResult.Success).value
            assertEquals("2026-10", season?.season)
            assertEquals("$BASE/guilds/season/last", rig.last.url)
        }
}
