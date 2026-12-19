package moe.boundless.data.comments

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val POSTED =
    """{"id":"c9","parentId":"c1","depth":1,"body":"hello","isSpoiler":true,"chapterLabel":"Ch. 3","status":"visible",
   "createdAt":"2026-10-02T10:00:00Z","blockedAuthor":false,"score":0,"viewerVote":1,"reactions":[]}"""

class CommentWritesTest {
    private fun repository(handler: suspend (TransportRequest) -> Outcome<TransportResponse>) =
        FakeHttpTransport(handler).let {
            it to
                HttpCommentsRepository(it, userAgent = "Test/1.0")
        }

    @Test
    fun `a post sends the draft with the bearer token and returns the stored comment`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok(POSTED) }

            val result =
                repository.post("tok", CommentDraft("t1", "c1", "hello", isSpoiler = true, chapterLabel = "Ch. 3", chapterNumber = 3.0))

            val request = transport.requests.single()
            assertEquals("POST", request.method)
            assertEquals("https://boundless.moe/api/app/comments", request.url)
            assertEquals("Bearer tok", request.headers["Authorization"])
            for (part in listOf("\"threadId\":\"t1\"", "\"parentId\":\"c1\"", "\"isSpoiler\":true", "\"chapterNumber\":3.0")) {
                assertTrue(request.body!!.contains(part), part)
            }
            assertTrue("rating" !in request.body!! && "gifUrl" !in request.body!!, "what was not given is not sent")
            val comment = (result as Outcome.Success).value
            assertEquals("c9", comment.id)
            assertEquals(1, comment.viewerVote)
        }

    @Test
    fun `a refused post says why`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("""{"error":"This thread is locked."}""", 403) }

            val result = repository.post("tok", CommentDraft("t1", null, "hello")) as Outcome.Failure

            assertEquals(AppError.Http(403, "This thread is locked."), result.error)
        }

    @Test
    fun `a vote sends its value and taking it back is an unvote`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok("", 204) }

            assertEquals(Outcome.Success(Unit), repository.vote("tok", "c1", -1))
            assertEquals(Outcome.Success(Unit), repository.vote("tok", "c1", null))

            val (vote, unvote) = transport.requests
            assertEquals("https://boundless.moe/api/app/comments/c1/vote", vote.url)
            assertTrue(vote.body!!.contains("\"value\":-1"))
            assertEquals("https://boundless.moe/api/app/comments/c1/unvote", unvote.url)
            assertEquals("Bearer tok", unvote.headers["Authorization"])
        }

    @Test
    fun `a reaction comes back as the comment's reactions as they now stand`() =
        runTest {
            val (transport, repository) =
                repository { FakeHttpTransport.ok("""{"reactions":[{"emoji":"🔥","count":3,"reacted":true},{"nope":1}]}""") }

            val added = (repository.react("tok", "c1", "🔥", add = true) as Outcome.Success).value
            repository.react("tok", "c1", "🔥", add = false)

            assertEquals(listOf(CommentReaction("🔥", 3, true)), added)
            assertTrue(transport.requests[0].url.endsWith("/comments/c1/react"))
            assertTrue(transport.requests[1].url.endsWith("/comments/c1/unreact"))
            assertTrue(transport.requests[0].body!!.contains("\"emoji\""))
        }

    @Test
    fun `delete report and block reach their routes with the token`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok("", 204) }

            repository.delete("tok", "c1")
            repository.report("tok", "c1", "spam")
            repository.block("tok", "u7", blocked = true)
            repository.block("tok", "u7", blocked = false)

            val requests = transport.requests
            assertEquals("DELETE", requests[0].method)
            assertTrue(requests[0].url.endsWith("/comments/c1"))
            assertTrue(requests[1].url.endsWith("/comments/c1/report") && requests[1].body!!.contains("\"reason\":\"spam\""))
            assertTrue(requests[2].url.endsWith("/users/u7/block"))
            assertTrue(requests[3].url.endsWith("/users/u7/unblock"))
            assertTrue(requests.all { it.headers["Authorization"] == "Bearer tok" })
        }

    @Test
    fun `a signed in read carries the token and a signed out one does not`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok("""{"comments":[]}""") }

            repository.comments("t1", accessToken = "tok")
            repository.comments("t1")

            assertEquals("Bearer tok", transport.requests[0].headers["Authorization"])
            assertTrue("Authorization" !in transport.requests[1].headers)
        }
}
