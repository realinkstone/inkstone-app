package moe.boundless.data.social

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.community.NudgesFrom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FriendsRepositoryTest {
    private fun repo(rig: Rig) = DefaultFriendsRepository(rig.http)

    @Test
    fun `the state lists requests nudges and counts`() =
        runTest {
            val rig =
                Rig { _, _ ->
                    200 to
                        """{"incoming":[{"username":"bo","displayName":"Bo","at":"2026-11-20T10:00:00Z"}],"outgoing":[],
                        "counts":{"likes":1,"friends":2,"viewsTotal":3},
                        "nudges":{"incoming":[{"person":{"username":"cy","displayName":"Cy"},"at":1796083200}]}}"""
                }
            val state = assertIs<CommunityResult.Success<*>>(repo(rig).state()).value as moe.boundless.core.model.community.FriendsState
            assertEquals(
                "bo",
                state.incoming
                    .single()
                    .person.username,
            )
            assertEquals(2, state.counts.friends)
            assertEquals(
                "cy",
                state.nudges
                    .single()
                    .person.username,
            )
            assertEquals("$BASE/social/state", rig.last.url)
        }

    @Test
    fun `a friend row keeps only what the friend shares`() =
        runTest {
            val rig =
                Rig { _, _ ->
                    200 to
                        """{"items":[{"username":"bo","displayName":"Bo","readingNow":{"title":"Solo","chapter":12},"streak":5,"lastActive":null},
                        {"username":"cy","readingNow":null}],"total":30,"more":true}"""
                }
            val page = (repo(rig).friends(12) as CommunityResult.Success).value
            assertEquals("Solo", page.items[0].readingNow?.title)
            assertEquals("12", page.items[0].readingNow?.chapter)
            assertEquals(null, page.items[1].readingNow)
            assertTrue(page.more)
            assertEquals("$BASE/social/friends?offset=12", rig.last.url)
        }

    @Test
    fun `another readers hidden list says hidden`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"items":[],"total":0,"more":false,"hidden":true}""" }
            val page = (repo(rig).friendsOf("a b", 0) as CommunityResult.Success).value
            assertTrue(page.hidden)
            assertEquals("$BASE/social/friends/a%20b?offset=0", rig.last.url)
        }

    @Test
    fun `requests go to the contract routes with the username`() =
        runTest {
            val rig = Rig()
            val repo = repo(rig)
            repo.sendRequest("bo")
            assertEquals("$BASE/social/requests", rig.last.url)
            assertEquals("""{"username":"bo"}""", rig.last.body)
            repo.respond("bo", true)
            assertEquals("$BASE/social/requests/respond", rig.last.url)
            assertEquals("""{"username":"bo","accept":true}""", rig.last.body)
            repo.cancelRequest("bo")
            repo.declineAll()
            repo.removeFriend("bo")
            repo.block("bo")
            repo.unblock("bo")
            repo.nudge("bo")
            assertEquals(
                listOf(
                    "/social/requests",
                    "/social/requests/respond",
                    "/social/requests/cancel",
                    "/social/requests/decline-all",
                    "/social/friends/remove",
                    "/social/blocks",
                    "/social/blocks/remove",
                    "/social/nudge",
                ),
                rig.transport.requests.map { it.url.removePrefix(BASE) },
            )
        }

    @Test
    fun `a refused request says not accepting`() =
        runTest {
            val rig = Rig { _, _ -> 403 to """{"error":"not_accepting","message":"no"}""" }
            val failure = assertIs<CommunityResult.Failure>(repo(rig).sendRequest("bo"))
            assertIs<CommunityError.NotAccepting>(failure.error)
        }

    @Test
    fun `settings are read and saved with the new fields`() =
        runTest {
            val rig =
                Rig { method, _ ->
                    200 to
                        if (method == "GET") {
                            """{"requestsFrom":"everyone","shareReading":false,"shareStreak":true,"shareLastActive":true,
                            "showInFriendsReading":true,"nudgesFrom":"nobody"}"""
                        } else {
                            "{}"
                        }
                }
            val repo = repo(rig)
            val settings = (repo.settings() as CommunityResult.Success).value
            assertEquals(false, settings.shareReading)
            assertEquals(NudgesFrom.Nobody, settings.nudgesFrom)
            val saved = (repo.saveSettings(settings.copy(shareStreak = false)) as CommunityResult.Success).value
            assertEquals(false, saved.shareStreak)
            assertEquals("PUT", rig.last.method)
            assertTrue(rig.last.body!!.contains(""""nudgesFrom":"nobody""""))
            assertTrue(rig.last.body!!.contains(""""requestsFrom":"everyone""""))
        }

    @Test
    fun `friends reading a title come from the catalog key`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"friends":[{"username":"bo","displayName":"Bo","chapter":"4"}],"total":3}""" }
            val readers = (repo(rig).reading("mgd:one piece") as CommunityResult.Success).value
            assertEquals(3, readers.total)
            assertEquals("4", readers.friends.single().chapter)
            assertEquals("$BASE/social/reading?title=mgd%3Aone%20piece", rig.last.url)
        }
}
