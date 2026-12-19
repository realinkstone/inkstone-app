package moe.boundless.data.backup.format

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.container.PlainContainer
import okio.Path
import okio.use

/** One of each record, with every field set, and the compact JSON the writer must produce for it. */
internal object Samples {
    val entry: LibraryEntry =
        LibraryEntry(
            series = SeriesRef("ext", "m:1"),
            sourceLabel = "Ext",
            title = "T",
            subtitle = "S",
            coverUrl = "https://c",
            imageHeaders = mapOf("A" to "b"),
            genres = listOf("g1", "g2"),
            contentRating = ContentRating.Mature,
            status = "ongoing",
            medium = null,
            knownChapterCount = 12,
            newChapterCount = 3,
            pinned = true,
            trackerScore = 7.5,
            latestChapterAtEpochMillis = at("2026-02-09T10:00:00.000Z"),
            addedAtEpochMillis = at("2026-01-01T00:00:00.000Z"),
            updatedAtEpochMillis = at("2026-02-01T12:30:00.123Z"),
            categoryIds = linkedSetOf("c1", "c2"),
            lastCheckedAtEpochMillis = null,
        )

    const val LINKED_SOURCES: String = """[{"extensionId":"o","mangaId":"x","sourceLabel":"O"}]"""

    val library: BackupLibraryRecord = BackupLibraryRecord(entry, LINKED_SOURCES)

    const val LIBRARY_JSON: String =
        """{"extensionId":"ext","mangaId":"m:1","sourceLabel":"Ext","title":"T","subtitle":"S","coverUrl":"https://c",""" +
            """"imageHeaders":{"A":"b"},"genres":["g1","g2"],"contentRating":"mature","status":"ongoing","knownChapterCount":12,""" +
            """"newChapterCount":3,"categoryIds":["c1","c2"],"pinned":true,"linkedSources":$LINKED_SOURCES,"trackerScore":7.5,""" +
            """"latestChapterAt":"2026-02-09T10:00:00.000Z","originalCoverUrl":null,"hasCustomCover":false,""" +
            """"addedAt":"2026-01-01T00:00:00.000Z","updatedAt":"2026-02-01T12:30:00.123Z"}"""

    val category: BackupCategory =
        BackupCategory(
            category =
                Category(
                    id = "c1",
                    name = "Reading",
                    sortOrder = 2,
                    updatedAtEpochMillis = at("2026-01-05T09:00:00.000Z"),
                    trackUpdates = false,
                    sortMode = CategorySortMode.CustomOrder,
                    sortDescending = true,
                    showInLibrary = false,
                ),
            manualOrder = listOf("ext:m:1"),
            deleted = true,
        )

    const val CATEGORY_JSON: String =
        """{"id":"c1","name":"Reading","sortOrder":2,"deleted":true,"updatedAt":"2026-01-05T09:00:00.000Z","trackUpdates":false,""" +
            """"sortMode":"customOrder","sortDescending":true,"showInLibrary":false,"manualOrder":["ext:m:1"]}"""

    val history: HistoryRecord =
        HistoryRecord(
            series = SeriesRef("ext", "m:1"),
            chapterId = "ch1",
            sourceLabel = "Ext",
            title = "T",
            chapterLabel = "Chapter 1",
            chapterIndex = 39,
            chapterNumber = 1.0,
            progressFraction = 0.5,
            timeReadMs = 120_000L,
            isNovel = true,
            timestampEpochMillis = at("2026-02-10T18:45:30.250Z"),
            updatedAtEpochMillis = at("2026-02-10T18:45:31.000Z"),
            coverUrl = "https://c",
        )

    const val HISTORY_JSON: String =
        """{"extensionId":"ext","mangaId":"m:1","sourceLabel":"Ext","title":"T","subtitle":"Chapter 1","chapterIndex":39,""" +
            """"chapterId":"ch1","chapterNumber":1.0,"progressFraction":0.5,"timeReadMs":120000,"isNovel":true,""" +
            """"timestamp":"2026-02-10T18:45:30.250Z","coverUrl":"https://c","updatedAt":"2026-02-10T18:45:31.000Z"}"""

    val link: TrackingLink = TrackingLink(SeriesRef("ext", "m:1"), "anilist", "12345")

    const val LINK_JSON: String = """{"extensionId":"ext","mangaId":"m:1","tracker":"anilist","trackerMediaId":"12345"}"""

    val repo: SavedRepo = SavedRepo("https://boundless.moe/repo", "Boundless")

    const val REPO_JSON: String = """{"url":"https://boundless.moe/repo","name":"Boundless"}"""

    val marks: ReadMarkGroup = ReadMarkGroup(SeriesRef("mihon-7", "/m/a"), listOf("c1", "c2"))

    val numbers: ImportedNumbers = ImportedNumbers(SeriesRef("mihon-7", "/m/a"), listOf(1000L, 2500L))

    val download: BackupDownload = BackupDownload("ext", "m:1", "ch1", at("2026-02-01T00:00:00.000Z"))

    const val DOWNLOAD_JSON: String =
        """{"extensionId":"ext","mangaId":"m:1","chapterId":"ch1","downloadedAt":"2026-02-01T00:00:00.000Z"}"""
}

/** The inflated text of a finished backup file. */
internal fun inflatedText(file: Path): String {
    val source = PlainContainer().open(file).value()
    return source.use { it.readUtf8() }
}
