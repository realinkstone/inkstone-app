package moe.boundless.data.sources.runtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A chapter that is a book file: the resolver opens it, and when it cannot the source's own notice is what the reader sees. */
@OptIn(ExperimentalCoroutinesApi::class)
class InstalledSourceClientBookTest {
    private val withNotice =
        """{"pages":[],"text":"This chapter is a book.","book":{"url":"https://files.example/b.epub","headers":{"Cookie":"a=1"}}}"""
    private val noNotice = """{"pages":[],"book":{"url":"https://files.example/b.epub"}}"""
    private val opened = ChapterContent(emptyList(), null, "Chapter one.\n\nIt was a dark night.")

    private class Resolver(
        private val answer: Outcome<ChapterContent>,
    ) : BookResolver {
        val asked = mutableListOf<List<Any?>>()

        override suspend fun resolve(
            sourceId: String,
            mangaId: String,
            chapterId: String,
            book: BookFile,
        ): Outcome<ChapterContent> {
            asked += listOf(sourceId, mangaId, chapterId, book)
            return answer
        }
    }

    @Test
    fun `a book is opened by the resolver and the result is shown and cached`() =
        runTest {
            val resolver = Resolver(Outcome.Success(opened))
            val h = ClientHarness(this, respond = { _, _ -> resolved(withNotice) }, books = resolver)

            val content = h.client.chapterPages("m1", "c1").value()
            runCurrent()

            assertEquals(opened, content)
            val expected: List<List<Any?>> =
                listOf(
                    listOf(
                        "ext",
                        "m1",
                        "c1",
                        BookFile(
                            "https://files.example/b.epub",
                            mapOf("Cookie" to "a=1"),
                        ),
                    ),
                )
            assertEquals(expected, resolver.asked)
            assertEquals(listOf(Triple("ext", "m1", "c1") to opened), h.cache.writes)
        }

    @Test
    fun `a book that cannot be opened shows the source's notice and logs why and is not cached`() =
        runTest {
            val resolver = Resolver(Outcome.Failure(AppError.Http(403, "The book could not be downloaded (HTTP 403).")))
            val h = ClientHarness(this, respond = { _, _ -> resolved(withNotice) }, books = resolver)

            val content = h.client.chapterPages("m1", "c1").value()
            runCurrent()

            assertEquals(ChapterContent(emptyList(), null, "This chapter is a book."), content)
            assertTrue(h.cache.writes.isEmpty())
            assertTrue(h.log.entries.any { it.level == LogLevel.Warning && "HTTP 403" in it.message })
        }

    @Test
    fun `a book with no notice that cannot be opened fails with the reason`() =
        runTest {
            val resolver = Resolver(Outcome.Failure(AppError.Source("This device cannot open PDF books yet.")))
            val h = ClientHarness(this, respond = { _, _ -> resolved(noNotice) }, books = resolver)

            val error = h.client.chapterPages("m1", "c1").error()
            runCurrent()

            assertEquals(AppError.Source("This device cannot open PDF books yet."), error)
            assertTrue(h.cache.writes.isEmpty())
        }

    @Test
    fun `a graph with no resolver keeps the source's notice`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(withNotice) })

            val content = h.client.chapterPages("m1", "c1").value()

            assertEquals(ChapterContent(emptyList(), null, "This chapter is a book."), content)
        }

    @Test
    fun `a resolver that throws is a failure of the chapter and not a crash`() =
        runTest {
            val resolver =
                object : BookResolver {
                    override suspend fun resolve(
                        sourceId: String,
                        mangaId: String,
                        chapterId: String,
                        book: BookFile,
                    ): Outcome<ChapterContent> = error("boom")
                }
            val h = ClientHarness(this, respond = { _, _ -> resolved(noNotice) }, books = resolver)

            assertEquals(AppError.Source("boom"), h.client.chapterPages("m1", "c1").error())
        }
}
