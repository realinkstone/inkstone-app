package moe.boundless.data.backup.importers.mihon

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.format.at
import moe.boundless.data.backup.importers.proto.TestProtoWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The converted file as the restore reads it, for the fixture of the Dart `foreign_import_restore_test`: two library
 * titles in one category, one with read chapters, history and a tracker link, plus things with no home. The restore rules
 * themselves (the imported category, the history cap, idempotence) belong to the engine over the real ports.
 */
class MihonRestoreShapeTest {
    private val extensionId = "mihon-$ASURA"

    private fun chapter(
        url: String,
        name: String,
        number: Float,
        read: Boolean,
    ) = TestProtoWriter()
        .string(1, url)
        .string(2, name)
        .boolean(4, read)
        .float(9, number)

    private fun fixture(): ByteArray {
        val roleplayer =
            TestProtoWriter()
                .varint(1, ASURA)
                .string(2, "/series/roleplayer")
                .string(3, "Roleplayer")
                .varint(8, 1)
                .varint(13, 1784069183627L)
                .message(16, chapter("/series/roleplayer/1", "Chapter 1", 1f, true))
                .message(16, chapter("/series/roleplayer/2", "Chapter 2", 2f, true))
                .message(16, chapter("/series/roleplayer/3", "Chapter 3", 3f, false))
                .varint(17, 4)
                .message(18, TestProtoWriter().varint(1, 2).varint(100, 105778))
                .message(104, TestProtoWriter().string(1, "/series/roleplayer/2").varint(2, 1784102719368L).varint(3, 191112))
        val other =
            TestProtoWriter()
                .varint(1, ASURA)
                .string(2, "/series/other")
                .string(3, "Other")
                .varint(13, 1784069183627L)
        return TestProtoWriter()
            .message(1, roleplayer)
            .message(1, other)
            .message(2, TestProtoWriter().string(1, "Isekai").varint(2, 4))
            .message(101, TestProtoWriter().string(1, "Asura Scans").varint(2, ASURA))
            .message(106, TestProtoWriter().string(1, "https://repo.example"))
            .build()
    }

    @Test
    fun theTitlesAreOnTheImportedSourceWithTheirLabelCountAndCategory() {
        converting(fixture()) { c ->
            assertEquals(2, c.library.size)
            assertEquals(setOf(extensionId), c.library.map { it.series.sourceId }.toSet())
            val roleplayer = c.library.first { it.title == "Roleplayer" }
            assertEquals("/series/roleplayer", roleplayer.series.mangaId)
            assertEquals("Asura Scans", roleplayer.sourceLabel)
            assertEquals(3, roleplayer.knownChapterCount)
            assertEquals("Ongoing", roleplayer.status)
            val category = c.categories.single().category
            assertEquals("Isekai", category.name)
            assertEquals(listOf(category.id), roleplayer.categoryIds.toList())
            assertTrue(
                c.library
                    .first { it.title == "Other" }
                    .categoryIds
                    .isEmpty(),
            )
        }
    }

    @Test
    fun whatWasReadIsKeptByChapterIdAndByChapterNumber() {
        converting(fixture()) { c ->
            val roleplayer = SeriesRef(extensionId, "/series/roleplayer")
            val marks = c.readMarks.single()
            assertEquals(roleplayer, marks.series)
            assertEquals(listOf("/series/roleplayer/1", "/series/roleplayer/2"), marks.chapterIds)
            val numbers = c.readNumbers.single()
            assertEquals(roleplayer, numbers.series)
            assertEquals(listOf(1000L, 2000L), numbers.numberKeys)
        }
    }

    @Test
    fun theHistoryRowKeepsItsReadingTimeAndWhenItWasRead() {
        converting(fixture()) { c ->
            val entry = c.history.single()
            assertEquals("/series/roleplayer/2", entry.chapterId)
            assertEquals("Chapter 2", entry.chapterLabel)
            assertEquals(191112L, entry.timeReadMs)
            assertEquals(at("2026-07-15T08:05:19.368Z"), entry.timestampEpochMillis)
        }
    }

    @Test
    fun theTrackerLinkIsKeptForTheRestoreToStore() {
        converting(fixture()) { c ->
            val link = c.links.single()
            assertEquals(SeriesRef(extensionId, "/series/roleplayer"), link.series)
            assertEquals("anilist", link.tracker)
            assertEquals("105778", link.trackerMediaId)
        }
    }

    @Test
    fun theHeaderNamesTheAppAndTheFileCarriesWhatItLeftOut() {
        converting(fixture()) { c ->
            assertEquals("Mihon", c.header.importSource)
            assertEquals(listOf("1 extension repos"), c.fileNotes)
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun theOriginIsMihonSoTheSectionsDialogSaysSo() {
        assertEquals(BackupOrigin.Mihon, MihonImporter().origin)
    }
}
