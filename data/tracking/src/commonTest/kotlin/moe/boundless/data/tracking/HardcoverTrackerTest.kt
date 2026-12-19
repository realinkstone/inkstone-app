package moe.boundless.data.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

class HardcoverTrackerTest {
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.parse("2026-10-27T10:00:00Z")
        }

    private fun tracker(http: FakeHttpTransport) =
        HardcoverTracker(http, AGENT, CountingRandom(), clock, Duration.ZERO, clientId = "client-1")

    private val tokenAnswer = """{"access_token":"hc_at_1","refresh_token":"hc_rt_2","expires_in":604800,"token_type":"Bearer"}"""
    private val meAnswer = """{"data":{"me":[{"id":77,"username":"reader"}]}}"""

    @Test
    fun `the authorize link is a PKCE S256 request for the app with the scopes it needs`() {
        val challenge = tracker(scripted(200 to "{}")).authorize()
        assertTrue(challenge.url.startsWith("https://hardcover.app/oauth2/authorize?response_type=code&client_id=client-1"))
        assertTrue("redirect_uri=boundless%3A%2F%2Fauth%2Fhardcover" in challenge.url)
        assertTrue("code_challenge_method=S256" in challenge.url)
        assertTrue("state=${challenge.state}" in challenge.url)
        val scope = challenge.url.substringAfter("scope=").substringBefore('&')
        assertEquals(
            setOf("read%3Ame", "read%3Alibrary", "write%3Alibrary", "read%3Acatalog%3Asearch", "offline_access"),
            scope.split("%20").toSet(),
        )
    }

    @Test
    fun `the build carries the registered Hardcover app`() {
        val url = HardcoverTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize().url
        assertTrue("client_id=da547085-a74c-4beb-9a6c-160cb8fab48f" in url)
        assertEquals("boundless://auth/hardcover", HARDCOVER_REDIRECT)
        assertEquals("https://api.hardcover.app", HARDCOVER_ISSUER)
    }

    @Test
    fun `signing in swaps the code for tokens then reads who the reader is`() =
        runTest {
            val http = scripted(200 to tokenAnswer, 200 to meAnswer)
            val signIn = tracker(http).exchangeCode("the-code", "the-verifier").value()

            val token = http.requests[0]
            assertEquals("https://api.hardcover.app/oauth2/token", token.url)
            assertEquals("POST", token.method)
            val form = token.body!!
            assertTrue("grant_type=authorization_code" in form && "client_id=client-1" in form)
            assertTrue("code=the-code" in form && "code_verifier=the-verifier" in form)
            assertTrue("redirect_uri=boundless%3A%2F%2Fauth%2Fhardcover" in form)
            assertEquals("hc_at_1", signIn.tokens.accessToken)
            assertEquals("hc_rt_2", signIn.tokens.refreshToken)
            assertEquals("2026-11-03T10:00:00Z", signIn.tokens.expiresAt)
            assertEquals("Bearer hc_at_1", http.requests[1].headers["Authorization"])
            assertEquals("77", signIn.identity.userId)
            assertEquals("reader", signIn.identity.username)
        }

    @Test
    fun `a build with no client id cannot sign in`() =
        runTest {
            val http = scripted(200 to "{}")
            val error = HardcoverTracker(http, AGENT, CountingRandom(), clock, Duration.ZERO, clientId = "").exchangeCode("c", "v").error()
            assertTrue("not set up" in error.message)
            assertTrue(http.requests.isEmpty())
        }

    @Test
    fun `a refresh spends the old token and keeps the new one`() =
        runTest {
            val http = scripted(200 to tokenAnswer)
            val tokens = tracker(http).refresh("hc_rt_old").value()
            assertEquals("hc_rt_2", tokens.refreshToken)
            assertTrue(
                "grant_type=refresh_token" in http.requests.single().body!! && "refresh_token=hc_rt_old" in http.requests.single().body!!,
            )

            val without = tracker(scripted(200 to """{"access_token":"a","expires_in":10}""")).refresh("hc_rt_old").value()
            assertEquals("hc_rt_old", without.refreshToken)
        }

    @Test
    fun `a token is refreshed an hour before it ends`() {
        val adapter = tracker(scripted(200 to "{}"))
        assertFalse(adapter.isExpired("2026-10-27T12:00:01Z", Instant.parse("2026-10-27T10:00:00Z")))
        assertTrue(adapter.isExpired("2026-10-27T10:59:00Z", Instant.parse("2026-10-27T10:00:00Z")))
        assertTrue(adapter.isExpired("not a date", Instant.parse("2026-10-27T10:00:00Z")))
    }

    @Test
    fun `search reads the books Typesense found`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"search":{"error":null,"results":{"found":2,"hits":[
                        {"document":{"id":"427578","title":"Overlord","author_names":["Kugane Maruyama","Someone"],"release_year":2012,"rating":4.2,
                         "image":{"url":"https://assets.hardcover.app/a.jpg"}}},
                        {"document":{"id":"9","title":"Untitled Notes"}}]}}}}""",
                )
            val results = tracker(http).search("hc_at_1", "overlord").value()

            assertEquals(listOf("427578", "9"), results.map { it.remoteId })
            assertEquals("Overlord by Kugane Maruyama", results[0].title)
            assertEquals("Untitled Notes", results[1].title)
            assertEquals("https://assets.hardcover.app/a.jpg", results[0].coverUrl)
            assertEquals(2012, results[0].year)
            assertEquals(8.4, results[0].meanScore!!, 0.0001)
            assertNull(results[1].meanScore)
            val request = http.requests.single()
            assertEquals("https://api.hardcover.app/v1/graphql", request.url)
            assertEquals("Bearer hc_at_1", request.headers["Authorization"])
            assertTrue("query_type: \\\"Book\\\"" in request.body!! && "\"query\":\"overlord\"" in request.body!!)
        }

    @Test
    fun `a search with no hits is an empty list and a search error is a failure`() =
        runTest {
            assertTrue(
                tracker(
                    scripted(200 to """{"data":{"search":{"error":null,"results":{"found":0,"hits":[]}}}}"""),
                ).search("t", "x").value().isEmpty(),
            )
            assertTrue(
                tracker(
                    scripted(200 to """{"data":{"search":{"error":"bad query","results":null}}}"""),
                ).search("t", "x").error().message.contains("bad query"),
            )
        }

    @Test
    fun `an entry reads as status and a rating in half stars and never as progress`() =
        runTest {
            val http = scripted(200 to """{"data":{"user_books":[{"id":555,"status_id":2,"rating":4.5}]}}""")
            val entry = tracker(http).findEntry("tok", "77", "427578").value()!!
            assertEquals("555", entry.libraryEntryId)
            assertEquals("2", entry.status)
            assertEquals(9, entry.score)
            assertEquals(0, entry.progress)
            assertTrue("\"user\":77" in http.requests.single().body!! && "\"book\":427578" in http.requests.single().body!!)
        }

    @Test
    fun `a book that is not on the shelf reads as null and a bad id is refused`() =
        runTest {
            assertNull(tracker(scripted(200 to """{"data":{"user_books":[]}}""")).findEntry("t", "77", "1").value())
            assertTrue(
                tracker(scripted(200 to "{}"))
                    .findEntry("t", "abc", "1")
                    .error()
                    .message
                    .contains("user id"),
            )
            assertTrue(
                tracker(scripted(200 to "{}"))
                    .findEntry("t", "77", "x")
                    .error()
                    .message
                    .contains("number"),
            )
        }

    @Test
    fun `adding a book sends the status id and answers the new entry id`() =
        runTest {
            val http = scripted(200 to """{"data":{"insert_user_book":{"id":901,"error":null}}}""")
            assertEquals("901", tracker(http).createEntry("tok", "427578", 3, LocalTrackStatus.Reading).value())
            val body = http.requests.single().body!!
            assertTrue("insert_user_book" in body && "\"book\":427578" in body && "\"status\":2" in body)
            assertTrue(
                tracker(scripted(200 to """{"data":{"insert_user_book":{"id":null,"error":"already there"}}}"""))
                    .createEntry("t", "1", 0, LocalTrackStatus.PlanToRead)
                    .error()
                    .message
                    .contains("already there"),
            )
        }

    @Test
    fun `an edit that changes nothing sends nothing`() =
        runTest {
            val http =
                scripted(
                    200 to """{"data":{"user_books":[{"id":555,"status_id":2,"rating":4.5}]}}""",
                    200 to """{"data":{"update_user_book":{"id":555}}}""",
                )
            val adapter = tracker(http)
            adapter.findEntry("tok", "77", "1").value()

            adapter.updateEntry("tok", "555", 12, LocalTrackStatus.Reading, UpdateLibraryEntryOptions(score = 9)).value()

            assertEquals(1, http.requests.size, "only the read went out")
        }

    @Test
    fun `a changed status and a changed rating go out together as half star ratings`() =
        runTest {
            val http =
                scripted(
                    200 to """{"data":{"user_books":[{"id":555,"status_id":2,"rating":4.5}]}}""",
                    200 to """{"data":{"update_user_book":{"id":555,"error":null}}}""",
                )
            val adapter = tracker(http)
            adapter.findEntry("tok", "77", "1").value()

            adapter.updateEntry("tok", "555", 80, LocalTrackStatus.Completed, UpdateLibraryEntryOptions(score = 7)).value()

            val body = http.requests.last().body!!
            assertTrue("update_user_book" in body && "\"id\":555" in body)
            assertTrue("\"status_id\":3" in body && "\"rating\":3.5" in body)
        }

    @Test
    fun `a score of zero clears the rating and a rereading is Reading again`() =
        runTest {
            val http =
                scripted(
                    200 to """{"data":{"user_books":[{"id":555,"status_id":3,"rating":5}]}}""",
                    200 to """{"data":{"update_user_book":{"id":555}}}""",
                )
            val adapter = tracker(http)
            adapter.findEntry("tok", "77", "1").value()

            adapter.updateEntry("tok", "555", 5, LocalTrackStatus.Repeating, UpdateLibraryEntryOptions(score = 0)).value()

            val body = http.requests.last().body!!
            assertTrue("\"status_id\":2" in body && "\"rating\":null" in body)
        }

    @Test
    fun `a failed update says why and removing sends the delete`() =
        runTest {
            val failing = scripted(200 to """{"data":{"update_user_book":{"id":null,"error":"not yours"}}}""")
            assertTrue(
                tracker(failing)
                    .updateEntry("t", "5", 1, LocalTrackStatus.Reading)
                    .error()
                    .message
                    .contains("not yours"),
            )

            val http = scripted(200 to """{"data":{"delete_user_book":{"id":5}}}""")
            tracker(http).deleteEntry("tok", "5").value()
            assertTrue("delete_user_book" in http.requests.single().body!! && "\"id\":5" in http.requests.single().body!!)
        }

    @Test
    fun `the wire statuses are Hardcover's own ids`() {
        val adapter = tracker(scripted(200 to "{}"))
        assertEquals(LocalTrackStatus.PlanToRead, adapter.parseStatus("1"))
        assertEquals(LocalTrackStatus.Reading, adapter.parseStatus("2"))
        assertEquals(LocalTrackStatus.Completed, adapter.parseStatus("3"))
        assertEquals(LocalTrackStatus.OnHold, adapter.parseStatus("4"))
        assertEquals(LocalTrackStatus.Dropped, adapter.parseStatus("5"))
        assertNull(adapter.parseStatus("6"))
        assertNull(adapter.parseStatus("reading"))
    }

    @Test
    fun `a rate limit is waited out and tried again`() =
        runTest {
            var calls = 0
            val http =
                FakeHttpTransport {
                    calls++
                    if (calls == 1) {
                        FakeHttpTransport.ok("""{"error":"Too Many Requests"}""", 429)
                    } else {
                        FakeHttpTransport.ok("""{"data":{"user_books":[]}}""")
                    }
                }
            assertNull(tracker(http).findEntry("t", "77", "1").value())
            assertEquals(2, calls)
        }

    @Test
    fun `an expired token is an auth error and a GraphQL error is a failure`() =
        runTest {
            val dead = tracker(scripted(401 to """{"error":"invalid_token"}"""))
            assertTrue(dead.isAuthError(dead.findEntry("t", "77", "1").error()))

            val failing = scripted(200 to """{"errors":[{"message":"field not found"}],"data":null}""")
            assertTrue(
                tracker(failing)
                    .findEntry("t", "77", "1")
                    .error()
                    .message
                    .contains("field not found"),
            )
        }

    @Test
    fun `Hardcover is a tracker of its own with stars and no chapter progress`() {
        assertEquals(TrackerId.Hardcover, tracker(scripted(200 to "{}")).id)
        assertFalse(TrackerId.Hardcover.savesProgress)
        assertTrue(TrackerId.MyAnimeList.savesProgress)
    }
}
