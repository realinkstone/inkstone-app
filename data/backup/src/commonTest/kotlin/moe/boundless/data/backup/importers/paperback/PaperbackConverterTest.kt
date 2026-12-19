package moe.boundless.data.backup.importers.paperback

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.format.at
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportProbe
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Dart `paperback_archive_converter_test`, behavior for behavior, over the file the converter writes. */
class PaperbackConverterTest {
    private fun series(
        mangaId: String,
        sourceId: String = "paperback-asurascans",
    ) = SeriesRef(sourceId, mangaId)

    @Test
    fun theSourceIdIsLowerCaseAndFreeOfIdSeparators() {
        assertEquals("paperback-asurascans", PaperbackSchema.extensionId("AsuraScans"))
        assertEquals("paperback-xcalibrscans", PaperbackSchema.extensionId("xCalibrScans"))
        assertEquals("paperback-foo_bar_baz_1", PaperbackSchema.extensionId("Foo Bar:Baz|1"))
    }

    @Test
    fun claimsOnlyAZipAndIsPaperback() {
        val importer = PaperbackImporter()
        assertEquals(BackupOrigin.Paperback, importer.origin)
        assertTrue(importer.claims(ImportProbe(ImportContainerKind.Zip)))
        assertFalse(importer.claims(ImportProbe(ImportContainerKind.Protobuf)))
        assertFalse(importer.claims(ImportProbe(ImportContainerKind.Json)))
    }

    @Test
    fun turnsASavedTitleIntoALibraryItemOnAPaperbackSource() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1", tabs = listOf(tab("T-b", "Second", 5), tab("T-a", "First", 1)))),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "noble-lady", "I1")),
                infos =
                    dictionary(
                        "I1" to
                            info(
                                "I1",
                                titles = listOf("Noble Lady", "Other Name: Reformed"),
                                image = "https://cdn.example/noble.webp",
                                status = "ongoing",
                                tags =
                                    listOf(
                                        tagGroup("genres", "Action", "Fantasy"),
                                        tagGroup("Tags", "action", "Regression"),
                                        tagGroup("Authors", "Someone"),
                                    ),
                            ),
                    ),
                chapters =
                    dictionary(
                        "c1" to chapter("c1", "S1", "1"),
                        "c2" to chapter("c2", "S1", "2", number = 2.0),
                    ),
            )
        convertingArchive(bytes) { c ->
            assertEquals("Paperback", c.header.importSource)
            assertEquals(NOW, c.header.exportedAtEpochMillis)
            val item = c.library.single()
            assertEquals(series("noble-lady"), item.series)
            assertEquals("AsuraScans", item.sourceLabel)
            assertEquals("Noble Lady", item.title)
            assertEquals("https://cdn.example/noble.webp", item.coverUrl)
            assertEquals(listOf("Action", "Fantasy", "Regression"), item.genres)
            assertEquals("ongoing", item.status)
            assertEquals(2, item.knownChapterCount)
            assertEquals(0, item.newChapterCount)
            assertEquals(at("2025-01-01T00:00:00.000Z"), item.addedAtEpochMillis)
            assertEquals(item.addedAtEpochMillis, item.updatedAtEpochMillis)
            assertNull(item.contentRating)
            // The tabs become shelves in the order of their sort order, and the title is on both.
            assertEquals(listOf("First", "Second"), c.categories.map { it.category.name })
            assertEquals(listOf(0, 1), c.categories.map { it.category.sortOrder })
            assertEquals(setOf("paperback-tab-T-a", "paperback-tab-T-b"), item.categoryIds)
            assertEquals(0, c.skippedWhileReading())
        }
    }

    @Test
    fun aTitleWithNoBookmarkDateIsAddedNow() {
        val row = libraryRow("L1", "S1", bookmarked = 0.0)
        val bytes =
            archive(
                library = dictionary("L1" to row),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
                infos = dictionary("I1" to info("I1")),
            )
        convertingArchive(bytes) { c -> assertEquals(NOW, c.library.single().addedAtEpochMillis) }
    }

    @Test
    fun keepsAHentaiTitleRestrictedAndFoldsATitleWrittenTwice() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1")),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
                infos = dictionary("I1" to info("I1", titles = listOf("Solo LevelingSolo Leveling"), hentai = true)),
            )
        convertingArchive(bytes) { c ->
            val item = c.library.single()
            assertEquals("Solo Leveling", item.title)
            assertEquals(ContentRating.Restricted, item.contentRating)
        }
    }

    @Test
    fun aSecondSourceOfTheSameTitleIsNotAnotherTitleAndIsLinked() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1", secondary = listOf("S2"))),
                sources =
                    dictionary(
                        "S1" to sourceManga("S1", "AsuraScans", "a", "I1"),
                        "S2" to sourceManga("S2", "MangaDex", "b", "I2"),
                    ),
                infos = dictionary("I1" to info("I1"), "I2" to info("I2")),
            )
        convertingArchive(bytes) { c ->
            assertEquals(listOf(series("a")), c.library.map { it.series })
            assertEquals(
                """[{"extensionId":"paperback-mangadex","mangaId":"b","sourceLabel":"MangaDex"}]""",
                c.libraryRecords.single().linkedSourcesJson,
            )
        }
    }

    @Test
    fun listsATitleOnceWhenTwoSavedRowsPointAtItAndCountsChaptersOfThatTitleOnly() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1"), "L2" to libraryRow("L2", "S1"), "L3" to libraryRow("L3", "S3")),
                sources =
                    dictionary(
                        "S1" to sourceManga("S1", "AsuraScans", "a", "I1"),
                        "S3" to sourceManga("S3", "AsuraScans", "c", "I3"),
                    ),
                infos = dictionary("I1" to info("I1", titles = listOf("A")), "I3" to info("I3", titles = listOf("C"))),
                chapters =
                    dictionary(
                        "c1" to chapter("c1", "S1", "1"),
                        "c2" to chapter("c2", "S1", "2"),
                        "c3" to chapter("c3", "S3", "1"),
                    ),
            )
        convertingArchive(bytes) { c ->
            assertEquals(listOf("A", "C"), c.library.map { it.title })
            assertEquals(listOf(2, 1), c.library.map { it.knownChapterCount })
        }
    }

    @Test
    fun recordsCompletedChaptersAsReadByIdAndByNumberAndHiddenOnesStayReadButLeaveHistory() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1")),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
                infos = dictionary("I1" to info("I1", titles = listOf("A"))),
                chapters =
                    dictionary(
                        "c1" to chapter("c1", "S1", "ch-1", number = 1.0),
                        "c2" to chapter("c2", "S1", "ch-2", number = 2.5),
                        "c3" to chapter("c3", "S1", "ch-3", number = 3.0),
                        "c4" to chapter("c4", "S1", "ch-sp", number = null),
                    ),
                markerShards =
                    listOf(
                        dictionary(
                            "m1" to marker("c1"),
                            "m2" to marker("c2", hidden = true),
                            "m3" to marker("c3", completed = false, lastPage = 4),
                        ),
                        dictionary("m4" to marker("c4")),
                    ),
            )
        convertingArchive(bytes) { c ->
            val read = c.readMarks.single()
            assertEquals(series("a"), read.series)
            assertEquals(setOf("ch-1", "ch-2", "ch-sp"), read.chapterIds.toSet())
            assertEquals(
                setOf(1000L, 2500L),
                c.readNumbers
                    .single()
                    .numberKeys
                    .toSet(),
            )
            assertContains(c.report.notes, "1 page positions in unfinished chapters")
            assertContains(c.report.notes, "1 read chapters with no chapter number, which Library Migration cannot carry over")
        }
    }

    @Test
    fun keepsTheChapterEachTitleWasReadToLastAsItsOneHistoryRow() {
        val earlier = JAN_2025 + 100
        val later = JAN_2025 + 5_000
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1"), "L2" to libraryRow("L2", "S2")),
                sources =
                    dictionary(
                        "S1" to sourceManga("S1", "AsuraScans", "a", "I1"),
                        "S2" to sourceManga("S2", "AsuraScans", "b", "I2"),
                    ),
                infos =
                    dictionary(
                        "I1" to info("I1", titles = listOf("A"), image = "https://cdn.example/a.webp"),
                        "I2" to info("I2", titles = listOf("B")),
                    ),
                chapters =
                    dictionary(
                        "c1" to chapter("c1", "S1", "a-1", number = 1.0, name = "The Start"),
                        "c2" to chapter("c2", "S1", "a-2", number = 2.5),
                        "c3" to chapter("c3", "S2", "b-1", number = 1.0),
                    ),
                markerShards =
                    listOf(
                        dictionary(
                            "m1" to marker("c1", time = earlier),
                            "m2" to marker("c2", completed = false, lastPage = 3, totalPages = 10, time = later),
                            "m3" to marker("c3", time = earlier),
                        ),
                    ),
            )
        convertingArchive(bytes) { c ->
            assertEquals(2, c.history.size)
            val a = c.history.single { it.title == "A" }
            assertEquals("a-2", a.chapterId)
            assertEquals("Chapter 2.5", a.chapterLabel)
            assertEquals(2.5, a.chapterNumber)
            assertEquals(0.3, a.progressFraction, 1e-9)
            assertEquals(at("2025-01-01T01:23:20.000Z"), a.timestampEpochMillis)
            assertEquals(a.timestampEpochMillis, a.updatedAtEpochMillis)
            assertEquals("https://cdn.example/a.webp", a.coverUrl)
            assertEquals("AsuraScans", a.sourceLabel)
            assertFalse(a.isNovel)
            val b = c.history.single { it.title == "B" }
            assertEquals(1.0, b.progressFraction)
            assertContains(c.report.notes, "1 older history rows (the latest chapter of each title is kept)")
        }
    }

    @Test
    fun notesSavedTitlesThatCarryTrackerLinks() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1", tracked = true)),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
                infos = dictionary("I1" to info("I1")),
            )
        convertingArchive(bytes) { c ->
            assertContains(c.report.notes, "1 titles with tracker links, which the archive holds no ids for")
        }
    }

    @Test
    fun aTitleWithNoTitleTextFallsBackToItsMangaId() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1")),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "the-id", "I1")),
                infos = dictionary("I1" to info("I1", titles = listOf("  "))),
            )
        convertingArchive(bytes) { c -> assertEquals("the-id", c.library.single().title) }
    }

    @Test
    fun aSavedRowWhoseSourceIsMissingIsUnreadable() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "gone")),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
            )
        convertingArchive(bytes) { c ->
            assertTrue(c.library.isEmpty())
            assertContains(c.report.notes, "1 unreadable entries")
        }
    }

    @Test
    fun entriesInAFolderAreFoundToo() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1")),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
                infos = dictionary("I1" to info("I1", titles = listOf("A"))),
                folder = "backup/",
            )
        convertingArchive(bytes) { c -> assertEquals(listOf("A"), c.library.map { it.title }) }
    }

    @Test
    fun aZipWithoutThePaperbackEntriesIsRefused() {
        convertingArchive(zipOf(mapOf("notes.txt" to "hello".encodeToByteArray()))) { c ->
            assertEquals(AppError.InvalidInput(PaperbackMessages.NOT_AN_ARCHIVE), assertIs<Outcome.Failure>(c.outcome).error)
            assertTrue(c.leftOver.isEmpty(), "left ${c.leftOver}")
        }
    }

    @Test
    fun bytesThatAreNotAZipAreRefused() {
        convertingArchive("this is not a zip at all".encodeToByteArray()) { c ->
            assertEquals(AppError.InvalidInput(PaperbackMessages.NOT_A_ZIP), assertIs<Outcome.Failure>(c.outcome).error)
        }
    }

    @Test
    fun namesTheEntryThatIsDamaged() {
        val entries =
            mapOf(
                PaperbackSchema.ENTRY_LIBRARY to "{}".encodeToByteArray(),
                PaperbackSchema.ENTRY_SOURCE_MANGA to """{"S1": {"sourceId": """.encodeToByteArray(),
            )
        convertingArchive(zipOf(entries)) { c ->
            assertEquals(
                AppError.InvalidInput(PaperbackMessages.damaged(PaperbackSchema.ENTRY_SOURCE_MANGA)),
                assertIs<Outcome.Failure>(c.outcome).error,
            )
            assertTrue(c.leftOver.isEmpty())
        }
    }

    @Test
    fun anEntryOverTheSizeCapIsTooLarge() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1")),
                sources =
                    dictionary("S1" to sourceManga("S1", "A", "a", "I1")),
            )
        convertingArchive(bytes, maxEntryBytes = 20) { c ->
            val failure = assertIs<Outcome.Failure>(c.outcome).error
            assertTrue(failure.message.endsWith("is too large."), failure.message)
        }
    }

    @Test
    fun aCancelledImportStopsAndIsNotAFailureValue() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1")),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
            )
        assertFailsWith<CancellationException> { convertingArchive(bytes, active = { false }) { error("not reached") } }
    }

    @Test
    fun theSameArchiveConvertsToTheSameRecordsEveryTime() {
        val bytes =
            archive(
                library = dictionary("L1" to libraryRow("L1", "S1", tabs = listOf(tab("T", "Tab", 0)))),
                sources = dictionary("S1" to sourceManga("S1", "AsuraScans", "a", "I1")),
                infos = dictionary("I1" to info("I1", titles = listOf("A"))),
                chapters = dictionary("c1" to chapter("c1", "S1", "1")),
                markerShards = listOf(dictionary("m1" to marker("c1"))),
            )
        var first: List<Any> = emptyList()
        convertingArchive(bytes) { c -> first = listOf(c.library, c.categories, c.history, c.readMarks, c.readNumbers, c.fileNotes) }
        convertingArchive(bytes) { c ->
            assertEquals(first, listOf(c.library, c.categories, c.history, c.readMarks, c.readNumbers, c.fileNotes))
        }
    }
}
