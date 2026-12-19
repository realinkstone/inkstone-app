package moe.boundless.data.social

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.ShareSkipReason
import moe.boundless.core.model.community.SharesFrom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharesRepositoryTest {
    private fun repo(rig: Rig) = DefaultSharesRepository(rig.http)

    private val draft =
        ShareDraft(SeriesRef("s1", "m1"), "Src", "Solo", "https://c.example/a.jpg", "A hunter.", true, ContentRating.Mature, 12)

    private val shareJson =
        """{"id":"abc","from":{"username":"bo","displayName":"Bo"},"to":{"username":"ann","displayName":"Ann"},
        "sourceId":"s1","mangaId":"m1","sourceName":"Src","title":"Solo","cover":"https://c.example/a.jpg","synopsis":"A hunter.",
        "kind":"novel","rating":"mature","chapterCount":12,"line":"cozy","createdAt":1796083200000,"expiresAt":1796688000000,"openedAt":null}"""

    @Test
    fun `send posts the trimmed draft and reads who was skipped`() =
        runTest {
            val rig =
                Rig { _, _ ->
                    200 to
                        """{"sent":["bo"],"skipped":[{"username":"cy","reason":"not_accepting"},{"username":"di","reason":"weird"}]}"""
                }
            val long = draft.copy(title = "t".repeat(300), cover = "http://insecure.example/a.jpg")
            val result = (repo(rig).send(long, ShareLine.Cozy, listOf("bo", "cy", "di")) as CommunityResult.Success).value
            assertEquals(listOf("bo"), result.sent)
            assertEquals(ShareSkipReason.NotAccepting, result.skipped[0].reason)
            assertEquals(ShareSkipReason.Other, result.skipped[1].reason)
            assertEquals("$BASE/social/shares", rig.last.url)
            val body = rig.last.body!!
            assertTrue(body.contains(""""to":["bo","cy","di"]"""))
            assertTrue(body.contains(""""kind":"novel""""))
            assertTrue(body.contains(""""rating":"mature""""))
            assertTrue(body.contains(""""line":"cozy""""))
            assertTrue(body.contains(""""cover":null"""))
            assertTrue(rig.last.method == "POST")
            assertTrue(body.contains("t".repeat(200)) && !body.contains("t".repeat(201)))
        }

    @Test
    fun `a title of the readers own server is never sent`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"sent":["bo"],"skipped":[]}""" }
            val own = draft.copy(series = SeriesRef("server:abc123", "S1"))
            assertIs<CommunityResult.Failure>(repo(rig).send(own, ShareLine.Cozy, listOf("bo")))
            assertTrue(rig.transport.requests.isEmpty())
        }

    @Test
    fun `list reads a page and the unopened count`() =
        runTest {
            val rig = Rig { _, _ -> 200 to """{"items":[$shareJson,{"id":"bad"}],"total":31,"more":true,"unopened":4}""" }
            val page = (repo(rig).list(ShareBox.Out, 20) as CommunityResult.Success).value
            assertEquals("$BASE/social/shares?box=out&offset=20", rig.last.url)
            assertEquals(1, page.items.size)
            assertEquals(31, page.total)
            assertTrue(page.more)
            assertEquals(4, page.unopened)
            val s = page.items.single()
            assertEquals(SeriesRef("s1", "m1"), s.series)
            assertTrue(s.novel)
            assertEquals(ContentRating.Mature, s.rating)
            assertEquals(ShareLine.Cozy, s.line)
            assertEquals(12, s.chapterCount)
            assertNull(s.openedAtMillis)
            assertEquals(1_796_083_200_000L, s.createdAtMillis)
            assertEquals(1_796_688_000_000L, s.expiresAtMillis)
        }

    @Test
    fun `an unknown line and rating fall back`() =
        runTest {
            val odd = shareJson.replace("\"cozy\"", "\"zzz\"").replace("\"mature\"", "\"adult\"").replace("\"novel\"", "\"comic\"")
            val rig = Rig { _, _ -> 200 to """{"items":[$odd]}""" }
            val s = (repo(rig).list(ShareBox.In, 0) as CommunityResult.Success).value.items.single()
            assertEquals(ShareLine.MustRead, s.line)
            assertNull(s.rating)
            assertEquals(false, s.novel)
        }

    @Test
    fun `open and remove post to the share and accept an empty answer`() =
        runTest {
            val rig = Rig { _, _ -> 204 to "" }
            val repo = repo(rig)
            assertIs<CommunityResult.Success<*>>(repo.open("a b"))
            assertEquals("$BASE/social/shares/a%20b/open", rig.last.url)
            assertEquals("POST", rig.last.method)
            assertIs<CommunityResult.Success<*>>(repo.remove("abc"))
            assertEquals("$BASE/social/shares/abc/remove", rig.last.url)
        }

    @Test
    fun `restricted and filtered refusals keep their own type`() =
        runTest {
            val restricted = Rig { _, _ -> 422 to """{"error":"restricted","message":"no"}""" }
            assertIs<CommunityError.Restricted>(
                (repo(restricted).send(draft, ShareLine.Art, listOf("bo")) as CommunityResult.Failure).error,
            )
            val filtered = Rig { _, _ -> 422 to """{"error":"filtered","field":"synopsis"}""" }
            val error = (repo(filtered).send(draft, ShareLine.Art, listOf("bo")) as CommunityResult.Failure).error
            assertEquals("synopsis", assertIs<CommunityError.Filtered>(error).field)
            val invalid = Rig { _, _ -> 422 to """{"error":"invalid","field":"cover"}""" }
            val bad = (repo(invalid).send(draft, ShareLine.Art, listOf("bo")) as CommunityResult.Failure).error
            assertEquals("cover", assertIs<CommunityError.Invalid>(bad).field)
            val limited = Rig { _, _ -> 429 to """{"error":"rate_limited"}""" }
            assertIs<CommunityError.Limit>((repo(limited).send(draft, ShareLine.Art, listOf("bo")) as CommunityResult.Failure).error)
        }

    @Test
    fun `signed out fails without a request`() =
        runTest {
            val rig = Rig(token = null)
            val result = repo(rig).list(ShareBox.In, 0)
            assertIs<CommunityError.Unauthorized>((result as CommunityResult.Failure).error)
            assertEquals(0, rig.transport.requests.size)
        }

    @Test
    fun `counts shares and sharesFrom parse and default for an old server`() =
        runTest {
            val state =
                Rig {
                    _,
                    _,
                    ->
                    200 to """{"incoming":[],"outgoing":[],"counts":{"likes":1,"friends":2,"viewsTotal":3,"shares":5}}"""
                }
            val s = (DefaultFriendsRepository(state.http).state() as CommunityResult.Success).value
            assertEquals(5, s.counts.shares)
            val old = Rig { _, _ -> 200 to """{"incoming":[],"outgoing":[],"counts":{"likes":1,"friends":2,"viewsTotal":3}}""" }
            assertEquals(0, (DefaultFriendsRepository(old.http).state() as CommunityResult.Success).value.counts.shares)
            val settings = Rig { _, _ -> 200 to """{"shareReading":true,"sharesFrom":"nobody"}""" }
            assertEquals(
                SharesFrom.Nobody,
                (DefaultFriendsRepository(settings.http).settings() as CommunityResult.Success).value.sharesFrom,
            )
            val oldSettings = Rig { _, _ -> 200 to """{"shareReading":true}""" }
            assertEquals(
                SharesFrom.Friends,
                (DefaultFriendsRepository(oldSettings.http).settings() as CommunityResult.Success).value.sharesFrom,
            )
        }

    @Test
    fun `saving settings sends sharesFrom`() =
        runTest {
            val rig = Rig()
            val repo = DefaultFriendsRepository(rig.http)
            val current = (repo.settings() as CommunityResult.Success).value
            repo.saveSettings(current.copy(sharesFrom = SharesFrom.Nobody))
            assertTrue(rig.last.body!!.contains(""""sharesFrom":"nobody""""))
        }
}
