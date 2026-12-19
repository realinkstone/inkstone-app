package moe.boundless.data.backup.format

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategorySortMode
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The strictness of Dart's `fromJson` for each record (backup 3.3): where Dart's cast throws the record is skipped and
 * counted with the first reason, the two leniencies are pinned, and a bad record never disturbs the others.
 */
class BackupReaderStrictnessTest {
    private fun library(vararg records: String): BackupReader = readerOf(payload("\"library\": [${records.joinToString()}]"))

    private fun history(vararg records: String): BackupReader = readerOf(payload("\"history\": [${records.joinToString()}]"))

    @Test
    fun aLibraryRecordWithoutARequiredTextIsSkipped() {
        for (field in listOf("extensionId", "mangaId", "sourceLabel", "title")) {
            val present = listOf("extensionId", "mangaId", "sourceLabel", "title").filter { it != field }
            val record = present.joinToString(prefix = "{", postfix = "}") { "\"$it\": \"x\"" }
            val reader = library(record, libraryRecord("ok"))
            assertEquals(listOf("ok"), reader.library().all().map { it.entry.series.mangaId }, field)
            assertEquals(1, reader.report.skipped(PayloadKeys.LIBRARY), field)
            assertTrue(reader.report.firstProblem(PayloadKeys.LIBRARY)!!.contains(field), field)
        }
    }

    @Test
    fun aLibraryRequiredTextOfAnotherTypeOrNullIsSkipped() {
        val bad =
            listOf(
                """{"extensionId": 1, "mangaId": "m", "sourceLabel": "S", "title": "T"}""",
                """{"extensionId": "e", "mangaId": 7, "sourceLabel": "S", "title": "T"}""",
                """{"extensionId": "e", "mangaId": "m", "sourceLabel": null, "title": "T"}""",
                """{"extensionId": "e", "mangaId": "m", "sourceLabel": "S", "title": ["T"]}""",
            )
        val reader = library(*bad.toTypedArray(), libraryRecord("ok"))
        assertEquals(1, reader.library().all().size)
        assertEquals(4, reader.report.skipped(PayloadKeys.LIBRARY))
        assertTrue(reader.report.firstProblem(PayloadKeys.LIBRARY)!!.startsWith("record 1:"))
    }

    @Test
    fun aLibraryFieldOfATypeDartRefusesSkipsTheRecord() {
        val bad =
            listOf(
                "\"subtitle\": 5",
                "\"coverUrl\": true",
                "\"imageHeaders\": [\"a\"]",
                "\"imageHeaders\": {\"Referer\": 1}",
                "\"genres\": \"Action\"",
                "\"genres\": [\"Action\", 5]",
                "\"contentRating\": 3",
                "\"status\": []",
                "\"knownChapterCount\": \"12\"",
                "\"knownChapterCount\": true",
                "\"newChapterCount\": \"1\"",
                "\"categoryIds\": \"x\"",
                "\"pinned\": \"yes\"",
                "\"pinned\": 1",
                "\"linkedSources\": {}",
                "\"linkedSources\": [5]",
                "\"linkedSources\": [{\"extensionId\": \"e\", \"mangaId\": \"m\"}]",
                "\"trackerScore\": \"8\"",
                "\"latestChapterAt\": 5",
                "\"originalCoverUrl\": 5",
                "\"hasCustomCover\": \"no\"",
                "\"addedAt\": 1700000000000",
                "\"updatedAt\": false",
            )
        for (field in bad) {
            val reader = library(libraryRecord("bad", field), libraryRecord("ok"))
            assertEquals(listOf("ok"), reader.library().all().map { it.entry.series.mangaId }, field)
            assertEquals(1, reader.report.skipped(PayloadKeys.LIBRARY), field)
        }
    }

    @Test
    fun aLibraryEntryThatIsNotAnObjectIsSkippedAndCounted() {
        val reader = library("5", "\"text\"", "null", "[]", libraryRecord("ok"))
        assertEquals(1, reader.library().all().size)
        assertEquals(4, reader.report.skipped(PayloadKeys.LIBRARY))
        assertEquals("record 1: it is not an object", reader.report.firstProblem(PayloadKeys.LIBRARY))
    }

    @Test
    fun aLibraryRecordTakesDartsDefaultsForWhatIsMissing() {
        val entry =
            library(libraryRecord())
                .library()
                .all()
                .single()
                .entry
        assertNull(entry.subtitle)
        assertNull(entry.coverUrl)
        assertNull(entry.imageHeaders)
        assertEquals(emptyList(), entry.genres)
        assertNull(entry.contentRating)
        assertNull(entry.status)
        assertNull(entry.knownChapterCount)
        assertEquals(0, entry.newChapterCount)
        assertEquals(emptySet(), entry.categoryIds)
        assertEquals(false, entry.pinned)
        assertNull(entry.trackerScore)
        assertNull(entry.latestChapterAtEpochMillis)
        assertNull(
            library(libraryRecord())
                .library()
                .all()
                .single()
                .linkedSourcesJson,
        )
    }

    @Test
    fun nullOptionalFieldsReadAsMissing() {
        val record =
            libraryRecord(
                extra =
                    """"subtitle": null, "imageHeaders": null, "genres": null, "knownChapterCount": null, "newChapterCount": null,
                       "categoryIds": null, "pinned": null, "linkedSources": null, "trackerScore": null, "latestChapterAt": null,
                       "originalCoverUrl": null, "hasCustomCover": null, "addedAt": null, "updatedAt": null""",
            )
        val entry =
            library(record)
                .library()
                .all()
                .single()
                .entry
        assertEquals(0, entry.newChapterCount)
        assertEquals(TEST_NOW, entry.addedAtEpochMillis)
    }

    @Test
    fun aWholeDoubleWhereAnIntIsWantedIsTruncated() {
        val record = libraryRecord(extra = """"knownChapterCount": 12.0, "newChapterCount": 3.9, "trackerScore": 8""")
        val entry =
            library(record)
                .library()
                .all()
                .single()
                .entry
        assertEquals(12, entry.knownChapterCount)
        assertEquals(3, entry.newChapterCount)
        assertEquals(8.0, entry.trackerScore)
        val exponent = libraryRecord(extra = """"knownChapterCount": 1.2e2""")
        assertEquals(
            120,
            library(exponent)
                .library()
                .all()
                .single()
                .entry.knownChapterCount,
        )
    }

    @Test
    fun anIntOutOfRangeIsAnUnreadableRecord() {
        val big = libraryRecord("big", """"knownChapterCount": 4294967296""")
        val huge = libraryRecord("huge", """"newChapterCount": 1e30""")
        val reader = library(big, huge)
        assertEquals(emptyList(), reader.library().all())
        assertEquals(2, reader.report.skipped(PayloadKeys.LIBRARY))
    }

    @Test
    fun contentRatingGoesThroughTheStoredNames() {
        fun ratingOf(value: String): ContentRating? =
            library(libraryRecord(extra = """"contentRating": $value"""))
                .library()
                .all()
                .single()
                .entry.contentRating

        assertEquals(ContentRating.Unknown, ratingOf("\"unknown\""))
        assertEquals(ContentRating.Mature, ratingOf("\"mature\""))
        assertEquals(ContentRating.Restricted, ratingOf("\"restricted\""))
        assertEquals(ContentRating.Mature, ratingOf("\"MATURE\""))
        assertEquals(ContentRating.Unknown, ratingOf("\"adults only\""))
        assertNull(ratingOf("null"))
    }

    @Test
    fun categoryIdsThatAreNotTextAreDroppedAsDartDropsThem() {
        val record = libraryRecord(extra = """"categoryIds": [1, "a", null, "b", 2.5, "a", ["x"]]""")
        assertEquals(
            listOf("a", "b"),
            library(record)
                .library()
                .all()
                .single()
                .entry.categoryIds
                .toList(),
        )
    }

    @Test
    fun aMissingAddedTimeFallsBackToNowAndAMissingUpdatedTimeToTheAddedTime() {
        fun times(extra: String): Pair<Long, Long> =
            library(libraryRecord(extra = extra))
                .library()
                .all()
                .single()
                .entry
                .let { it.addedAtEpochMillis to it.updatedAtEpochMillis }

        val added = at("2026-01-01T00:00:00.000Z")
        val updated = at("2026-02-02T00:00:00.000Z")
        assertEquals(TEST_NOW to TEST_NOW, times(""""addedAt": "garbage", "updatedAt": "garbage""""))
        assertEquals(added to added, times(""""addedAt": "2026-01-01T00:00:00.000Z""""))
        assertEquals(TEST_NOW to updated, times(""""updatedAt": "2026-02-02T00:00:00.000Z""""))
        assertEquals(added to updated, times(""""addedAt": "2026-01-01T00:00:00.000Z", "updatedAt": "2026-02-02T00:00:00.000Z""""))
    }

    @Test
    fun anUnreadableLatestChapterTimeIsNullNotAFailure() {
        val record = libraryRecord(extra = """"latestChapterAt": "soon"""")
        assertNull(
            library(record)
                .library()
                .all()
                .single()
                .entry.latestChapterAtEpochMillis,
        )
    }

    @Test
    fun anyTextInATimeFieldReadsOrFallsBackAndNeverThrows() {
        val random = Random(2026)
        val alphabet = "0123456789-:T Z+.,eE"
        repeat(3_000) {
            val text = CharArray(random.nextInt(0, 34)) { alphabet[random.nextInt(alphabet.length)] }.concatToString()
            val record = libraryRecord(extra = """"addedAt": "$text", "updatedAt": "$text", "latestChapterAt": "$text"""")
            assertEquals(1, library(record).library().all().size, "time text '$text'")
        }
        val extremes = listOf("0001-01-01T00:00:00.000Z", "9999-12-31T23:59:59.999999", "+275760-09-13T00:00:00.000Z", "-000001-01-01")
        for (text in extremes) {
            val record = libraryRecord(extra = """"addedAt": "$text"""")
            assertEquals(1, library(record).library().all().size, text)
        }
    }

    @Test
    fun aCategoryWithANonTextIdOrNameIsSkipped() {
        // Ids from before categories were uuids were integers, and Dart skips all of them.
        val reader =
            readerOf(
                payload(
                    """"categories": [{"id": 1, "name": "Old"}, {"id": "u", "name": 5}, {"id": "u2"}, {"name": "x"},
                       {"id": "ok", "name": "Reading"}]""",
                ),
            )
        assertEquals(listOf("Reading"), reader.categories().value().map { it.category.name })
        assertEquals(4, reader.report.skipped(PayloadKeys.CATEGORIES))
    }

    @Test
    fun aCategoryTakesDartsDefaultsForWhatIsMissing() {
        val category = readerOf(payload(""""categories": [{"id": "u", "name": "N"}]""")).categories().value().single()
        assertEquals(0, category.category.sortOrder)
        assertEquals(0L, category.category.updatedAtEpochMillis)
        assertEquals(true, category.category.trackUpdates)
        assertEquals(CategorySortMode.LibraryDefault, category.category.sortMode)
        assertEquals(false, category.category.sortDescending)
        assertEquals(true, category.category.showInLibrary)
        assertEquals(emptyList(), category.manualOrder)
        assertEquals(false, category.deleted)
    }

    @Test
    fun aCategoryIsToleratedWhereDartIsTolerant() {
        val text =
            """"categories": [{"id": "u", "name": "N", "sortMode": "nonsense", "manualOrder": "oops"},
               {"id": "v", "name": "M", "manualOrder": ["a", 1, "b"]}]"""
        val categories = readerOf(payload(text)).categories().value()
        assertEquals(CategorySortMode.LibraryDefault, categories[0].category.sortMode)
        assertEquals(emptyList(), categories[0].manualOrder)
        assertEquals(listOf("a", "b"), categories[1].manualOrder)
    }

    @Test
    fun aCategoryFieldOfATypeDartRefusesSkipsTheRecord() {
        val bad =
            listOf(
                "\"sortOrder\": \"1\"",
                "\"deleted\": \"no\"",
                "\"updatedAt\": 5",
                "\"sortMode\": 1",
                "\"showInLibrary\": 0",
            )
        for (field in bad) {
            val reader = readerOf(payload(""""categories": [{"id": "u", "name": "N", $field}, {"id": "v", "name": "M"}]"""))
            assertEquals(listOf("M"), reader.categories().value().map { it.category.name }, field)
        }
    }

    @Test
    fun aHistoryRecordWithoutARequiredTextIsSkipped() {
        val reader =
            history(
                """{"extensionId": "e", "mangaId": "m", "sourceLabel": "S", "chapterId": "c"}""",
                """{"mangaId": "m", "sourceLabel": "S", "title": "T", "chapterId": "c"}""",
                """{"extensionId": "e", "mangaId": "m", "title": "T", "chapterId": "c"}""",
                """{"extensionId": "e", "sourceLabel": "S", "title": "T", "chapterId": "c"}""",
                historyRecord("\"ok\""),
            )
        assertEquals(listOf("ok"), reader.history().all().map { it.chapterId })
        assertEquals(4, reader.report.skipped(PayloadKeys.HISTORY))
    }

    @Test
    fun aMissingHistorySubtitleIsTheEmptyText() {
        val record = """{"extensionId": "e", "mangaId": "m", "sourceLabel": "S", "title": "T", "chapterId": "c"}"""
        val read = history(record).history().all().single()
        assertEquals("", read.chapterLabel)
        val explicitNull = """{"extensionId": "e", "mangaId": "m", "sourceLabel": "S", "title": "T", "subtitle": null, "chapterId": "c"}"""
        assertEquals(
            "",
            history(explicitNull)
                .history()
                .all()
                .single()
                .chapterLabel,
        )
        val wrongType = """{"extensionId": "e", "mangaId": "m", "sourceLabel": "S", "title": "T", "subtitle": 5, "chapterId": "c"}"""
        assertEquals(emptyList(), history(wrongType).history().all())
    }

    @Test
    fun aDoubleWhereAHistoryIntIsWantedIsTruncated() {
        val record = historyRecord(extra = """"timeReadMs": 120000.0, "chapterIndex": 39.7""")
        val read = history(record).history().all().single()
        assertEquals(120_000L, read.timeReadMs)
        assertEquals(39, read.chapterIndex)
    }

    @Test
    fun aHistoryRowWithoutAChapterIdIsReadSoThePreviewCanCountIt() {
        val reader = history(historyRecord(null), historyRecord("null"), historyRecord("\"c\""))
        val rows = reader.history().all()
        assertEquals(listOf(BackupHistory.NO_CHAPTER_ID, BackupHistory.NO_CHAPTER_ID, "c"), rows.map { it.chapterId })
        assertEquals(0, reader.report.totalSkipped)
    }

    @Test
    fun aHistoryChapterIdThatIsNotTextSkipsTheRow() {
        // The Dart preview case: a non string chapter id is skipped and the next row is counted.
        val reader = history(historyRecord("7"), historyRecord("\"c1\""))
        assertEquals(listOf("c1"), reader.history().all().map { it.chapterId })
        assertEquals(1, reader.report.skipped(PayloadKeys.HISTORY))
    }

    @Test
    fun aHistoryRecordTakesDartsDefaultsForWhatIsMissing() {
        val read = history(historyRecord("\"c\"")).history().all().single()
        assertEquals(0, read.chapterIndex)
        assertNull(read.chapterNumber)
        assertEquals(0.0, read.progressFraction)
        assertEquals(0L, read.timeReadMs)
        assertEquals(false, read.isNovel)
        assertNull(read.coverUrl)
        // The timestamp falls back to now and the updated time to the timestamp.
        assertEquals(TEST_NOW, read.timestampEpochMillis)
        assertEquals(TEST_NOW, read.updatedAtEpochMillis)
    }

    @Test
    fun aHistoryUpdatedTimeFallsBackToTheTimestamp() {
        val read = history(historyRecord(extra = """"timestamp": "2026-02-10T18:45:30.250Z"""")).history().all().single()
        assertEquals(at("2026-02-10T18:45:30.250Z"), read.timestampEpochMillis)
        assertEquals(read.timestampEpochMillis, read.updatedAtEpochMillis)
    }

    @Test
    fun aHistoryFieldOfATypeDartRefusesSkipsTheRow() {
        val bad =
            listOf(
                "\"chapterIndex\": \"1\"",
                "\"chapterNumber\": \"3\"",
                "\"progressFraction\": \"0.5\"",
                "\"timeReadMs\": \"5\"",
                "\"isNovel\": 1",
                "\"timestamp\": 5",
                "\"coverUrl\": 5",
            )
        for (field in bad) {
            val reader = history(historyRecord("\"bad\"", field), historyRecord("\"ok\""))
            assertEquals(listOf("ok"), reader.history().all().map { it.chapterId }, field)
        }
    }

    @Test
    fun aChapterNumberMayBeAnIntOrADouble() {
        val ints = history(historyRecord(extra = """"chapterNumber": 7""")).history().all().single()
        assertEquals(7.0, ints.chapterNumber)
        val doubles = history(historyRecord(extra = """"chapterNumber": 12.5""")).history().all().single()
        assertEquals(12.5, doubles.chapterNumber)
    }

    @Test
    fun aTrackingLinkNeedsFourTextsAndKeepsAnUnknownTracker() {
        val reader =
            readerOf(
                payload(
                    """"trackingLinks": [
                      {"extensionId": "e", "mangaId": "m", "tracker": "anilist", "trackerMediaId": "1"},
                      {"extensionId": "e", "mangaId": "m", "tracker": "nope", "trackerMediaId": "1"},
                      {"extensionId": "e", "mangaId": "m", "tracker": "mal", "trackerMediaId": 5},
                      {"extensionId": "e", "mangaId": "m", "tracker": "kitsu"},
                      {"extensionId": 3, "mangaId": "m", "tracker": "kitsu", "trackerMediaId": "1"},
                      {"extensionId": "e", "mangaId": "m", "tracker": null, "trackerMediaId": "1"}]""",
                ),
            )
        val links = reader.trackingLinks().all()
        // The port counts an unknown tracker name as unreadable; the reader passes it on.
        assertEquals(listOf("anilist", "nope"), links.map { it.tracker })
        assertEquals(4, reader.report.skipped(PayloadKeys.TRACKING_LINKS))
    }

    @Test
    fun aRepoNeedsATextUrlAndTakesItsNameOrItsAddress() {
        val reader =
            readerOf(
                payload(
                    """"repos": [{"url": "https://a.example/r", "name": "A"}, {"url": "https://b.example/r"}, {"url": 5, "name": "C"},
                       {"name": "D"}, {"url": null}, "https://e.example/r", {"url": "https://f.example/r", "name": 5}]""",
                ),
            )
        assertEquals(
            listOf(
                "https://a.example/r" to "A",
                "https://b.example/r" to "https://b.example/r",
                "https://f.example/r" to "https://f.example/r",
            ),
            reader.repos().value().map { it.url to it.name },
        )
        assertEquals(4, reader.report.skipped(PayloadKeys.REPOS))
    }

    @Test
    fun anExtensionIdThatIsNotTextIsDroppedAndCounted() {
        val reader = readerOf(payload("\"extensionIds\": [\"ext\", 3, null, [], \"other\"]"))
        assertEquals(listOf("ext", "other"), reader.extensionIds().value())
        assertEquals(3, reader.report.skipped(PayloadKeys.EXTENSION_IDS))
    }

    @Test
    fun aDownloadNeedsThreeTexts() {
        val text =
            """"downloads": [
              {"extensionId": 42, "mangaId": "m1", "chapterId": "c1"}, {"extensionId": "ext", "mangaId": 7, "chapterId": "c1"},
              {"extensionId": "ext", "mangaId": "m1", "chapterId": null}, {"extensionId": "ext", "mangaId": "m1", "chapterId": "c1"}]"""
        val reader = readerOf(payload(text))
        assertEquals(1, reader.downloadCount().value())
        assertEquals(3, reader.report.skipped(PayloadKeys.DOWNLOADS))
    }

    @Test
    fun badRecordsInOneGroupLeaveEveryOtherGroupCounted() {
        // The last Dart preview case: each group has one bad record and one good one.
        val reader =
            readerOf(
                payload(
                    """"library": [{"extensionId": 1, "mangaId": "m1", "sourceLabel": "S", "title": "T"}, ${libraryRecord("m1")}]""",
                    """"categories": [{"id": 1, "name": 5}, {"id": "2", "name": "Reading"}]""",
                    """"history": [${historyRecord("7")}, ${historyRecord("\"c1\"")}]""",
                    """"downloads": [{"extensionId": 42, "mangaId": "m1", "chapterId": "c1"},
                       {"extensionId": "ext", "mangaId": "m1", "chapterId": "c1"}]""",
                    """"extensionIds": ["ext", 3]""",
                    """"trackingLinks": [{"extensionId": "e", "mangaId": "m", "tracker": 1, "trackerMediaId": "1"},
                       {"extensionId": "e", "mangaId": "m", "tracker": "anilist", "trackerMediaId": "1"}]""",
                ),
            )
        assertEquals(1, reader.library().all().size)
        assertEquals(1, reader.categories().value().size)
        assertEquals(1, reader.history().all().size)
        assertEquals(1, reader.downloadCount().value())
        assertEquals(listOf("ext"), reader.extensionIds().value())
        assertEquals(1, reader.trackingLinks().all().size)
        assertEquals(
            listOf("categories", "downloads", "extensionIds", "history", "library", "trackingLinks"),
            reader.report.skippedRecords
                .map { it.section }
                .sorted(),
        )
        assertEquals(6, reader.report.totalSkipped)
        assertNotNull(reader.report.firstProblem(PayloadKeys.LIBRARY))
    }

    @Test
    fun aMidDayLocalTimeFollowsTheReadersZoneNotUtc() {
        val record = libraryRecord(extra = """"addedAt": "2026-07-01T12:00:00", "updatedAt": "2026-07-01T12:00:00Z"""")
        val berlin = kotlinx.datetime.TimeZone.of("Europe/Berlin")
        val entry =
            readerOf(payload("\"library\": [$record]"), zone = berlin)
                .library()
                .all()
                .single()
                .entry
        // Berlin is two hours ahead in July, so noon local is ten UTC.
        assertEquals(at("2026-07-01T10:00:00.000Z"), entry.addedAtEpochMillis)
        assertEquals(at("2026-07-01T12:00:00.000Z"), entry.updatedAtEpochMillis)
        val winter = libraryRecord(extra = """"addedAt": "2026-01-01T12:00:00"""")
        val inWinter =
            readerOf(payload("\"library\": [$winter]"), zone = berlin)
                .library()
                .all()
                .single()
                .entry
        assertEquals(at("2026-01-01T11:00:00.000Z"), inWinter.addedAtEpochMillis)
        assertEquals(SeriesRef("ext", "m1"), inWinter.series)
    }
}
