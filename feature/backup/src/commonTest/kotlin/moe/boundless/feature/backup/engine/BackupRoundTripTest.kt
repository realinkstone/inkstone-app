package moe.boundless.feature.backup.engine

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.data.backup.open.BackupOpener
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.data.testing.FakeBackupCipher
import moe.boundless.data.testing.FakeDownloadQueue
import moe.boundless.data.testing.FakeDownloadStore
import moe.boundless.data.testing.FakeHistoryBackup
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryBackup
import moe.boundless.data.testing.FakeLinkedSources
import moe.boundless.data.testing.FakeNovelMarksBackup
import moe.boundless.data.testing.FakePreferenceBlobs
import moe.boundless.data.testing.FakeSourcesBackup
import moe.boundless.data.testing.FakeTrackingLinks
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testInstalled
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** A backup written from one set of fakes, opened and restored into another: the whole engine without a database. */
class BackupRoundTripTest {
    private val fileSystem = FileSystem.SYSTEM
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_000_000_000L)
        }

    /** One device: the ports of the data modules over fakes, and the exporter and the engine built on them. */
    private inner class Device(
        val dispatchers: TestDispatcherProvider,
    ) {
        val library = FakeLibraryBackup()
        val linkedSources = FakeLinkedSources(library)
        val history = FakeHistoryBackup()
        val tracking = FakeTrackingLinks()
        val sources = FakeSourcesBackup()
        val marks = FakeNovelMarksBackup()
        val blobs = FakePreferenceBlobs()
        val cipher = FakeBackupCipher()
        val installed = FakeInstalledSourceRepository()
        val downloads = FakeDownloadStore()

        val exporter =
            BackupExporter(
                library = library,
                linkedSources = linkedSources,
                history = history,
                tracking = tracking,
                sources = sources,
                novelMarks = marks,
                blobs = blobs,
                retained = blobs.retained,
                downloads = downloads,
                cipher = cipher,
                clock = clock,
            )
        val engine =
            RestoreEngine(
                library = library,
                linkedSources = linkedSources,
                history = history,
                tracking = tracking,
                sources = sources,
                novelMarks = marks,
                blobs = blobs,
                retained = blobs.retained,
                installed = installed,
                downloads = downloads,
                downloadQueue = FakeDownloadQueue(downloads),
                titles = FakeLibrary(),
                errorLog = NoErrorLog,
                dispatchers = dispatchers,
            )
        val opener = BackupOpener(importers = emptyList(), cipher = cipher)
    }

    private fun scratch(block: suspend (Path) -> Unit) =
        runTest {
            val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-roundtrip-${Random.nextLong().toULong().toString(16)}"
            fileSystem.createDirectories(dir)
            try {
                block(dir)
            } finally {
                fileSystem.deleteRecursively(dir)
            }
        }

    private fun device() = Device(TestDispatcherProvider(kotlinx.coroutines.Dispatchers.Unconfined))

    private fun title(
        manga: String,
        shelves: Set<String> = emptySet(),
    ): LibraryEntry =
        LibraryEntry(
            series = SeriesRef("ext", manga),
            sourceLabel = "Source ext",
            title = "Title $manga",
            subtitle = null,
            coverUrl = "https://img.example/$manga.jpg",
            imageHeaders = null,
            genres = listOf("Action"),
            contentRating = ContentRating.Unknown,
            status = "ongoing",
            medium = SourceMedium.Comics,
            knownChapterCount = 12,
            newChapterCount = 0,
            pinned = false,
            trackerScore = null,
            latestChapterAtEpochMillis = null,
            addedAtEpochMillis = 100L,
            updatedAtEpochMillis = 200L,
            categoryIds = shelves,
            lastCheckedAtEpochMillis = null,
        )

    private fun Device.seeded(): Device {
        library.seed(
            titles = listOf(title("a", setOf("s1")), title("b")),
            shelves = listOf(Category(id = "s1", name = "Reading", sortOrder = 0, updatedAtEpochMillis = 1L)),
        )
        history.seed(
            history =
                listOf(
                    testHistoryRecord(mangaId = "a", chapterId = "c1"),
                    testHistoryRecord(mangaId = "b", chapterId = "c9", at = 2_000L),
                ),
        )
        return this
    }

    private suspend fun open(
        device: Device,
        file: Path,
        work: Path,
        password: String? = null,
    ): OpenedBackup {
        val result = device.opener.open(file, password, work)
        val opened = assertIs<Outcome.Success<OpenResult>>(result).value
        return assertIs<OpenResult.Opened>(opened).backup
    }

    private val everything = setOf(BackupSectionId.LibraryAndCategories, BackupSectionId.History)

    @Test
    fun `a plain backup restores the library and the history into an empty device`() =
        scratch { dir ->
            val source = device().seeded()
            val file = dir / "a.boundlessbk"
            val exported = source.exporter.export(everything, password = null, target = file) { _, _ -> }
            assertIs<Outcome.Success<*>>(exported)

            val target = device()
            val backup = open(target, file, dir / "work")
            assertEquals(BackupOrigin.BoundlessKmp, backup.origin)
            val progress = target.engine.restore(backup, everything).toList()
            val finished = assertIs<RestoreProgress.Finished>(progress.last())

            assertEquals(listOf("a", "b"), target.library.titles.map { it.series.mangaId })
            val shelves = assertIs<Outcome.Success<List<moe.boundless.core.model.backup.BackupCategory>>>(target.library.categories()).value
            assertEquals(listOf("Reading"), shelves.map { it.category.name })
            assertEquals(
                setOf(shelves.single().category.id),
                target.library.titles
                    .first { it.series.mangaId == "a" }
                    .categoryIds,
            )
            assertEquals(2, target.history.history.size)
            assertTrue(finished.summary.isClean)
            backup.close()
        }

    @Test
    fun `the copies linked to a title travel in the file and are linked again on restore`() =
        scratch { dir ->
            val source = device().seeded()
            source.linkedSources.seed(
                SeriesRef("ext", "a"),
                LinkedSource(SeriesRef("two", "x"), "Two"),
                LinkedSource(SeriesRef("three", "y"), "Three"),
            )
            val file = dir / "a.boundlessbk"
            source.exporter.export(everything, null, file) { _, _ -> }

            val target = device()
            val backup = open(target, file, dir / "work")
            val records = assertIs<Outcome.Success<*>>(backup.reader().library()).value as Sequence<*>
            assertEquals(1, records.count { (it as moe.boundless.data.backup.format.BackupLibraryRecord).linkedSourcesJson != null })
            target.engine.restore(backup, everything).toList()
            target.engine.restore(backup, everything).toList()

            val links = (target.linkedSources.all() as Outcome.Success).value
            assertEquals(
                mapOf(
                    SeriesRef(
                        "ext",
                        "a",
                    ) to listOf(LinkedSource(SeriesRef("two", "x"), "Two"), LinkedSource(SeriesRef("three", "y"), "Three")),
                ),
                links,
            )
            backup.close()
        }

    @Test
    fun `restoring the same file twice adds nothing the second time`() =
        scratch { dir ->
            val source = device().seeded()
            val file = dir / "a.boundlessbk"
            source.exporter.export(everything, null, file) { _, _ -> }
            val target = device()
            val backup = open(target, file, dir / "work")

            target.engine.restore(backup, everything).toList()
            val second =
                target.engine
                    .restore(backup, everything)
                    .toList()
                    .last()

            val library = assertIs<RestoreProgress.Finished>(second).summary.results.getValue(BackupSectionId.LibraryAndCategories)
            assertEquals(0, library.added)
            assertEquals(2, target.library.titles.size)
            backup.close()
        }

    @Test
    fun `the preview counts what a restore would add and a section the file lacks is empty`() =
        scratch { dir ->
            val source = device()
            source.library.seed(titles = listOf(title("a"), title("b")))
            val file = dir / "a.boundlessbk"
            source.exporter.export(setOf(BackupSectionId.LibraryAndCategories), null, file) { _, _ -> }
            val target = device()
            val backup = open(target, file, dir / "work")

            val preview =
                assertIs<Outcome.Success<*>>(
                    target.engine.preview(backup, everything),
                ).value as moe.boundless.core.model.backup.RestorePreview

            assertEquals(2, assertNotNull(preview[BackupSectionId.LibraryAndCategories]).toAdd)
            assertEquals(0, assertNotNull(preview[BackupSectionId.History]).toAdd)
            backup.close()
        }

    @Test
    fun `completed downloads are written and queued again for an installed source`() =
        scratch { dir ->
            val source = device()

            fun completed(
                ext: String,
                chapter: String,
            ) = DownloadRecord(
                ChapterRef(SeriesRef(ext, "m1"), chapter),
                "Title m1",
                "Chapter $chapter",
                null,
                DownloadTrigger.Manual,
                status = DownloadStatus.Completed,
                pageCount = 3,
                downloadedPageCount = 3,
                completedAtEpochMillis = 5_000L,
            )
            source.downloads.seed(completed("ext", "c1"))
            source.downloads.seed(completed("ext", "c2"))
            source.downloads.seed(completed("gone", "c9"))
            val file = dir / "a.boundlessbk"
            val sections = setOf(BackupSectionId.Downloads)
            assertIs<Outcome.Success<*>>(source.exporter.export(sections, null, file) { _, _ -> })

            val target = device()
            target.installed.add(testInstalled(id = "ext"))
            target.library.seed(titles = listOf(title("m1")))
            val backup = open(target, file, dir / "work")
            val progress = target.engine.restore(backup, sections).toList()

            val result = assertIs<RestoreProgress.Finished>(progress.last()).summary.results.getValue(BackupSectionId.Downloads)
            assertEquals(2, result.added)
            assertEquals(1, result.notes.size)
            assertEquals(listOf("c1", "c2"), target.downloads.queue().map { it.chapter.chapterId })
            backup.close()
        }

    @Test
    fun `an encrypted backup asks for a password and opens only with the right one`() =
        scratch { dir ->
            val source = device().seeded()
            val file = dir / "a.boundlessbk"
            source.exporter.export(everything, password = "hunter2", target = file) { _, _ -> }
            val target = device()

            val first = target.opener.open(file, password = null, workDir = dir / "work")
            assertEquals(OpenResult.PasswordRequired, assertIs<Outcome.Success<OpenResult>>(first).value)
            val wrong = target.opener.open(file, password = "nope", workDir = dir / "work")
            assertIs<Outcome.Failure>(wrong)
            val backup = open(target, file, dir / "work", password = "hunter2")

            assertEquals(BackupOrigin.BoundlessKmp, backup.origin)
            backup.close()
        }

    @Test
    fun `a section that fails does not stop the next one`() =
        scratch { dir ->
            val source = device().seeded()
            val file = dir / "a.boundlessbk"
            source.exporter.export(everything, null, file) { _, _ -> }
            val target = device()
            target.library.failWith = AppError.Storage("The library is locked.")
            val backup = open(target, file, dir / "work")

            val finished =
                assertIs<RestoreProgress.Finished>(
                    target.engine
                        .restore(backup, everything)
                        .toList()
                        .last(),
                )

            assertIs<SectionResult.Failed>(finished.summary.results.getValue(BackupSectionId.LibraryAndCategories))
            assertIs<SectionResult.Done>(finished.summary.results.getValue(BackupSectionId.History))
            assertEquals(2, target.history.history.size)
            backup.close()
        }

    @Test
    fun `an export with nothing chosen fails and writes no file`() =
        scratch { dir ->
            val source = device().seeded()
            val file = dir / "a.boundlessbk"

            val exported = source.exporter.export(emptySet(), null, file) { _, _ -> }

            assertIs<Outcome.Failure>(exported)
            assertTrue(!fileSystem.exists(file))
        }
}
