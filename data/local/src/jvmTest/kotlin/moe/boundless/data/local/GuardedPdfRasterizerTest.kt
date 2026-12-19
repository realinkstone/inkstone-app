package moe.boundless.data.local

import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.InMemoryErrorLog
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuardedPdfRasterizerTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-pdf-guard").toString().toPath()
    private val state = temp / "pdf_guard"
    private val pdf = (temp / "book.pdf").also { fileSystem.write(it) { writeUtf8(WHOLE) } }
    private val log = InMemoryErrorLog()
    private val calls = ArrayList<String>()
    private val inner =
        object : PdfRasterizer {
            var markersDuringCall = -1

            override suspend fun pageCount(file: Path): Int? {
                calls += "count"
                markersDuringCall = fileSystem.list(state).count { it.name.startsWith("call-") }
                return 4
            }

            override suspend fun renderPage(
                file: Path,
                pageNumber: Int,
                maxDimension: Int,
            ): ByteArray? {
                calls += "page$pageNumber"
                return byteArrayOf(1)
            }
        }

    private companion object {
        const val WHOLE = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\nstartxref\n9\n%%EOF\n"
    }

    private fun guard(token: String) = GuardedPdfRasterizer(inner, state, log, fileSystem, token)

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private fun dieInside(token: String) {
        fileSystem.createDirectories(state)
        fileSystem.write(state / "call-$token-1") { writeUtf8(pdf.toString()) }
    }

    @Test
    fun `a call is marked while it runs and the marker is gone after`() =
        runTest {
            val guard = guard("a")

            assertEquals(4, guard.pageCount(pdf))

            assertEquals(1, inner.markersDuringCall)
            assertTrue(fileSystem.list(state).none { it.name.startsWith("call-") })
        }

    @Test
    fun `a pdf whose call never returned is refused at the next start and the others still work`() =
        runTest {
            dieInside("old")
            val other = (temp / "other.pdf").also { fileSystem.write(it) { writeUtf8(WHOLE) } }
            val guard = guard("new")

            assertNull(guard.pageCount(pdf))
            assertNull(guard.renderPage(pdf, 1, 100))
            assertEquals(4, guard.pageCount(other))
            assertEquals(listOf("count"), calls)
            assertTrue(log.entries.any { it.message.contains("book.pdf") })
        }

    @Test
    fun `the refusal survives another restart`() =
        runTest {
            dieInside("old")
            guard("one").pageCount(pdf)

            assertNull(guard("two").pageCount(pdf))
            assertFalse(calls.contains("count"))
        }

    @Test
    fun `refused pages come back as failures so a run stops`() =
        runTest {
            dieInside("old")
            val seen = ArrayList<Pair<Int, Boolean>>()

            guard("new").renderPages(pdf, 1, 10, 100) { page, jpeg ->
                seen += page to (jpeg != null)
                page < 3
            }

            assertEquals(listOf(1 to false, 2 to false, 3 to false), seen)
            assertTrue(calls.isEmpty())
        }

    @Test
    fun `trying the chapter again lifts the refusal`() =
        runTest {
            dieInside("old")
            val guard = guard("new")
            assertNull(guard.pageCount(pdf))

            guard.forgive(pdf)

            assertEquals(4, guard.pageCount(pdf))
            assertEquals(4, guard("later").pageCount(pdf))
        }

    @Test
    fun `a pdf that is cut short or is not a pdf is never handed to the renderer`() =
        runTest {
            val cut = (temp / "cut.pdf").also { fileSystem.write(it) { writeUtf8(WHOLE.take(30) + " ".repeat(40)) } }
            val text = (temp / "notes.pdf").also { fileSystem.write(it) { writeUtf8("this is not a pdf at all, just words ".repeat(3)) } }
            val tiny = (temp / "tiny.pdf").also { fileSystem.write(it) { writeUtf8("%PDF-") } }
            val guard = guard("a")

            assertNull(guard.pageCount(cut))
            assertNull(guard.renderPage(text, 1, 100))
            assertNull(guard.pageCount(tiny))
            assertEquals(4, guard.pageCount(pdf))
            assertEquals(listOf("count"), calls)
            assertEquals(3, log.entries.count { it.message.contains("looks damaged") })
            assertNull(guard.pageCount(cut))
            assertEquals(3, log.entries.count { it.message.contains("looks damaged") })
        }
}
