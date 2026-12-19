package moe.boundless.data.social

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.community.Bars
import moe.boundless.core.model.community.GuildSettingsDraft
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.RankDraft
import moe.boundless.core.model.community.TagStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuildsRepositoryTest {
    private fun repo(rig: Rig) = DefaultGuildsRepository(rig.http)

    @Test
    fun `discover sends only the filters that are set`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"items":[$CARD],"total":41,"more":true}""" }
            val page = (repo(rig).discover("night owls", JoinMode.Open, true, null, 20) as CommunityResult.Success).value
            assertEquals(41, page.total)
            assertEquals("night", page.items.single().slug)
            assertEquals("$BASE/guilds?query=night%20owls&mode=open&roleplay=1&offset=20", rig.last.url)
        }

    @Test
    fun `a private mode is never sent as a discover filter`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"items":[]}""" }
            repo(rig).discover(null, JoinMode.Closed, false, "en", 0)
            assertEquals("$BASE/guilds?language=en&offset=0", rig.last.url)
        }

    @Test
    fun `my guild is null when the reader has none`() =
        runTest {
            assertNull((repo(Rig { _, _ -> 200 to "null" }).mine() as CommunityResult.Success).value)
            assertNull((repo(Rig { _, _ -> 200 to """{"guild":null}""" }).mine() as CommunityResult.Success).value)
            val one = (repo(Rig { _, _ -> 200 to CARD }).mine() as CommunityResult.Success).value
            assertEquals("night", one?.card?.slug)
        }

    @Test
    fun `an unreadable guild is a failed call`() =
        runTest {
            val failure = assertIs<CommunityResult.Failure>(repo(Rig { _, _ -> 200 to """{"x":1}""" }).guild("night"))
            assertIs<CommunityError.Failed>(failure.error)
        }

    @Test
    fun `a full guild answers full on join`() =
        runTest {
            val rig = Rig { _, _ -> 409 to """{"error":"full"}""" }
            val failure = assertIs<CommunityResult.Failure>(repo(rig).join("night"))
            assertIs<CommunityError.Full>(failure.error)
            assertEquals("$BASE/guilds/night/join", rig.last.url)
        }

    @Test
    fun `apply carries the answer and decline the reason`() =
        runTest {
            val rig = Rig()
            val repo = repo(rig)
            repo.apply("night", "I read a lot")
            assertEquals("""{"answer":"I read a lot"}""", rig.last.body)
            repo.decline("night", "42", "full for now")
            assertEquals("$BASE/guilds/night/requests/42/decline", rig.last.url)
            assertEquals("""{"reason":"full for now"}""", rig.last.body)
            repo.approve("night", "42")
            repo.banRequester("night", "42")
            repo.withdraw("night")
            repo.leave("night")
            assertEquals(
                listOf(
                    "/guilds/night/apply",
                    "/guilds/night/requests/42/decline",
                    "/guilds/night/requests/42/approve",
                    "/guilds/night/requests/42/ban",
                    "/guilds/night/apply/withdraw",
                    "/guilds/night/leave",
                ),
                rig.transport.requests.map { it.url.removePrefix(BASE) },
            )
        }

    @Test
    fun `invites are created revoked and accepted`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"token":"abc","url":"https://boundless.moe/g/abc"}""" }
            val repo = repo(rig)
            val link = (repo.createInvite("night", InviteExpiry.Week, 5) as CommunityResult.Success).value
            assertEquals("abc", link.token)
            assertEquals("""{"expires":"7d","uses":5}""", rig.last.body)
            repo.revokeInvites("night")
            assertEquals("DELETE", rig.last.method)
            repo.acceptInvite("abc")
            assertEquals("$BASE/guild-invites/abc/accept", rig.last.url)
        }

    @Test
    fun `the request queue and the member list read their items`() =
        runTest {
            val rig =
                Rig { _, url ->
                    200 to
                        if ("requests" in url) {
                            """{"items":[{"id":"7","person":{"username":"bo","displayName":"Bo"},"answer":"hi","level":3,"chapters":50,"streakDays":4,"accountDays":90,"at":"2026-11-20T10:00:00Z"},{"id":"8"}]}"""
                        } else {
                            """{"items":[{"username":"bo","displayName":"Bo","rankName":"Scribe","position":3,"activeState":"active"}],"more":true}"""
                        }
                }
            val repo = repo(rig)
            val requests = (repo.requests("night", RequestStatus.Pending) as CommunityResult.Success).value
            assertEquals(listOf("7"), requests.map { it.id })
            assertEquals("$BASE/guilds/night/requests?status=pending", rig.last.url)
            val members = (repo.members("night", "b", 0) as CommunityResult.Success).value
            assertEquals("Scribe", members.items.single().rankName)
            assertTrue(members.more)
            assertEquals("$BASE/guilds/night/members?query=b&offset=0", rig.last.url)
        }

    @Test
    fun `member actions go to the member routes`() =
        runTest {
            val rig = Rig()
            val repo = repo(rig)
            repo.setMemberRank("night", "bo", "r2")
            assertEquals("$BASE/guilds/night/members/bo/rank", rig.last.url)
            assertEquals("""{"rankId":"r2"}""", rig.last.body)
            repo.removeMember("night", "bo")
            repo.banMember("night", "bo")
            repo.transfer("night", "bo")
            assertEquals(
                listOf("/guilds/night/members/bo/remove", "/guilds/night/members/bo/ban", "/guilds/night/transfer"),
                rig.transport.requests
                    .takeLast(3)
                    .map { it.url.removePrefix(BASE) },
            )
        }

    @Test
    fun `ranks are saved with their rights as words`() =
        runTest {
            val rig =
                Rig { _, _ ->
                    200 to
                        """{"ranks":[{"id":"r1","name":"Scribe","position":2,"color":"#112233","perms":["kick"],"members":3}]}"""
                }
            val saved =
                (
                    repo(rig).saveRanks("night", listOf(RankDraft(null, "Scribe", 2, null, setOf(Perm.Kick, Perm.Ban)))) as
                        CommunityResult.Success
                ).value
            assertEquals("r1", saved.single().id)
            assertEquals("PUT", rig.last.method)
            assertEquals(
                """{"ranks":[{"name":"Scribe","position":2,"color":null,"perms":["kick","ban"]}]}""",
                rig.last.body,
            )
        }

    @Test
    fun `settings and look are written as the contract names them`() =
        runTest {
            val rig = Rig()
            val repo = repo(rig)
            repo.saveSettings("night", GuildSettingsDraft(JoinMode.Request, "why?", Bars(30, null, null), true, true, "en", "Hi"))
            assertEquals(
                """{"mode":"request","question":"why?","bars":{"accountDays":30,"chapters":null,"streakDays":null},"roleplay":true,"listed":true,"language":"en","description":"Hi"}""",
                rig.last.body,
            )
            repo.saveLook("night", Look(LookPattern.Dots, "#111111", "#222222", LookFrame.Sheen, TagStyle.Outline))
            assertEquals("$BASE/guilds/night/look", rig.last.url)
            assertEquals("""{"pattern":"dots","c0":"#111111","c1":"#222222","frame":"sheen","tagStyle":"outline"}""", rig.last.body)
            repo.setGoal("night", 200)
            assertEquals("""{"target":200}""", rig.last.body)
        }
}
