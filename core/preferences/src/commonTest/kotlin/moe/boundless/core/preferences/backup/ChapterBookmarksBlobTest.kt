package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.preferences.ChapterStarsJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `chapter_bookmarks_store_v1`: the stars merge in by chapter and time, and stars a restore left in the retained blobs are taken over. */
class ChapterBookmarksBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("chapter_bookmarks_store_v1")
    private val m = SeriesRef("ext", "m")
    private val key = "chapter_bookmarks_store_v1"

    @Test
    fun `the adapter is filed under the library`() {
        assertEquals(BackupSectionId.LibraryAndCategories, blob.section)
    }

    @Test
    fun `a fresh store reads an empty document`() =
        runTest {
            assertEquals(0, blob.read()!!.size)
        }

    @Test
    fun `a restore into an empty store brings the stars back`() =
        runTest {
            val result = blob.write(parse("""{"ext|m":["a","b"],"_stamps":{"ext|m":{"a":10,"b":11}}}"""))

            assertIs<Outcome.Success<Unit>>(result)
            val stars = harness.bookmarks.stars.first()
            assertTrue(stars.isStarred(m, "a"))
            assertTrue(stars.isStarred(m, "b"))
            assertEquals(parse("""{"ext|m":["a","b"],"_stamps":{"ext|m":{"a":10,"b":11}}}"""), blob.read())
        }

    @Test
    fun `a restore keeps a newer unstar and adds the stars of the file`() =
        runTest {
            harness.bookmarks.update { it.setStarred(m, listOf("a"), true, now = 5).setStarred(m, listOf("a"), false, now = 50) }

            blob.write(parse("""{"ext|m":["a","far"],"_stamps":{"ext|m":{"a":10,"far":20}}}"""))

            val stars = harness.bookmarks.stars.first()
            assertEquals(setOf("far"), stars.starredIn(m))
        }

    @Test
    fun `stars a restore left in the retained blobs are taken over at the first read`() =
        runTest {
            harness.retained.put(key, parse("""{"ext|m":["kept"],"_stamps":{"ext|m":{"kept":3}}}"""))

            val stars = harness.bookmarks.stars.first()

            assertTrue(stars.isStarred(m, "kept"))
            assertNull(harness.retained.get(key))
            assertTrue(ChapterStarsJson.decode(blob.read()!!).isStarred(m, "kept"))
        }

    @Test
    fun `an edit made before the first read still finds the retained stars`() =
        runTest {
            harness.retained.put(key, parse("""{"ext|m":["kept"],"_stamps":{"ext|m":{"kept":3}}}"""))

            harness.bookmarks.update { it.setStarred(m, listOf("added"), true, now = 9) }

            assertEquals(
                setOf("kept", "added"),
                harness.bookmarks.stars
                    .first()
                    .starredIn(m),
            )
        }
}
