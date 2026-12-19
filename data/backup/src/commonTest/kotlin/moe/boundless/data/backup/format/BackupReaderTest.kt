package moe.boundless.data.backup.format

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.json.JsonKind
import moe.boundless.data.backup.json.LS
import okio.use
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Dart parse cases and the sections of a Flutter file, read from the provisional fixture. */
class BackupReaderTest {
    private val reader = readerOf(ProvisionalBackup.text)

    @Test
    fun theInventoryFindsEverySectionOfAFlutterFile() {
        val inventory = reader.inventory().value()
        assertEquals(1, inventory.version)
        assertEquals(
            mapOf(
                "library" to 4,
                "categories" to 3,
                "history" to 5,
                "downloads" to 1,
                "extensionIds" to 3,
                "repos" to 2,
                "trackingLinks" to 2,
            ),
            inventory.contents.payloadSizes,
        )
        assertEquals(
            setOf("reading_preferences_store_v1", "library_preferences_store_v1", "app_theme_store_v1"),
            inventory.contents.storeKeys,
        )
        assertEquals(
            listOf(
                BackupSectionId.LibraryAndCategories,
                BackupSectionId.History,
                BackupSectionId.ExtensionsAndRepos,
                BackupSectionId.Downloads,
                BackupSectionId.TrackingLinks,
                BackupSectionId.LibraryPreferences,
                BackupSectionId.Appearance,
                BackupSectionId.ReadingPreferences,
            ),
            BackupSections.presentIn(inventory.contents),
        )
        assertEquals(emptyList(), inventory.notes)
        assertNull(inventory.importSource)
        assertNull(inventory.kmpFormat)
        assertEquals(0L, inventory.historyBankedMs)
    }

    @Test
    fun theHeaderReadsALocalExportTimeInTheReadersZone() {
        val header = reader.header().value()
        assertEquals(1, header.version)
        assertEquals(at("2026-02-10T18:45:30.250+02:00"), header.exportedAtEpochMillis)
        assertNull(header.importSource)
        assertNull(header.kmpFormat)
    }

    @Test
    fun theHeaderReadsAZonedExportTimeAsGiven() {
        val header = readerOf(payload("\"exportedAt\": \"2026-02-10T18:45:30.250Z\"")).header().value()
        assertEquals(at("2026-02-10T18:45:30.250Z"), header.exportedAtEpochMillis)
    }

    @Test
    fun anUnreadableExportTimeIsNullAndNotAFailure() {
        assertNull(readerOf(payload("\"exportedAt\": \"yesterday\"")).header().value().exportedAtEpochMillis)
        assertNull(readerOf(payload("\"exportedAt\": 5")).header().value().exportedAtEpochMillis)
        assertNull(readerOf(payload()).header().value().exportedAtEpochMillis)
    }

    @Test
    fun readsTheLibraryWithEveryField() {
        val records = reader.library().all()
        assertEquals(ProvisionalBackup.LIBRARY_COUNT, records.size)
        val ode = records[0].entry
        assertEquals(SeriesRef("asurascans", "series:with:colons"), ode.series)
        assertEquals("Asura Scans", ode.sourceLabel)
        assertEquals("Ode to the Brave", ode.title)
        assertEquals("Ongoing", ode.subtitle)
        assertEquals("https://example.org/c1.jpg", ode.coverUrl)
        assertEquals(mapOf("Referer" to "https://example.org/"), ode.imageHeaders)
        assertEquals(listOf("Action", "Fantasy"), ode.genres)
        assertEquals(ContentRating.Mature, ode.contentRating)
        assertEquals("ongoing", ode.status)
        assertNull(ode.medium)
        assertEquals(120, ode.knownChapterCount)
        assertEquals(3, ode.newChapterCount)
        assertTrue(ode.pinned)
        assertEquals(8.5, ode.trackerScore)
        assertEquals(at("2026-02-09T10:00:00.000Z"), ode.latestChapterAtEpochMillis)
        assertEquals(at("2026-01-01T00:00:00.000Z"), ode.addedAtEpochMillis)
        assertEquals(at("2026-02-01T12:30:00.123Z"), ode.updatedAtEpochMillis)
        assertEquals(listOf(ProvisionalBackup.SHELF_READING, ProvisionalBackup.SHELF_FAVORITES), ode.categoryIds.toList())
        assertNull(ode.lastCheckedAtEpochMillis)
        assertEquals("""[{"extensionId":"other","mangaId":"x1","sourceLabel":"Other"}]""", records[0].linkedSourcesJson)
        assertEquals(0, reader.report.totalSkipped)
    }

    @Test
    fun readsNullOptionalsAndLocalTimesOfALibraryRecord() {
        val plain = reader.library().all()[1].entry
        assertEquals(SeriesRef("komga", "m2"), plain.series)
        assertNull(plain.subtitle)
        assertNull(plain.coverUrl)
        assertNull(plain.imageHeaders)
        assertEquals(emptyList(), plain.genres)
        assertNull(plain.contentRating)
        assertNull(plain.status)
        assertNull(plain.knownChapterCount)
        assertEquals(0, plain.newChapterCount)
        assertFalse(plain.pinned)
        assertNull(plain.trackerScore)
        assertNull(plain.latestChapterAtEpochMillis)
        assertEquals(at("2026-01-02T08:00:00.000+02:00"), plain.addedAtEpochMillis)
        assertEquals(emptySet(), plain.categoryIds)
        assertNull(reader.library().all()[1].linkedSourcesJson)
    }

    @Test
    fun keepsEmojiCjkRightToLeftAndLineSeparatorText() {
        val unicode = reader.library().all()[2].entry
        assertEquals("🐉 龍の書 كتاب${LS}end", unicode.title)
        assertEquals("مصدر", unicode.sourceLabel)
        assertEquals(ContentRating.Restricted, unicode.contentRating)
        assertEquals(7.0, unicode.trackerScore)
        assertEquals(40, unicode.knownChapterCount)
    }

    @Test
    fun readsTheCategoriesWithTheirOptionsAndTheDeletedOne() {
        val categories = reader.categories().value()
        assertEquals(listOf("Reading", "Favorites", "Old"), categories.map { it.category.name })
        val reading = categories[0]
        assertEquals(ProvisionalBackup.SHELF_READING, reading.category.id)
        assertEquals(0, reading.category.sortOrder)
        assertEquals(CategorySortMode.CustomOrder, reading.category.sortMode)
        assertEquals(listOf("komga:m2", "asurascans:series:with:colons"), reading.manualOrder)
        assertEquals(at("2026-01-05T09:00:00.000Z"), reading.category.updatedAtEpochMillis)
        assertTrue(reading.category.trackUpdates)
        assertTrue(reading.category.showInLibrary)
        val favorites = categories[1]
        assertFalse(favorites.category.trackUpdates)
        assertFalse(favorites.category.showInLibrary)
        assertTrue(favorites.category.sortDescending)
        assertEquals(CategorySortMode.Title, favorites.category.sortMode)
        assertFalse(favorites.deleted)
        assertTrue(categories[2].deleted)
        assertEquals(at("2026-01-07T09:00:00.000+02:00"), categories[2].category.updatedAtEpochMillis)
    }

    @Test
    fun readsTheHistoryIncludingARowWithoutAChapterId() {
        val rows = reader.history().all()
        assertEquals(ProvisionalBackup.HISTORY_COUNT, rows.size)
        val first = rows[0]
        assertEquals(SeriesRef("asurascans", "series:with:colons"), first.series)
        assertEquals("c1", first.chapterId)
        assertEquals("Chapter 1", first.chapterLabel)
        assertEquals(39, first.chapterIndex)
        assertEquals(1.0, first.chapterNumber)
        assertEquals(1.0, first.progressFraction)
        assertEquals(120_000L, first.timeReadMs)
        assertFalse(first.isNovel)
        assertEquals(at("2026-02-10T18:45:30.250Z"), first.timestampEpochMillis)
        assertEquals("https://example.org/c1.jpg", first.coverUrl)
        assertNull(first.contentRating)
        assertEquals(3.5, rows[1].chapterNumber)
        assertEquals(at("2026-02-09T08:00:00.123+02:00"), rows[1].timestampEpochMillis)
        assertTrue(rows[2].isNovel)
        assertNull(rows[2].chapterNumber)
        assertEquals(BackupHistory.NO_CHAPTER_ID, rows[3].chapterId)
        assertFalse(BackupHistory.hasChapter(rows[3]))
        assertTrue(BackupHistory.hasChapter(rows[0]))
        assertEquals(7.0, rows[3].chapterNumber)
        assertEquals("uuid-ch-9", rows[4].chapterId)
    }

    @Test
    fun readsTheTrackingLinksReposAndExtensionIds() {
        val links = reader.trackingLinks().all()
        assertEquals(2, links.size)
        assertEquals(SeriesRef("asurascans", "series:with:colons"), links[0].series)
        assertEquals("anilist", links[0].tracker)
        assertEquals("12345", links[0].trackerMediaId)
        assertEquals("mangabaka", links[1].tracker)
        assertEquals(
            listOf("https://boundless.moe/repo" to "Boundless", "https://example.org/index.min.json" to "Example"),
            reader.repos().value().map {
                it.url to
                    it.name
            },
        )
        assertEquals(listOf("asurascans", "komga", "mangadex"), reader.extensionIds().value())
        assertEquals(1, reader.downloadCount().value())
    }

    @Test
    fun readsTheStoresAsTheyAre() {
        val stores = reader.stores().value()
        assertEquals(listOf("reading_preferences_store_v1", "library_preferences_store_v1", "app_theme_store_v1"), stores.keys.toList())
        assertEquals(JsonPrimitive(18), stores.getValue("reading_preferences_store_v1")["fontSize"])
        assertEquals("""{"mode":"dark","seed":4283215696}""", stores.getValue("app_theme_store_v1").toString())
    }

    @Test
    fun aFlutterFileHasNoReadMarksNoNumbersAndNoBank() {
        assertEquals(emptyList(), reader.readMarks().all())
        assertEquals(emptyList(), reader.importedNumbers().all())
        assertEquals(0L, reader.historyBankedMs().value())
    }

    @Test
    fun readsTheReadMarksAndNumbersOfAnImportShapedFile() {
        val imported = readerOf(ProvisionalBackup.importShaped)
        val inventory = imported.inventory().value()
        assertEquals("Mihon", inventory.importSource)
        assertEquals(listOf("12 bookmarked chapters", "3 titles from the Local source"), inventory.notes)
        assertEquals("Mihon", imported.header().value().importSource)
        val marks = imported.readMarks().all()
        // The key without a separator is skipped; a number or null among the ids is dropped.
        assertEquals(
            listOf(
                ReadMarkGroup(SeriesRef("mihon-77", "/manga/a"), listOf("c1", "c2")),
                ReadMarkGroup(SeriesRef("mihon-77", "/manga/b"), emptyList()),
            ),
            marks,
        )
        assertEquals(1, imported.report.skipped(PayloadKeys.READ_CHAPTERS))
        val numbers = imported.importedNumbers().all()
        assertEquals(1, numbers.size)
        // 3000.0 is cut to 3000; a text, a null and a boolean are not numbers.
        assertEquals(listOf(1000L, 2500L, 3000L), numbers[0].numberKeys)
        assertEquals(SeriesRef("mihon-77", "/manga/a"), numbers[0].series)
    }

    @Test
    fun readsALegacyPlainJsonFileAndAGzipFileTheSame() {
        TempFiles.use { files ->
            val plain = files.write("legacy.json", ProvisionalBackup.text.encodeToByteArray())
            val gzip = files.file("flutter.boundlessbk")
            PlainContainer().create(gzip).value().use { it.writeUtf8(ProvisionalBackup.text) }
            for (file in listOf(plain, gzip)) {
                val fromFile = BackupReader({ PlainContainer().open(file).value() }, TEST_ZONE, clockAt(TEST_NOW))
                assertEquals(ProvisionalBackup.LIBRARY_COUNT, fromFile.library().all().size, file.name)
                assertEquals(ProvisionalBackup.HISTORY_COUNT, fromFile.history().all().size, file.name)
                assertEquals(at("2026-02-10T18:45:30.250+02:00"), fromFile.header().value().exportedAtEpochMillis, file.name)
            }
        }
    }

    @Test
    fun readsWhatTheKotlinAppAddsAndFlutterIgnores() {
        val text = ProvisionalBackup.text.trimEnd().removeSuffix("}") + ",\n  ${ProvisionalBackup.kmpTail}\n}"
        val kotlin = readerOf(text)
        assertEquals(1, kotlin.header().value().kmpFormat)
        assertEquals(98_765L, kotlin.historyBankedMs().value())
        assertEquals(ProvisionalBackup.LIBRARY_COUNT, kotlin.library().all().size)
    }

    @Test
    fun aNegativeOrMalformedBankReadsAsZero() {
        assertEquals(0L, readerOf(payload("\"boundlessKmp\": {\"format\": 1, \"historyBankedMs\": -5}")).historyBankedMs().value())
        assertEquals(0L, readerOf(payload("\"boundlessKmp\": {\"format\": 1, \"historyBankedMs\": \"7\"}")).historyBankedMs().value())
        assertEquals(0L, readerOf(payload("\"boundlessKmp\": 5")).historyBankedMs().value())
        assertEquals(12L, readerOf(payload("\"boundlessKmp\": {\"historyBankedMs\": 12.9}")).historyBankedMs().value())
    }

    @Test
    fun keysMayComeInAnyOrderAndUnknownKeysAreIgnored() {
        val text =
            """{"trackingLinks": [], "mystery": {"deep": [1, 2, {"x": null}]}, "library": [${libraryRecord()}], "version": 1, "another": 5,
               "categories": [], "history": []}"""
        val shuffled = readerOf(text)
        assertEquals(1, shuffled.header().value().version)
        assertEquals(1, shuffled.library().all().size)
        assertEquals(emptyList(), shuffled.categories().value())
        assertEquals(0, shuffled.report.totalSkipped)
        val inventory = shuffled.inventory().value()
        assertEquals(JsonKind.Object, inventory.topLevelKinds["mystery"])
        assertEquals(mapOf("library" to 1, "trackingLinks" to 0, "categories" to 0, "history" to 0), inventory.contents.payloadSizes)
    }

    @Test
    fun aRepeatedKeyIsReadAsDartReadsItWithTheLastOneWinning() {
        val text = """{"version": 1, "library": [${libraryRecord("a")}, ${libraryRecord("b")}], "library": [${libraryRecord("c")}]}"""
        val repeated = readerOf(text)
        assertEquals(
            1,
            repeated
                .inventory()
                .value()
                .contents.payloadSizes["library"],
        )
        assertEquals(listOf("c"), repeated.library().all().map { it.entry.series.mangaId })
    }

    @Test
    fun aKeyThatIsNotAnArrayReadsAsAbsent() {
        val text = """{"version": 1, "library": {"entries": []}, "history": "none", "categories": 5, "repos": null}"""
        val odd = readerOf(text)
        assertEquals(emptyList(), odd.library().all())
        assertEquals(emptyList(), odd.history().all())
        assertEquals(emptyList(), odd.categories().value())
        assertEquals(emptyList(), odd.repos().value())
        // A non empty object still counts as content, as the Flutter section check does for a map.
        assertEquals(
            mapOf("library" to 1),
            odd
                .inventory()
                .value()
                .contents.payloadSizes,
        )
    }

    @Test
    fun readingASectionAgainGivesTheSameRecordsAndTheSameCounts() {
        val text = payload("\"library\": [${libraryRecord("a")}, {\"extensionId\": 1}, ${libraryRecord("b")}]")
        val again = readerOf(text)
        assertEquals(2, again.library().all().size)
        assertEquals(1, again.report.skipped(PayloadKeys.LIBRARY))
        assertEquals(2, again.library().all().size)
        assertEquals(1, again.report.skipped(PayloadKeys.LIBRARY))
    }

    @Test
    fun theProbeNamesWhatAForeignImporterClaimsBy() {
        val rn = """{"version": 2, "library": {"entries": []}, "history": [{"manga": {"id": "1"}, "chapterId": "c"}, {"x": 1}]}"""
        val probe = readerOf(rn).inventory().value().probe()
        assertEquals(ImportContainerKind.Json, probe.container)
        assertEquals(2, probe.version)
        assertEquals(JsonKind.Object, probe.kindOf("library"))
        assertEquals(JsonKind.Array, probe.kindOf("history"))
        assertNull(probe.kindOf("stores"))
        assertEquals(mapOf("manga" to JsonKind.Object, "chapterId" to JsonKind.String), probe.firstHistoryKinds)
        val flutter = readerOf(ProvisionalBackup.text).inventory().value().probe()
        assertEquals(JsonKind.Object, flutter.kindOf("stores"))
        assertEquals(JsonKind.String, flutter.firstLibraryKinds["extensionId"])
        assertEquals(JsonKind.String, flutter.firstLibraryKinds["subtitle"])
    }

    @Test
    fun acceptsVersionOne() {
        assertEquals(1, readerOf("""{"version": 1, "library": []}""").header().value().version)
    }

    @Test
    fun refusesOtherVersionsWithTheFlutterSentence() {
        fun refusal(version: String?): String =
            readerOf(
                if (version ==
                    null
                ) {
                    "{}"
                } else {
                    """{"version": $version}"""
                },
            ).header().failureMessage()

        val sentence = { shown: String -> "This backup is from a version of Boundless this build doesn't understand (version $shown)." }
        assertEquals(sentence("99"), refusal("99"))
        assertEquals(sentence("0"), refusal("0"))
        assertEquals(sentence("-1"), refusal("-1"))
        assertEquals(sentence("2"), refusal("2"))
        assertEquals(sentence("null"), refusal(null))
        assertEquals(sentence("null"), refusal("null"))
        assertEquals(sentence("1"), refusal("\"1\""))
        assertEquals(sentence("1.0"), refusal("1.0"))
        assertEquals(sentence("true"), refusal("true"))
    }

    @Test
    fun aRefusedVersionStillHasAnInventoryForTheRnCheck() {
        val inventory = readerOf("""{"version": 3, "library": {}}""").inventory().value()
        assertEquals(3, inventory.version)
        assertEquals("3", inventory.versionText)
    }

    @Test
    fun refusesWhatIsNotJsonAndWhatIsNotABackup() {
        for (text in listOf("not json", "", "{\"version\": 1", "{\"version\": 1} trailing", "[1, 2", "{\"a\": tru}")) {
            val failure = readerOf(text).inventory()
            assertIs<Outcome.Failure>(failure, text)
            assertEquals(AppError.InvalidInput("That file is not valid JSON."), failure.error, text)
        }
        for (text in listOf("[]", "[1, 2]", "\"text\"", "5", "null", "true")) {
            val failure = readerOf(text).inventory()
            assertIs<Outcome.Failure>(failure, text)
            assertEquals(AppError.InvalidInput("That file is not a Boundless backup."), failure.error, text)
        }
    }

    @Test
    fun aFailedInventoryFailsEverySectionToo() {
        val broken = readerOf("{\"version\": 1, \"library\": [")
        assertIs<Outcome.Failure>(broken.library())
        assertIs<Outcome.Failure>(broken.categories())
        assertIs<Outcome.Failure>(broken.header())
        assertIs<Outcome.Failure>(broken.stores())
    }

    @Test
    fun aFileMoreDeeplyNestedThanTheCapIsRefused() {
        val deep = "[".repeat(70) + "]".repeat(70)
        val failure = readerOf("""{"version": 1, "x": $deep}""").inventory()
        assertEquals(AppError.InvalidInput("That backup holds more than this app can read."), (failure as Outcome.Failure).error)
    }

    @Test
    fun theStoresSectionKeepsOnlyObjectsAndCountsTheRest() {
        val text = payload("\"stores\": {\"a\": {\"x\": 1}, \"b\": 5, \"c\": [], \"d\": null, \"e\": {}}")
        val odd = readerOf(text)
        assertEquals(
            setOf("a", "e"),
            odd
                .inventory()
                .value()
                .contents.storeKeys,
        )
        assertEquals(setOf("a", "e"), odd.stores().value().keys)
        assertEquals(3, odd.report.skipped(PayloadKeys.STORES))
        assertEquals(JsonObject(emptyMap()), odd.stores().value().getValue("e"))
    }

    @Test
    fun aStoresValueThatIsNotAnObjectIsNoStores() {
        assertEquals(
            emptySet(),
            readerOf(payload("\"stores\": []"))
                .inventory()
                .value()
                .contents.storeKeys,
        )
        assertEquals(emptyMap(), readerOf(payload("\"stores\": 5")).stores().value())
        assertNotNull(readerOf(payload("\"stores\": {}")).stores().value())
    }
}
