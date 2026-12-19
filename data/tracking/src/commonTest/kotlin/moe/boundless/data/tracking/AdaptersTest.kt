package moe.boundless.data.tracking

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.UpdateLibraryEntryOptions
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AdaptersTest {
    // AniList

    @Test
    fun `AniList searches with a bearer token and reads the results`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"Page":{"media":[{"id":30,"title":{"userPreferred":"Solo"},"coverImage":{"large":"https://c/1.jpg"},"chapters":200}]}}}""",
                )
            val results = AniListTracker(http, AGENT, CountingRandom()).search("tok", "solo").value()
            assertEquals("30", results.single().remoteId)
            assertEquals(200, results.single().totalChapters)
            assertEquals("Bearer tok", http.requests.single().headers["Authorization"])
            assertTrue(
                http.requests
                    .single()
                    .body!!
                    .contains("\"query\":\"solo\""),
            )
        }

    @Test
    fun `AniList reads an entry with a 0 to 100 score and a completion date`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":{"Page":{"mediaList":[{"id":9,"status":"CURRENT","progress":12,"scoreRaw":84,"completedAt":{"year":2026,"month":3,"day":4}}]}}}""",
                )
            val entry = AniListTracker(http, AGENT, CountingRandom()).findEntry("tok", "77", "30").value()!!
            assertEquals("9", entry.libraryEntryId)
            assertEquals(12, entry.progress)
            assertEquals(84, entry.score)
            assertEquals("2026-03-04", entry.completedAt)
        }

    @Test
    fun `AniList says not on the list for an empty result and unauthorized for a 401`() =
        runTest {
            assertNull(
                AniListTracker(
                    scripted(200 to """{"data":{"Page":{"mediaList":[]}}}"""),
                    AGENT,
                    CountingRandom(),
                ).findEntry("t", "1", "2").value(),
            )
            val tracker = AniListTracker(scripted(401 to """{"errors":[{"message":"Invalid token"}]}"""), AGENT, CountingRandom())
            val error = tracker.search("t", "x").error()
            assertTrue(tracker.isAuthError(error))
        }

    @Test
    fun `AniList update sends the score raw and the finish date`() =
        runTest {
            val http = scripted(200 to """{"data":{"SaveMediaListEntry":{"id":9}}}""")
            AniListTracker(
                http,
                AGENT,
                CountingRandom(),
            ).updateEntry(
                "t",
                "9",
                5,
                LocalTrackStatus.Completed,
                UpdateLibraryEntryOptions(score = 90, completedAt = "2026-10-22"),
            ).value()
            val body = http.requests.single().body!!
            assertTrue(body.contains("\"score\":90"))
            assertTrue(body.contains("\"year\":2026"))
            assertTrue(body.contains("COMPLETED"))
        }

    @Test
    fun `AniList update that sets no score or date sends neither and never the entry's privacy`() =
        runTest {
            val http = scripted(200 to """{"data":{"SaveMediaListEntry":{"id":9}}}""")
            val tracker = AniListTracker(http, AGENT, CountingRandom())

            tracker.updateEntry("t", "9", 5, LocalTrackStatus.Reading).value()

            // A variable left out leaves its field alone: a null score is refused, a null date erases, and privacy is the reader's.
            val update = sent(http.requests.single().body!!)
            assertEquals(setOf("listId", "progress", "status"), update.variables.keys)
            assertFalse(update.query.contains("private"))

            tracker.updateEntry("t", "9", 5, LocalTrackStatus.Reading, UpdateLibraryEntryOptions(score = 0)).value()
            assertEquals("0", sent(http.requests.last().body!!).variables.getValue("score").toString(), "a cleared score is a 0")
        }

    @Test
    fun `AniList adds a title without choosing its privacy`() =
        runTest {
            val http = scripted(200 to """{"data":{"SaveMediaListEntry":{"id":9}}}""")

            assertEquals("9", AniListTracker(http, AGENT, CountingRandom()).createEntry("t", "30", 2, LocalTrackStatus.Reading).value())

            val add = sent(http.requests.single().body!!)
            assertEquals(setOf("mangaId", "progress", "status"), add.variables.keys)
            assertFalse(add.query.contains("private"))
        }

    @Test
    fun `AniList statuses round trip`() {
        val tracker = AniListTracker(scripted(200 to "{}"), AGENT, CountingRandom())
        for ((wire, status) in listOf(
            "CURRENT" to LocalTrackStatus.Reading,
            "PAUSED" to LocalTrackStatus.OnHold,
            "REPEATING" to LocalTrackStatus.Repeating,
        )) {
            assertEquals(status, tracker.parseStatus(wire))
        }
        assertNull(tracker.parseStatus("nope"))
    }

    // MyAnimeList

    @Test
    fun `MyAnimeList authorizes with a plain PKCE challenge equal to the verifier`() {
        val challenge = MalTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize()
        val verifier = challenge.verifier!!
        assertEquals(96, verifier.length)
        assertTrue(challenge.url.contains("code_challenge=$verifier"))
        assertTrue(challenge.url.contains("code_challenge_method=plain"))
        assertTrue(challenge.url.contains("redirect_uri=boundless%3A%2F%2Fauth%2Fmal"))
    }

    @Test
    fun `MyAnimeList exchanges the code and reads who the reader is`() =
        runTest {
            val http =
                scripted(
                    200 to """{"access_token":"a","refresh_token":"r","expires_in":3600}""",
                    200 to """{"id":5,"name":"reader"}""",
                )
            val signIn = MalTracker(http, AGENT, CountingRandom()).exchangeCode("code", "verif").value()
            assertEquals("a", signIn.tokens.accessToken)
            assertEquals("r", signIn.tokens.refreshToken)
            assertEquals(TrackerIdentity("5", "reader"), signIn.identity)
            assertTrue(http.requests[0].body!!.contains("code_verifier=verif"))
            assertEquals("Bearer a", http.requests[1].headers["Authorization"])
        }

    @Test
    fun `MyAnimeList folds rereading into reading with a flag and back`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"num_chapters":10,"mean":8.1,"my_list_status":{"status":"reading","score":0,"num_chapters_read":3,"is_rereading":true}}""",
                    200 to "{}",
                )
            val tracker = MalTracker(http, AGENT, CountingRandom())
            val entry = tracker.findEntry("t", "1", "99").value()!!
            assertEquals("rereading", entry.status)
            assertEquals(LocalTrackStatus.Repeating, tracker.parseStatus(entry.status))
            assertNull(entry.score)
            tracker.updateEntry("t", "99", 4, LocalTrackStatus.Repeating, UpdateLibraryEntryOptions(score = 7)).value()
            val form = http.requests[1].body!!
            assertTrue(form.contains("status=reading"))
            assertTrue(form.contains("is_rereading=true"))
            assertTrue(form.contains("score=7"))
            assertEquals("PUT", http.requests[1].method)
        }

    @Test
    fun `MyAnimeList refreshes an hour early`() {
        val tracker = MalTracker(scripted(200 to "{}"), AGENT, CountingRandom())
        val now = Instant.parse("2026-10-22T10:00:00Z")
        assertTrue(tracker.isExpired("2026-10-22T10:30:00Z", now))
        assertFalse(tracker.isExpired("2026-10-22T12:00:00Z", now))
        assertTrue(tracker.isExpired("garbage", now))
    }

    // Kitsu

    @Test
    fun `Kitsu signs in with a password and reads the account`() =
        runTest {
            val http =
                scripted(
                    200 to """{"access_token":"a","refresh_token":"r","created_at":1000,"expires_in":500}""",
                    200 to """{"data":{"currentAccount":{"id":"7","profile":{"name":"kit"}}}}""",
                )
            val signIn = KitsuTracker(http, AGENT).login("me@example.com", "pw").value()
            assertEquals(TrackerIdentity("7", "kit"), signIn.identity)
            assertEquals(Instant.fromEpochSeconds(1500).toString(), signIn.tokens.expiresAt)
            assertTrue(http.requests[0].body!!.contains("grant_type=password"))
        }

    @Test
    fun `Kitsu refuses rereading before any request and sends a null rating for zero`() =
        runTest {
            val http = scripted(200 to """{"data":{"updateLibraryEntry":{"libraryEntry":{"id":"1"},"errors":[]}}}""")
            val tracker = KitsuTracker(http, AGENT)
            assertTrue(tracker.updateEntry("t", "1", 3, LocalTrackStatus.Repeating).error() is AppError.InvalidInput)
            assertTrue(http.requests.isEmpty())
            tracker.updateEntry("t", "1", 3, LocalTrackStatus.Reading, UpdateLibraryEntryOptions(score = 0)).value()
            assertTrue(
                http.requests
                    .single()
                    .body!!
                    .contains("\"rating\":null"),
            )
            tracker
                .updateEntry(
                    "t",
                    "1",
                    3,
                    LocalTrackStatus.Reading,
                    UpdateLibraryEntryOptions(score = 8, completedAt = "2026-10-22"),
                ).value()
            val second = http.requests.last().body!!
            assertTrue(second.contains("\"rating\":8"))
            assertTrue(second.contains("2026-10-22T00:00:00.000Z"))
        }

    @Test
    fun `Kitsu update that sets no score or date leaves the rating the date and the privacy alone`() =
        runTest {
            val http = scripted(200 to """{"data":{"updateLibraryEntry":{"libraryEntry":{"id":"1"},"errors":[]}}}""")

            KitsuTracker(http, AGENT).updateEntry("t", "1", 3, LocalTrackStatus.Reading).value()

            val update = sent(http.requests.single().body!!)
            assertEquals(setOf("id", "status", "progress"), update.variables.keys)
            assertFalse(update.query.contains("private"))
        }

    @Test
    fun `Kitsu reports the messages of a failed mutation`() =
        runTest {
            val http = scripted(200 to """{"data":{"libraryEntry":{"errors":[{"messages":["already exists","bad"]}]}}}""")
            val error = KitsuTracker(http, AGENT).createEntry("t", "5", 0, LocalTrackStatus.Reading).error()
            assertTrue(error.message.contains("already exists"))
        }

    // Shikimori and Bangumi

    @Test
    fun `Shikimori treats a 404 as not on the list and invalid_token as unauthorized`() =
        runTest {
            val tracker = ShikimoriTracker(scripted(404 to ""), AGENT, CountingRandom())
            assertNull(tracker.findEntry("t", "1", "2").value())
            val dead = ShikimoriTracker(scripted(403 to """{"error":"invalid_token"}"""), AGENT, CountingRandom())
            assertTrue(dead.isAuthError(dead.search("t", "x").error()))
        }

    @Test
    fun `Shikimori sends a user agent and the status vocabulary of anime`() =
        runTest {
            val http = scripted(200 to """{"id":4}""", 200 to """{"id":11}""")
            val id = ShikimoriTracker(http, AGENT, CountingRandom()).createEntry("t", "10", 2, LocalTrackStatus.Reading).value()
            assertEquals("11", id)
            assertEquals(AGENT, http.requests[0].headers["User-Agent"])
            assertTrue(http.requests[1].body!!.contains("\"status\":\"watching\""))
        }

    @Test
    fun `Bangumi sends the bare token and resets an entry for delete`() =
        runTest {
            val http = scripted(200 to "{}")
            val tracker = BangumiTracker(http, AGENT, CountingRandom())
            tracker.deleteEntry("tok", "55").value()
            val request = http.requests.single()
            assertEquals("tok", request.headers["Authorization"])
            assertTrue(request.body!!.contains("\"type\":1"))
            assertTrue(request.body!!.contains("\"ep_status\":0"))
            assertEquals("PATCH", request.method)
        }

    @Test
    fun `Bangumi reads its collection types`() {
        val tracker = BangumiTracker(scripted(200 to "{}"), AGENT, CountingRandom())
        assertEquals(LocalTrackStatus.Reading, tracker.parseStatus("3"))
        assertEquals(LocalTrackStatus.Dropped, tracker.parseStatus("5"))
        assertNull(tracker.parseStatus("9"))
    }

    // MangaUpdates

    @Test
    fun `MangaUpdates signs in for a session token and keys entries by list and series`() =
        runTest {
            val http = scripted(200 to """{"context":{"session_token":"s","uid":12,"username":"mu"}}""", 200 to "{}", 200 to "{}")
            val tracker = MangaUpdatesTracker(http, AGENT)
            val signIn = tracker.login("mu", "pw").value()
            assertEquals(TrackerTokens("s", null, null), signIn.tokens)
            val id = tracker.createEntry("s", "777", 4, LocalTrackStatus.Completed).value()
            assertEquals("2:777", id)
            assertEquals("/lists/series/update", http.requests[2].url.removePrefix("https://api.mangaupdates.com/v1"))
        }

    @Test
    fun `MangaUpdates reads an entry and a 404 as not on the list`() =
        runTest {
            val tracker = MangaUpdatesTracker(scripted(200 to """{"list_id":3,"status":{"chapter":8}}""", 404 to ""), AGENT)
            val entry = tracker.findEntry("t", "1", "42").value()!!
            assertEquals("3:42", entry.libraryEntryId)
            assertEquals(LocalTrackStatus.Dropped, tracker.parseStatus(entry.status))
            assertNull(tracker.findEntry("t", "1", "43").value())
        }

    // MangaBaka

    @Test
    fun `MangaBaka authorizes with an S256 challenge of the verifier it keeps`() {
        val challenge = MangaBakaTracker(scripted(200 to "{}"), AGENT, CountingRandom()).authorize()
        assertTrue(challenge.url.contains("code_challenge=${Pkce.challengeS256(challenge.verifier!!)}"))
        assertTrue(challenge.url.contains("code_challenge_method=S256"))
        assertTrue(challenge.url.contains("state=${challenge.state}"))
    }

    @Test
    fun `MangaBaka backs off on a 429 and then succeeds`() =
        runTest {
            val http = scripted(429 to "", 429 to "", 200 to """{"data":{"state":"considering","progress_chapter":3,"rating":71.6}}""")
            val entry =
                MangaBakaTracker(
                    http,
                    AGENT,
                    CountingRandom(),
                    retryDelay = kotlin.time.Duration.ZERO,
                ).findEntry("t", "1", "9").value()!!
            assertEquals(3, http.requests.size)
            assertEquals(72, entry.score)
            assertEquals("considering", entry.status)
        }

    @Test
    fun `MangaBaka keeps considering when an edit stays plan to read`() =
        runTest {
            val http = scripted(200 to """{"data":{"state":"considering","progress_chapter":0}}""", 200 to "{}")
            val tracker = MangaBakaTracker(http, AGENT, CountingRandom())
            tracker.findEntry("t", "1", "9").value()
            tracker.updateEntry("t", "9", 2, LocalTrackStatus.PlanToRead).value()
            val body = http.requests[1].body!!
            assertFalse(body.contains("\"state\""))
            assertTrue(body.contains("\"progress_chapter\":2"))
            assertEquals(LocalTrackStatus.PlanToRead, tracker.parseStatus("considering"))
        }

    @Test
    fun `MangaBaka reads a merged series under its target and a missing entry as none`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"data":[{"id":1,"state":"merged","merged_with":2,"title":"Twin","type":"manhwa","total_chapters":10,"rating":80,"published":{"start_date":"2019-05-01"},"cover":{"x250":{"x1":"https://c/x.jpg"}}}]}""",
                    404 to "",
                )
            val tracker = MangaBakaTracker(http, AGENT, CountingRandom())
            val result = tracker.search("t", "twin").value().single()
            assertEquals("2", result.remoteId)
            assertEquals(2019, result.year)
            assertEquals("Manhwa", result.format)
            assertEquals(8.0, result.meanScore)
            assertEquals("https://c/x.jpg", result.coverUrl)
            assertNull(tracker.findEntry("t", "1", "2").value())
        }

    @Test
    fun `MangaBaka keeps the old refresh token when rotation sends none`() =
        runTest {
            val http = scripted(200 to """{"access_token":"new","expires_in":600}""")
            val tokens = MangaBakaTracker(http, AGENT, CountingRandom()).refresh("old").value()
            assertEquals("new", tokens.accessToken)
            assertEquals("old", tokens.refreshToken)
        }

    @Test
    fun `MangaBaka reads the score step from the profile`() =
        runTest {
            val tracker =
                MangaBakaTracker(
                    scripted(
                        200 to """{"data":{"id":3,"rating_steps":20}}""",
                        200 to """{"data":{"id":3,"rating_steps":7}}""",
                    ),
                    AGENT,
                    CountingRandom(),
                )
            assertEquals(20, tracker.scoreStep("t").value())
            assertNull(tracker.scoreStep("t").value())
        }

    // MangaBaka change feed

    private val bootstrapBody =
        """{"status":200,"pagination":{"limit":1000,"cursor":"c1","more":true},"data":[
        {"type":"list","action":"upsert","revision":1792756800000000,"current":{"id":9,"name":"Reading now","is_private":false}},
        {"type":"entry","action":"upsert","revision":1792756800000001,"current":{"id":4,"series_id":12,"user_id":"u","state":"considering",
        "rating":71.6,"progress_chapter":33,"progress_volume":2,"start_date":"2026-01-02","finish_date":null,"list_ids":[9],"future_field":true}},
        {"type":"entry","action":"upsert","revision":1792756800000002,"current":{"id":5,"series_id":13,"user_id":"u","state":"completed",
        "rating":null,"progress_chapter":null,"finish_date":"2026-03-04","list_ids":[]}}]}"""

    @Test
    fun `MangaBaka bootstrap sends no cursor and reads entries but not lists`() =
        runTest {
            val http = scripted(200 to bootstrapBody)
            val page = MangaBakaTracker(http, AGENT, CountingRandom()).libraryChanges("tok", null).value()
            val request = http.requests.single()
            assertEquals("https://api.mangabaka.org/v2/my/library/changes?limit=1000", request.url)
            assertEquals("Bearer tok", request.headers["Authorization"])
            assertEquals("c1", page.cursor)
            assertTrue(page.more)
            val first = page.changes[0] as LibraryChange.Upsert
            assertEquals("12", first.remoteId)
            assertEquals("12", first.entry.libraryEntryId)
            assertEquals(33, first.entry.progress)
            assertEquals("considering", first.entry.status)
            assertEquals(72, first.entry.score)
            assertEquals("2026-01-02", first.entry.startedAt)
            val second = page.changes[1] as LibraryChange.Upsert
            assertEquals(0, second.entry.progress)
            assertNull(second.entry.score)
            assertEquals("2026-03-04", second.entry.completedAt)
            assertEquals(2, page.changes.size)
        }

    @Test
    fun `MangaBaka incremental sends the cursor encoded and reads a delete by series id`() =
        runTest {
            val http =
                scripted(
                    200 to
                        """{"status":200,"pagination":{"limit":1000,"cursor":"c 2/=","more":false},"data":[
                        {"type":"entry","action":"delete","revision":1792756800000003,"current":{"series_id":5}},
                        {"type":"entry","action":"purge","revision":1792756800000004,"current":{"series_id":6}},
                        {"type":"shelf","action":"upsert","revision":1792756800000005,"current":{"id":1}}]}""",
                )
            val page = MangaBakaTracker(http, AGENT, CountingRandom()).libraryChanges("tok", "c1/+=").value()
            assertTrue(
                http.requests
                    .single()
                    .url
                    .endsWith("limit=1000&cursor=c1%2F%2B%3D"),
            )
            assertEquals(listOf<LibraryChange>(LibraryChange.Delete("5")), page.changes)
            assertEquals("c 2/=", page.cursor)
            assertFalse(page.more)
        }

    @Test
    fun `MangaBaka reads an unchanged library as an empty page that still has a cursor`() =
        runTest {
            val http = scripted(200 to """{"status":200,"pagination":{"limit":250,"cursor":"same","more":false},"data":[]}""")
            val page = MangaBakaTracker(http, AGENT, CountingRandom()).libraryChanges("t", "same").value()
            assertTrue(page.changes.isEmpty())
            assertEquals("same", page.cursor)
            assertFalse(page.more)
        }

    @Test
    fun `MangaBaka refuses a feed page without a cursor or a more flag`() =
        runTest {
            val tracker =
                MangaBakaTracker(
                    scripted(
                        200 to """{"pagination":{"more":false},"data":[]}""",
                        200 to """{"pagination":{"cursor":"c"},"data":[]}""",
                        200 to """{"data":[]}""",
                    ),
                    AGENT,
                    CountingRandom(),
                )
            repeat(3) { assertTrue(tracker.libraryChanges("t", null).error() is AppError.Parse) }
        }

    @Test
    fun `MangaBaka answers a rejected cursor as a 400 and an expired token as a 401`() =
        runTest {
            val tracker =
                MangaBakaTracker(
                    scripted(400 to """{"status":400,"message":"Invalid cursor"}""", 401 to """{"status":401}"""),
                    AGENT,
                    CountingRandom(),
                )
            val rejected = tracker.libraryChanges("t", "old").error() as AppError.Http
            assertEquals(400, rejected.status)
            assertTrue(rejected.message.contains("Invalid cursor"))
            assertTrue(tracker.isAuthError(tracker.libraryChanges("t", "old").error()))
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `MangaBaka waits out a short Retry-After and hands back a long one`() =
        runTest {
            val answers =
                ArrayDeque(
                    listOf(
                        FakeHttpTransport.ok("", 429, mapOf("Retry-After" to "7")),
                        FakeHttpTransport.ok("""{"pagination":{"cursor":"c","more":false},"data":[]}"""),
                        FakeHttpTransport.ok("", 429, mapOf("Retry-After" to "120")),
                    ),
                )
            val http = FakeHttpTransport { answers.removeFirst() }
            val tracker = MangaBakaTracker(http, AGENT, CountingRandom(), retryDelay = kotlin.time.Duration.ZERO)
            tracker.libraryChanges("t", null).value()
            assertEquals(2, http.requests.size)
            assertEquals(7_000L, testScheduler.currentTime)
            val refused = tracker.libraryChanges("t", "c").error() as AppError.Http
            assertEquals(3, http.requests.size)
            assertEquals(429, refused.status)
            assertEquals(120, refused.retryAfterSeconds)
            assertEquals(7_000L, testScheduler.currentTime)
        }

    // The registry

    // A read may be sent again when the connection under it was lost; a write may not, or it could land twice.

    @Test
    fun `a read sent as a POST may be sent twice`() =
        runTest {
            val http = scripted(200 to "{}")

            AniListTracker(http, AGENT, CountingRandom()).search("t", "solo")
            KitsuTracker(http, AGENT).search("t", "solo")
            HardcoverTracker(http, AGENT, CountingRandom()).search("t", "solo")
            MangaUpdatesTracker(http, AGENT).search("t", "solo")
            BangumiTracker(http, AGENT, CountingRandom()).search("t", "solo")

            assertEquals(List(5) { "POST" }, http.requests.map { it.method })
            assertEquals(List(5) { true }, http.requests.map { it.repeatable })
        }

    @Test
    fun `a write is never sent twice`() =
        runTest {
            val http = scripted(200 to "{}")

            AniListTracker(http, AGENT, CountingRandom()).updateEntry("t", "9", 5, LocalTrackStatus.Reading)
            AniListTracker(http, AGENT, CountingRandom()).deleteEntry("t", "9")
            KitsuTracker(http, AGENT).updateEntry("t", "1", 3, LocalTrackStatus.Reading)
            HardcoverTracker(http, AGENT, CountingRandom()).deleteEntry("t", "4")
            MangaUpdatesTracker(http, AGENT).createEntry("s", "777", 4, LocalTrackStatus.Completed)
            BangumiTracker(http, AGENT, CountingRandom()).deleteEntry("tok", "55")

            assertTrue(http.requests.size >= 6)
            assertEquals(emptyList(), http.requests.filter { it.repeatable }.map { it.url })
        }

    @Test
    fun `only a mutation counts as a write among GraphQL documents`() {
        assertTrue(onlyReads("query Search(\$query: String) { Page { media { id } } }"))
        assertTrue(onlyReads("query { me { id username } }"))
        assertFalse(onlyReads("mutation UpdateManga(\$listId: Int) { SaveMediaListEntry(id: \$listId) { id } }"))
        assertFalse(onlyReads("  mutation Delete(\$id: Int!) { delete_user_book(id: \$id) { id } }"))
    }

    @Test
    fun `the registry has an adapter for every tracker`() {
        val registry = TrackerRegistry.create(FakeHttpTransport(), AGENT, CountingRandom())
        for (tracker in TrackerId.entries) assertEquals(tracker, registry.of(tracker).id)
    }
}

/** A GraphQL request body, split into its query text and its variables. */
private class SentGraphql(
    val query: String,
    val variables: JsonObject,
)

private fun sent(body: String): SentGraphql {
    val json = Json.parseToJsonElement(body).jsonObject
    return SentGraphql(json.getValue("query").jsonPrimitive.content, json.getValue("variables").jsonObject)
}
