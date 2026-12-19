package moe.boundless.data.account.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.AccountRig
import moe.boundless.data.account.SessionStore
import moe.boundless.data.account.response
import moe.boundless.data.account.session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val ACCOUNT_ROW =
    """{"user_id":"u1","tracker":"mal","access_token":"a1","refresh_token":"r1","expires_at":"2026-10-22T12:00:00Z","tracker_user_id":"5","tracker_username":"reader","needs_reauth":false}"""
private const val LINK_ROW = """{"user_id":"u1","source_id":"ext","manga_id":"m1","tracker":"mal","tracker_media_id":"77"}"""

/** The names the server accepts in `tracker` of tracking_accounts and tracking_links (migrations 20261024000001 and 20261027000001). */
private val SERVER_TRACKERS = setOf("anilist", "kitsu", "mal", "mangaupdates", "shikimori", "bangumi", "mangabaka", "hardcover")

private suspend fun signedIn(
    handler: suspend (TransportRequest) -> Outcome<moe.boundless.core.network.TransportResponse>,
): Pair<AccountRig, TrackingCloud> {
    val rig = AccountRig(handler)
    SessionStore(rig.secrets).write(session())
    rig.repository.restore()
    return rig to DefaultTrackingCloud(rig.repository, rig.transport, "Test/1.0", rig.clock)
}

class TrackingCloudTest {
    @Test
    fun `nothing works without a signed in account`() =
        runTest {
            val rig = AccountRig { response("[]") }
            rig.repository.restore()
            val cloud = DefaultTrackingCloud(rig.repository, rig.transport, "Test/1.0", rig.clock)
            val failure = cloud.load()
            assertIs<AppError.InvalidInput>((failure as Outcome.Failure).error)
            assertTrue(rig.transport.requests.isEmpty())
        }

    @Test
    fun `load reads the accounts and the links of the reader and drops what it cannot read`() =
        runTest {
            val (_, cloud) =
                signedIn { request ->
                    when {
                        request.url.contains(
                            "tracking_accounts",
                        ) -> {
                            response("[$ACCOUNT_ROW,{\"tracker\":\"nope\",\"access_token\":\"x\"}]")
                        }

                        else -> {
                            response(
                                "[$LINK_ROW,{\"source_id\":\"\",\"manga_id\":\"m\",\"tracker\":\"mal\",\"tracker_media_id\":\"1\"}]",
                            )
                        }
                    }
                }
            val snapshot = (cloud.load() as Outcome.Success).value
            assertEquals(listOf(TrackerId.MyAnimeList), snapshot.accounts.map { it.tracker })
            assertEquals("reader", snapshot.accounts.single().trackerUsername)
            assertEquals(listOf(TrackingLink(SeriesRef("ext", "m1"), "mal", "77")), snapshot.links)
        }

    @Test
    fun `saving an account upserts it on the reader and tracker`() =
        runTest {
            val (rig, cloud) = signedIn { response("", 201) }
            cloud.saveAccount(TrackerAccount(TrackerId.Kitsu, "tok", "ref", "2026-10-22T12:00:00Z", "9", "me"))
            val request = rig.transport.requests.single()
            assertEquals("POST", request.method)
            assertTrue(request.url.endsWith("tracking_accounts?on_conflict=user_id,tracker"))
            assertTrue(request.body!!.contains("\"user_id\":\"u1\""))
            assertTrue(request.body!!.contains("\"tracker\":\"kitsu\""))
            assertTrue(request.body!!.contains("\"needs_reauth\":false"))
            assertEquals("resolution=merge-duplicates,return=minimal", request.headers["Prefer"])
            assertTrue(request.repeatable, "an upsert sets rows, so it may be sent twice")
        }

    @Test
    fun `every tracker is saved under a name the server accepts`() =
        runTest {
            val (rig, cloud) = signedIn { response("", 201) }
            for (tracker in TrackerId.entries) {
                cloud.saveAccount(TrackerAccount(tracker, "tok"))
                cloud.saveLink(TrackingLink(SeriesRef("ext", "m1"), tracker.storedName, "1"))
            }
            val names =
                rig.transport.requests.map { request ->
                    Regex("\"tracker\":\"([^\"]+)\"").find(request.body!!)!!.groupValues[1]
                }
            assertEquals(TrackerId.entries.size * 2, names.size)
            assertEquals(SERVER_TRACKERS, names.toSet())
        }

    @Test
    fun `removing a tracker deletes its links and then its account`() =
        runTest {
            val (rig, cloud) = signedIn { response("", 204) }
            cloud.removeTracker(TrackerId.AniList)
            assertEquals(2, rig.transport.requests.size)
            assertTrue(
                rig.transport.requests[0]
                    .url
                    .contains("tracking_links?user_id=eq.u1&tracker=eq.anilist"),
            )
            assertTrue(
                rig.transport.requests[1]
                    .url
                    .contains("tracking_accounts?user_id=eq.u1&tracker=eq.anilist"),
            )
            assertEquals("DELETE", rig.transport.requests[1].method)
        }

    @Test
    fun `a link is saved and removed by reader source title and tracker`() =
        runTest {
            val (rig, cloud) = signedIn { response("", 201) }
            cloud.saveLink(TrackingLink(SeriesRef("ext", "a b"), "bangumi", "5"))
            cloud.removeLink(SeriesRef("ext", "a b"), TrackerId.Bangumi)
            assertTrue(
                rig.transport.requests[0]
                    .url
                    .endsWith("tracking_links?on_conflict=user_id,source_id,manga_id,tracker"),
            )
            assertTrue(
                rig.transport.requests[1]
                    .url
                    .contains("manga_id=eq.a%20b&tracker=eq.bangumi"),
            )
        }

    @Test
    fun `the AniList exchange asks the function and reads the account row back`() =
        runTest {
            val (rig, cloud) =
                signedIn { request ->
                    if (request.url.contains("/functions/v1/anilist-auth")) {
                        response("""{"ok":true}""")
                    } else {
                        response("[${ACCOUNT_ROW.replace("\"mal\"", "\"anilist\"")}]")
                    }
                }
            val account = (cloud.exchangeCode(TrackerId.AniList, "the-code") as Outcome.Success).value
            assertEquals(TrackerId.AniList, account.tracker)
            assertTrue(
                rig.transport.requests[0]
                    .body!!
                    .contains("\"code\":\"the-code\""),
            )
            assertEquals("Bearer access-1", rig.transport.requests[0].headers["Authorization"])
        }

    @Test
    fun `the Shikimori exchange saves the envelope the function sends back`() =
        runTest {
            val (rig, cloud) =
                signedIn { request ->
                    if (request.url.contains("shikimori-auth")) {
                        response(
                            """{"ok":true,"accessToken":"t","refreshToken":"r","expiresAt":"2026-11-01T00:00:00Z","trackerUserId":"3","trackerUsername":"shiki"}""",
                        )
                    } else {
                        response("", 201)
                    }
                }
            val account = (cloud.exchangeCode(TrackerId.Shikimori, "c") as Outcome.Success).value
            assertEquals("shiki", account.trackerUsername)
            assertTrue(
                rig.transport.requests[0]
                    .body!!
                    .contains("\"redirect_uri\":\"boundless://auth/shikimori\""),
            )
            assertTrue(
                rig.transport.requests[1]
                    .url
                    .contains("tracking_accounts"),
            )
        }

    @Test
    fun `a refused exchange says what the function said and a tracker without a function is refused`() =
        runTest {
            val (_, cloud) = signedIn { response("""{"ok":false,"error":"bad code"}""") }
            val failure = cloud.exchangeCode(TrackerId.Bangumi, "c") as Outcome.Failure
            assertTrue(failure.error.message.contains("bad code"))
            assertIs<AppError.InvalidInput>((cloud.exchangeCode(TrackerId.MyAnimeList, "c") as Outcome.Failure).error)
        }
}
