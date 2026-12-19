package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.preferences.reader.ReaderSettingsJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** `reading_preferences_store_v1`: the whole reader document, through the code that already reads and writes it. */
class ReadingBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("reading_preferences_store_v1")

    private val settings =
        ReaderSettings(
            comics = ReaderSettings().comics.copy(readingMode = ComicReadingMode.PagedRtl, brightness = 40.0, fullScreen = false),
            novels = ReaderSettings().novels.copy(font = NovelFont.Serif, fontSize = 120.0),
            readingModeOverrides = mapOf("ext" to ComicReadingMode.LongStripWithGaps),
            titleReadingModeOverrides = mapOf("ext|manga" to ComicReadingMode.PagedLtr),
        )

    private fun bytes(document: JsonObject): String = Json.encodeToString(JsonObject.serializer(), document)

    @Test
    fun `the adapter is filed under reading preferences`() {
        assertEquals(BackupSectionId.ReadingPreferences, blob.section)
    }

    @Test
    fun `a fresh store reads the default document`() =
        runTest {
            assertEquals(ReaderSettingsJson.documentOf(ReaderSettings()), blob.read())
        }

    @Test
    fun `the document is identical bytes after a round trip`() =
        runTest {
            val document = ReaderSettingsJson.documentOf(settings)

            assertIs<Outcome.Success<Unit>>(blob.write(document))

            assertEquals(bytes(document), bytes(checkNotNull(blob.read())))
            assertEquals(settings, harness.reader.settings.first())
        }

    @Test
    fun `the document of a Dart text reaches the store`() =
        runTest {
            blob.write(parse("""{"comics":{"readingMode":"pagedRtl","brightness":40},"novels":{"font":"serif"}}"""))

            val stored = harness.reader.settings.first()
            assertEquals(ComicReadingMode.PagedRtl, stored.comics.readingMode)
            assertEquals(40.0, stored.comics.brightness)
            assertEquals(NovelFont.Serif, stored.novels.font)
        }

    @Test
    fun `a top level member the document lacks survives`() =
        runTest {
            val document = JsonObject(ReaderSettingsJson.documentOf(settings) + ("fromTheFuture" to parse("""{"on":true}""")))

            blob.write(document)

            assertEquals(document, blob.read())
            assertEquals(settings, harness.reader.settings.first())
        }
}
