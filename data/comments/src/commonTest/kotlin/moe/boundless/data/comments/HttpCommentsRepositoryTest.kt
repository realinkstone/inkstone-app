package moe.boundless.data.comments

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val THREAD_JSON =
    """{"id":"t1","displayTitle":"Solo Swordmaster","coverUrl":"https://x/c.jpg",""" + """"medium":"manga","locked":false}"""

private const val COMMENTS_JSON = """{"comments":[
  {"id":"c1","parentId":null,"depth":0,"body":"first","isSpoiler":false,"chapterLabel":"Ch. 12","chapterNumber":12,
   "rating":null,"gifUrl":null,"status":"visible","createdAt":"2026-10-01T10:00:00.000Z","blockedAuthor":false,
   "author":{"id":"u1","username":"ann","displayName":"Ann","avatarUrl":"https://x/a.png","verified":true,"role":{"label":"Moderator"},"tags":[]},
   "score":4,"reactions":[{"emoji":"🔥","count":2,"reacted":false}],"unknownField":[1,2]},
  {"id":"c2","parentId":"c1","depth":1,"body":null,"isSpoiler":true,"chapterLabel":"Chapter 30","status":"deleted",
   "createdAt":"2026-10-01T11:00:00Z","blockedAuthor":false,"author":null},
  {"id":"broken"},
  "not an object"
]}"""

class HttpCommentsRepositoryTest {
    private val target = CommentTarget("alpha", "m1", "Solo Swordmaster", "manga", "https://x/c.jpg")

    private fun repository(
        handler: suspend (moe.boundless.core.network.TransportRequest) -> Outcome<moe.boundless.core.network.TransportResponse>,
    ) = FakeHttpTransport(handler).let { it to HttpCommentsRepository(it, userAgent = "Test/1.0") }

    @Test
    fun `the thread is asked with a POST that names the title and never sends a token`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok(THREAD_JSON) }

            val result = repository.thread(target)

            val request = transport.requests.single()
            assertEquals("POST", request.method)
            assertEquals("https://boundless.moe/api/app/comments/thread", request.url)
            assertEquals("Test/1.0", request.headers["User-Agent"])
            assertTrue("Authorization" !in request.headers)
            assertTrue(request.body!!.contains("\"mangaId\":\"m1\"") && request.body!!.contains("\"medium\":\"manga\""))
            assertEquals(CommentThread("t1", "Solo Swordmaster", "https://x/c.jpg", "manga", false), (result as Outcome.Success).value)
        }

    @Test
    fun `a thread a link names is read by its id with a GET and no token`() =
        runTest {
            val preview = """{"id":"t2","displayTitle":"Solo Swordmaster","coverUrl":null,"medium":"novel"}"""
            val (transport, repository) = repository { FakeHttpTransport.ok(preview) }

            val result = repository.preview("t1/x")

            val request = transport.requests.single()
            assertEquals("GET", request.method)
            assertEquals("https://boundless.moe/api/app/threads/t1%2Fx", request.url)
            assertTrue("Authorization" !in request.headers)
            // The id is the one the server answers with: a merged thread goes by the room it was merged into.
            assertEquals(CommentThread("t2", "Solo Swordmaster", null, "novel", false), (result as Outcome.Success).value)
        }

    @Test
    fun `a thread a link names that is gone is a failure with the server's words`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("""{"error":"Thread not found."}""", status = 404) }

            assertEquals(AppError.Http(404, "Thread not found."), (repository.preview("nope") as Outcome.Failure).error)
        }

    @Test
    fun `comments are read tolerantly and a row that cannot be read is left out`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok(COMMENTS_JSON) }

            val comments = (repository.comments("t1") as Outcome.Success).value

            assertEquals("GET", transport.requests.single().method)
            assertEquals("https://boundless.moe/api/app/comments/t1", transport.requests.single().url)
            assertEquals(listOf("c1", "c2"), comments.map { it.id })
            val first = comments[0]
            assertEquals(12.0, first.chapterNumber)
            assertEquals("Ann", first.author?.displayName)
            assertEquals("Moderator", first.author?.roleLabel)
            assertEquals(4, first.score)
            assertEquals(listOf(CommentReaction("🔥", 2, false)), first.reactions)
            val second = comments[1]
            assertEquals(null, second.body)
            assertEquals(30.0, second.chapterNumber, "read from the label when the server sent no number")
            assertEquals("deleted", second.status)
            assertEquals("c1", second.parentId)
            assertTrue(second.isSpoiler)
        }

    @Test
    fun `a thread id is kept out of the path`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok("""{"comments":[]}""") }

            repository.comments("a/b?c")

            assertEquals("https://boundless.moe/api/app/comments/a%2Fb%3Fc", transport.requests.single().url)
        }

    @Test
    fun `an error status is a failure that carries the server's message`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("""{"error":"Thread not found"}""", status = 404) }

            val failure = (repository.comments("nope") as Outcome.Failure).error

            assertEquals(AppError.Http(404, "Thread not found"), failure)
        }

    @Test
    fun `an error status with no message says the status`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("<html>", status = 502) }

            assertEquals(AppError.Http(502, "boundless.moe returned HTTP 502"), (repository.thread(target) as Outcome.Failure).error)
        }

    @Test
    fun `no response is a network failure`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.unreachable("offline") }

            assertIs<AppError.Network>((repository.comments("t1") as Outcome.Failure).error)
        }

    @Test
    fun `a page from the firewall in place of json is blocked not unreadable`() =
        runTest {
            val page = "<!DOCTYPE html><html><body>Unauthorized Access</body></html>"
            for (status in listOf(200, 401, 403)) {
                val (_, repository) = repository { FakeHttpTransport.ok(page, status = status) }

                assertEquals(AppError.Blocked(FIREWALL_MESSAGE), (repository.comments("t1") as Outcome.Failure).error, "status $status")
                assertEquals(AppError.Blocked(FIREWALL_MESSAGE), (repository.thread(target) as Outcome.Failure).error, "status $status")
            }
        }

    @Test
    fun `a rate limit is blocked whatever it says and a bare refusal too`() =
        runTest {
            val (_, limited) = repository { FakeHttpTransport.ok("""{"error":"Too many requests"}""", status = 429) }
            assertEquals(AppError.Blocked(FIREWALL_MESSAGE), (limited.comments("t1") as Outcome.Failure).error)

            val (_, bare) = repository { FakeHttpTransport.ok("", status = 403) }
            assertEquals(AppError.Blocked(FIREWALL_MESSAGE), (bare.comments("t1") as Outcome.Failure).error)

            val (_, typed) = repository { FakeHttpTransport.ok("denied", status = 200, headers = mapOf("content-type" to "text/html")) }
            assertEquals(AppError.Blocked(FIREWALL_MESSAGE), (typed.comments("t1") as Outcome.Failure).error)
        }

    @Test
    fun `a refusal that carries the API's own message is not taken for a firewall`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("""{"error":"Comments are closed"}""", status = 403) }

            assertEquals(AppError.Http(403, "Comments are closed"), (repository.comments("t1") as Outcome.Failure).error)
        }

    @Test
    fun `an answer that is not json or lacks the list is a parse failure`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("not json") }
            assertIs<AppError.Parse>((repository.comments("t1") as Outcome.Failure).error)

            val (_, withoutList) = repository { FakeHttpTransport.ok("""{"other":[]}""") }
            assertIs<AppError.Parse>((withoutList.comments("t1") as Outcome.Failure).error)

            val (_, withoutId) = repository { FakeHttpTransport.ok("""{"displayTitle":"x"}""") }
            assertIs<AppError.Parse>((withoutId.thread(target) as Outcome.Failure).error)
        }

    private val gifsJson =
        """{"next":"g:24","gifs":[
          {"id":"a","title":"cat","previewUrl":"https://x/a.webp","previewWidth":320,"previewHeight":240,"url":"https://x/a.gif"},
          {"id":"b","title":"","previewUrl":"","previewWidth":0,"previewHeight":0,"url":"https://x/b.gif"},
          {"id":"c","title":"no address"},
          "not an object"
        ]}"""

    @Test
    fun `the GIF picker asks with the token plus a limit and an encoded query and reads the page`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok(gifsJson) }

            val page = (repository.gifs("tok", "caf\u00e9 \uD83D\uDE02", cursor = "g:24") as Outcome.Success).value

            val request = transport.requests.single()
            assertEquals("GET", request.method)
            assertEquals("https://boundless.moe/api/app/gifs/search?limit=24&q=caf%C3%A9%20%F0%9F%98%82&pos=g%3A24", request.url)
            assertEquals("Bearer tok", request.headers["Authorization"])
            assertEquals("g:24", page.next)
            assertEquals(listOf("a", "b"), page.items.map { it.id }, "a GIF with no animated address is left out")
            assertEquals(GifItem("a", "cat", "https://x/a.webp", 320, 240, "https://x/a.gif"), page.items[0])
            assertEquals("https://x/b.gif", page.items[1].previewUrl, "a missing still falls back to the GIF itself")
        }

    @Test
    fun `an empty search asks for the popular GIFs and a last page has no cursor`() =
        runTest {
            val (transport, repository) = repository { FakeHttpTransport.ok("""{"next":null,"gifs":[]}""") }

            val page = (repository.gifs("tok", "  ") as Outcome.Success).value

            assertEquals("https://boundless.moe/api/app/gifs/search?limit=24", transport.requests.single().url)
            assertEquals(GifPage(emptyList(), null), page)
        }

    @Test
    fun `an account that may not animate is told so in the server's words`() =
        runTest {
            val (_, repository) =
                repository { FakeHttpTransport.ok("""{"error":"Animated GIFs are not available on this account."}""", status = 403) }

            assertEquals(
                AppError.Http(403, "Animated GIFs are not available on this account."),
                (repository.gifs("tok", "cat") as Outcome.Failure).error,
            )
        }

    @Test
    fun `a GIF answer without the list is a parse failure`() =
        runTest {
            val (_, repository) = repository { FakeHttpTransport.ok("""{"other":[]}""") }

            assertIs<AppError.Parse>((repository.gifs("tok", "cat") as Outcome.Failure).error)
        }
}
