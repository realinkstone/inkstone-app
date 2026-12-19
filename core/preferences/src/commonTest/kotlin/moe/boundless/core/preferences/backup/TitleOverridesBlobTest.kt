package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.preferences.TitleOverrideJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** `title_override_store_v1`: overrides merge in by title and time, and ones a restore left in the retained blobs are taken over. */
class TitleOverridesBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("title_override_store_v1")
    private val m = SeriesRef("ext", "m")
    private val key = "title_override_store_v1"

    @Test
    fun `the adapter is filed under Other Settings`() {
        assertEquals(BackupSectionId.OtherSettings, blob.section)
    }

    @Test
    fun `a fresh store reads an empty document`() =
        runTest {
            assertEquals(parse("""{"titles":{}}"""), blob.read())
        }

    @Test
    fun `a restore into an empty store brings the overrides back in the Flutter shape`() =
        runTest {
            val file = parse("""{"titles":{"ext:m":{"title":"Mine","rating":"mature","updatedAt":10}}}""")

            assertIs<Outcome.Success<Unit>>(blob.write(file))

            val overrides = harness.titleOverrides.overrides.first()
            assertEquals("Mine", overrides.displayTitle(m, "-"))
            assertEquals(ContentRating.Mature, overrides.ratingOf(m))
            assertEquals(file, blob.read())
        }

    @Test
    fun `a restore never replaces an override edited here since the file was written`() =
        runTest {
            harness.titleOverrides.update { it.setDetails(m, "Local", null, now = 50) }

            blob.write(parse("""{"titles":{"ext:m":{"title":"Older","updatedAt":10},"ext:n":{"title":"Other","updatedAt":10}}}"""))

            val overrides = harness.titleOverrides.overrides.first()
            assertEquals("Local", overrides.displayTitle(m, "-"))
            assertEquals("Other", overrides.displayTitle(SeriesRef("ext", "n"), "-"))
        }

    @Test
    fun `overrides a restore left in the retained blobs are taken over at the first read`() =
        runTest {
            harness.retained.put(key, parse("""{"titles":{"ext:m":{"rating":"restricted","updatedAt":3}}}"""))

            val overrides = harness.titleOverrides.overrides.first()

            assertEquals(ContentRating.Restricted, overrides.ratingOf(m))
            assertNull(harness.retained.get(key))
            assertEquals(ContentRating.Restricted, TitleOverrideJson.decode(blob.read()!!).ratingOf(m))
        }

    @Test
    fun `an edit made before the first read still finds the retained overrides`() =
        runTest {
            harness.retained.put(key, parse("""{"titles":{"ext:m":{"title":"Kept","updatedAt":3}}}"""))

            harness.titleOverrides.update { it.setDetails(SeriesRef("ext", "n"), "Added", null, now = 9) }

            val overrides = harness.titleOverrides.overrides.first()
            assertEquals("Kept", overrides.displayTitle(m, "-"))
            assertEquals("Added", overrides.displayTitle(SeriesRef("ext", "n"), "-"))
        }
}
