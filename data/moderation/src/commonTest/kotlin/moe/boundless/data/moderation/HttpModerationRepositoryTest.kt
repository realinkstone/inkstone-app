package moe.boundless.data.moderation

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val REPORTS_JSON = """{"groups":[
 {"comment":{"id":"c1","body":"rude words","status":"visible","createdAt":"2026-10-20T10:00:00.000Z","threadId":"t1","score":-3,
   "rating":null,"gifUrl":null,"isSpoiler":false,"chapterLabel":"Ch. 4",
   "author":{"id":"u1","username":"ann","displayName":"Ann","avatarUrl":"https://x/a.png","role":{"key":"member","label":"Member"},
     "verified":true,"accent":null,"nameStyle":{},"commentBanned":false,"commentMutedUntil":"2026-10-25T00:00:00.000Z"}},
  "thread":{"id":"t1","displayTitle":"Solo Swordmaster","medium":"manga"},
  "reportCount":3,"openCount":2,"firstReportedAt":"2026-10-20T10:05:00Z","lastReportedAt":"2026-10-21T10:05:00Z",
  "reports":[{"id":"r1","reason":"spam","createdAt":"2026-10-20T10:05:00Z","resolvedAt":null,
    "reportedBy":{"id":"u2","username":"bob","displayName":"Bob","avatarUrl":null}},{"id":"r2"}]},
 {"comment":null,"thread":null,"reportCount":1,"openCount":1,"reports":[]}
],"total":7,"page":2,"pageCount":4,"from":21,"to":22}"""

class HttpModerationRepositoryTest {
    private fun repository(handler: suspend (TransportRequest) -> Outcome<TransportResponse>) =
        FakeHttpTransport(handler).let {
            it to
                HttpModerationRepository(it, userAgent = "Test/1.0")
        }

    @Test
    fun `reports ask the queue with the filters and the token and read a group of reports`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok(REPORTS_JSON) }

            val page = (repository.reports("tok", ReportStatus.Open, ReportSort.Volume, page = 2) as Outcome.Success).value

            val request = transport.requests.single()
            assertEquals("GET", request.method)
            assertEquals("https://boundless.moe/api/app/admin/panel/reports?status=open&sort=volume&page=2", request.url)
            assertEquals("Bearer tok", request.headers["Authorization"])
            assertEquals("Test/1.0", request.headers["User-Agent"])
            assertEquals(7, page.total)
            assertEquals(2, page.page)
            assertEquals(4, page.pageCount)
            assertEquals(2, page.rows.size)
            val group = page.rows[0]
            assertEquals("rude words", group.comment?.body)
            assertEquals(-3, group.comment?.score)
            assertEquals("Solo Swordmaster", group.thread?.title)
            assertEquals(2, group.openCount)
            assertEquals("member", group.comment?.author?.role)
            assertEquals(true, group.comment?.author?.verified)
            assertEquals(1_792_886_400_000L, group.comment?.author?.mutedUntilMillis)
            // The report with no reporter profile and no time still reads; the one with no reason does too.
            assertEquals(listOf("r1", "r2"), group.reports.map { it.id })
            assertEquals("Bob", group.reports[0].reportedBy?.displayName)
            assertNull(group.reports[0].resolvedAtMillis)
            assertNull(page.rows[1].comment)
        }

    @Test
    fun `a search narrows by words and author and leaves out what is empty`() =
        runTest {
            val (transport, repository) =
                repository { FakeHttpTransport.ok("""{"rows":[],"total":0,"page":1,"pageCount":1,"counts":{"all":0}}""") }

            repository.comments("tok", CommentStatus.Held, query = "rude words", username = "")

            assertEquals(
                "https://boundless.moe/api/app/admin/panel/comments?status=held&q=rude%20words&page=1",
                transport.requests.single().url,
            )
        }

    @Test
    fun `removing a comment posts the reason and whether to clear the reports and answers with the sentence`() =
        runTest {
            val (transport, repository) =
                repository {
                    FakeHttpTransport.ok(
                        """{"ok":true,"message":"Comment removed and 2 reports cleared."}""",
                    )
                }

            val said = (repository.removeComment("tok", "c1", "  spam  ", clearReports = true) as Outcome.Success).value

            val request = transport.requests.single()
            assertEquals("POST", request.method)
            assertEquals("https://boundless.moe/api/app/admin/panel/comments/c1/remove", request.url)
            assertEquals("application/json", request.headers["Content-Type"])
            assertEquals("""{"reason":"spam","clear":true}""", request.body)
            assertEquals("Comment removed and 2 reports cleared.", said)
        }

    @Test
    fun `a mute names its length by the server's token and a blank reason is sent as null`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok("""{"ok":true}""") }

            val said = (repository.mute("tok", "u1", MuteLength.OneWeek, "  ") as Outcome.Success).value

            assertEquals("""{"token":"7d","reason":null}""", transport.requests.single().body)
            assertEquals("Done.", said)
        }

    @Test
    fun `the server's own refusal is shown as it was written`() =
        runTest {
            val (_, repository) =
                repository {
                    FakeHttpTransport.ok(
                        """{"error":"You cannot mute or ban your own account."}""",
                        status = 400,
                    )
                }

            val result = repository.ban("tok", "me", null)

            val failure = assertIs<Outcome.Failure>(result)
            assertEquals("You cannot mute or ban your own account.", (failure.error as AppError.Http).message)
        }

    @Test
    fun `a server without the panel says so instead of a bare not found`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("""{"error":"Not found."}""", status = 404) }

            val failure = assertIs<Outcome.Failure>(repository.standing("tok"))

            assertEquals(PANEL_MISSING, (failure.error as AppError.Http).message)
        }

    @Test
    fun `a firewall page is a blocked failure`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("<html>blocked</html>", status = 403) }

            assertIs<AppError.Blocked>(assertIs<Outcome.Failure>(repository.overview("tok")).error)
        }

    @Test
    fun `an account page reads standing reports and recent comments`() =
        runTest {
            val json = """{"id":"u1","username":"ann","displayName":"Ann","avatarUrl":"https://x/a.png","bio":"hi","role":"member",
                "roleLabel":"Member","verified":true,"canAnimate":false,"isPrivate":false,"bannerUrl":null,"createdAt":"2026-01-02T00:00:00Z",
                "isSelf":false,"email":"ann@x.y","emailConfirmed":true,"lastSignInAt":"2026-10-21T08:00:00Z","rank":{"level":4,"xp":900},
                "standing":{"banned":false,"mutedNow":true,"mutedUntil":"2026-10-25T00:00:00Z","bannedSince":null,"banReason":null,
                  "lastActions":[{"id":"l1","action":"mute","actionLabel":"Comment muted","createdAt":"2026-10-20T00:00:00Z","reason":"spam",
                    "moderator":{"id":"m","username":"mod","displayName":"Mod","avatarUrl":null}}],
                  "counts":{"removed":2,"released":0,"cleared":1,"muted":1,"banned":0}},
                "reportsAbout":{"total":3,"open":1,"rows":[{"id":"r1","reason":"rude","createdAt":"2026-10-20T00:00:00Z","resolvedAt":null,
                  "reportedBy":null,"comment":{"id":"c1","body":"x","status":"visible","threadId":"t","author":null}}]},
                "reportsBy":{"total":0,"open":0,"rows":[]},
                "recentComments":{"rows":[{"id":"c1","body":"x","status":"visible","createdAt":"2026-10-20T00:00:00Z"}],"total":1},
                "commentCounts":{"all":5,"visible":3,"held":1,"removed":1,"deleted":0}}"""
            val (transport, repository) = repository { FakeHttpTransport.ok(json) }

            val detail = (repository.account("tok", "ann smith") as Outcome.Success).value

            assertEquals("https://boundless.moe/api/app/admin/panel/users/ann%20smith", transport.requests.single().url)
            assertEquals("ann@x.y", detail.email)
            assertEquals(4, detail.level)
            assertEquals(true, detail.standing?.mutedNow)
            assertEquals(2, detail.standing?.removed)
            assertEquals(
                "Comment muted",
                detail.standing
                    ?.lastActions
                    ?.single()
                    ?.label,
            )
            assertEquals(1, detail.reportsAbout.open)
            assertEquals(
                "c1",
                detail.reportsAbout.rows
                    .single()
                    .comment
                    ?.id,
            )
            assertEquals(1, detail.recentComments.size)
            assertEquals(5, detail.commentCounts?.all)
        }

    @Test
    fun `the overview folds the thirty day totals in`() =
        runTest {
            val (_, repository) =
                repository {
                    FakeHttpTransport.ok(
                        """{"openReports":9,"openReportedComments":3,"held":2,"banned":1,"muted":4,
                        "lastThirtyDays":{"removed":5,"released":1,"cleared":6,"muted":2,"banned":1,"lifted":3}}""",
                    )
                }

            val overview = (repository.overview("tok") as Outcome.Success).value

            assertEquals(PanelOverview(9, 3, 2, 1, 4, 5, 1, 6, 2, 1, 3), overview)
        }
}
