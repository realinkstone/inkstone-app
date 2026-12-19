package moe.boundless.core.preferences

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pictures the reader picked: moved into place under a new name each time, the list of whose is whose, and what a reset removes. */
class FileCustomCoversTest {
    private val fs = FileSystem.SYSTEM
    private val base: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-covers-${Random.nextLong().toULong()}"
    private val root: Path = base / "covers"
    private var now = 1_000L
    private val covers = FileCustomCovers(MemoryPreferencesStore(), root, fs, Dispatchers.Unconfined, clock = { now })
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")

    @AfterTest
    fun cleanUp() {
        runCatching { fs.deleteRecursively(base) }
    }

    private fun picture(
        name: String,
        text: String = "jpeg",
    ): Path {
        fs.createDirectories(base)
        return (base / name).also { path -> fs.write(path) { writeUtf8(text) } }
    }

    private fun filesOf(): List<String> =
        fs
            .listOrNull(root)
            .orEmpty()
            .map { it.name }
            .sorted()

    @Test
    fun `a picked picture is moved into the folder and shows as a file address`() =
        runTest {
            val source = picture("pick.jpg", "abc")

            assertIs<Outcome.Success<Unit>>(covers.adopt(a, source.toString()))

            val address = covers.covers.first().getValue("ext:a")
            assertTrue(address.startsWith("file://"))
            val file = address.removePrefix("file://")
            assertEquals("abc", fs.read(file.toPath()) { readUtf8() })
            assertFalse(fs.exists(source))
            assertEquals(1, filesOf().size)
        }

    @Test
    fun `a second picture gets a new name and the old file goes`() =
        runTest {
            covers.adopt(a, picture("one.jpg", "1").toString())
            val first = covers.covers.first().getValue("ext:a")
            now = 2_000L

            covers.adopt(a, picture("two.jpg", "22").toString())

            val second = covers.covers.first().getValue("ext:a")
            assertNotEquals(first, second)
            assertEquals(1, filesOf().size)
            assertFalse(fs.exists(first.removePrefix("file://").toPath()))
        }

    @Test
    fun `reset removes the cover and its file and leaves a title with none alone`() =
        runTest {
            covers.adopt(a, picture("one.jpg").toString())
            covers.adopt(b, picture("two.jpg").toString())

            covers.reset(a)
            covers.reset(SeriesRef("ext", "never"))

            assertEquals(setOf("ext:b"), covers.covers.first().keys)
            assertEquals(1, filesOf().size)
        }

    @Test
    fun `carry copies the cover to another title and keeps the first`() =
        runTest {
            covers.adopt(a, picture("one.jpg", "pic").toString())

            covers.carry(a, b)

            val all = covers.covers.first()
            assertEquals(setOf("ext:a", "ext:b"), all.keys)
            assertNotEquals(all.getValue("ext:a"), all.getValue("ext:b"))
            assertEquals("pic", fs.read(all.getValue("ext:b").removePrefix("file://").toPath()) { readUtf8() })
            assertEquals(2, filesOf().size)
        }

    @Test
    fun `carry from a title with no cover does nothing`() =
        runTest {
            covers.carry(a, b)

            assertTrue(covers.covers.first().isEmpty())
        }

    @Test
    fun `a picture that is not there fails and keeps the old cover`() =
        runTest {
            covers.adopt(a, picture("one.jpg").toString())
            val before = covers.covers.first()

            val result = covers.adopt(a, (base / "missing.jpg").toString())

            assertIs<Outcome.Failure>(result)
            assertEquals(before, covers.covers.first())
            assertEquals(1, filesOf().size)
        }

    @Test
    fun `titles whose keys differ only by punctuation never share a file`() =
        runTest {
            covers.adopt(SeriesRef("ext", "x:y"), picture("one.jpg", "1").toString())
            covers.adopt(SeriesRef("ext", "x_y"), picture("two.jpg", "2").toString())

            assertEquals(2, filesOf().size)
            assertEquals(
                2,
                covers.covers
                    .first()
                    .values
                    .toSet()
                    .size,
            )
        }

    @Test
    fun `the size is the bytes of the files`() =
        runTest {
            assertEquals(0L, covers.sizeBytes())
            covers.adopt(a, picture("one.jpg", "12345").toString())
            covers.adopt(b, picture("two.jpg", "123").toString())

            assertEquals(8L, covers.sizeBytes())
            assertNull(covers.covers.first()["ext:none"])
        }
}
