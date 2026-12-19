@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.backup.screen

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.open.BackupOpener
import moe.boundless.data.testing.FakeBackupCipher
import moe.boundless.data.testing.FakeBackupSchedulePreferences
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
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.auto.AutoBackupRunner
import moe.boundless.feature.backup.auto.SnapshotStore
import moe.boundless.feature.backup.engine.BackupExporter
import moe.boundless.feature.backup.engine.DefaultBackupService
import moe.boundless.feature.backup.engine.RestoreEngine
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** The Backup page over fakes and a real scratch folder: each flow from the first event to the state it ends in. */
class BackupViewModelTest {
    private val fileSystem = FileSystem.SYSTEM
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_000_000_000L)
        }

    private class Rig(
        val dir: Path,
        val library: FakeLibraryBackup,
        val history: FakeHistoryBackup,
        val schedule: FakeBackupSchedulePreferences,
        val store: SnapshotStore,
        val directories: BackupDirectories,
        val exporter: BackupExporter,
        val holder: ViewModelStore,
        val viewModel: BackupViewModel,
    ) {
        val state get() = viewModel.state.value

        fun send(event: BackupEvent) = viewModel.onEvent(event)
    }

    private fun rigTest(block: suspend (Rig) -> Unit) =
        runTest {
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-vm-${Random.nextLong().toULong().toString(16)}"
            fileSystem.createDirectories(dir)
            try {
                block(rig(dir, TestDispatcherProvider(dispatcher)))
            } finally {
                Dispatchers.resetMain()
                fileSystem.deleteRecursively(dir)
            }
        }

    private fun rig(
        dir: Path,
        dispatchers: TestDispatcherProvider,
    ): Rig {
        val library = FakeLibraryBackup()
        val history = FakeHistoryBackup()
        val tracking = FakeTrackingLinks()
        val sources = FakeSourcesBackup()
        val marks = FakeNovelMarksBackup()
        val blobs = FakePreferenceBlobs()
        val cipher = FakeBackupCipher()
        val schedule = FakeBackupSchedulePreferences()
        val directories = BackupDirectories(cache = dir / "cache", snapshots = dir / "snapshots")
        val downloads = FakeDownloadStore()
        val exporter =
            BackupExporter(
                library,
                FakeLinkedSources(library),
                history,
                tracking,
                sources,
                marks,
                blobs,
                blobs.retained,
                downloads,
                cipher,
                clock,
            )
        val engine =
            RestoreEngine(
                library,
                FakeLinkedSources(library),
                history,
                tracking,
                sources,
                marks,
                blobs,
                blobs.retained,
                FakeInstalledSourceRepository(),
                downloads,
                FakeDownloadQueue(downloads),
                FakeLibrary(),
                NoErrorLog,
                dispatchers,
            )
        val service = DefaultBackupService(exporter, BackupOpener(emptyList(), cipher), engine, directories, dispatchers)
        val store = SnapshotStore(directories)
        val runner = AutoBackupRunner(service, store, schedule, NoErrorLog, clock, dispatchers)
        val holder = ViewModelStore()
        val viewModel =
            ViewModelProvider.create(
                holder,
                viewModelFactory {
                    addInitializer(
                        BackupViewModel::class,
                    ) { BackupViewModel(service, runner, store, schedule, directories, dispatchers, clock) }
                },
            )[BackupViewModel::class]
        return Rig(dir, library, history, schedule, store, directories, exporter, holder, viewModel)
    }

    private fun title(manga: String): LibraryEntry =
        LibraryEntry(
            series = SeriesRef("ext", manga),
            sourceLabel = "Source ext",
            title = "Title $manga",
            subtitle = null,
            coverUrl = null,
            imageHeaders = null,
            genres = emptyList(),
            contentRating = ContentRating.Unknown,
            status = null,
            medium = SourceMedium.Comics,
            knownChapterCount = 3,
            newChapterCount = 0,
            pinned = false,
            trackerScore = null,
            latestChapterAtEpochMillis = null,
            addedAtEpochMillis = 100L,
            updatedAtEpochMillis = 200L,
            categoryIds = emptySet(),
            lastCheckedAtEpochMillis = null,
        )

    private val libraryAndHistory = setOf(BackupSectionId.LibraryAndCategories, BackupSectionId.History)

    // A backup file written by the same engine, from a device that has two titles and a history row.
    private suspend fun Rig.backupFile(password: String? = null): Path {
        val source = FakeLibraryBackup().also { it.seed(titles = listOf(title("a"), title("b"))) }
        val sourceHistory = FakeHistoryBackup().also { it.seed(history = listOf(testHistoryRecord(mangaId = "a"))) }
        val blobs = FakePreferenceBlobs()
        val writer =
            BackupExporter(
                source,
                FakeLinkedSources(source),
                sourceHistory,
                FakeTrackingLinks(),
                FakeSourcesBackup(),
                FakeNovelMarksBackup(),
                blobs,
                blobs.retained,
                FakeDownloadStore(),
                FakeBackupCipher(),
                clock,
            )
        fileSystem.createDirectories(dir / "picked")
        val file = dir / "picked" / "file.boundlessbk"
        writer.export(libraryAndHistory, password, file) { _, _ -> }
        return file
    }

    @Test
    fun `the page loads the schedule and lists no snapshots on a fresh install`() =
        rigTest { rig ->
            assertTrue(rig.state.isLoaded)
            assertFalse(rig.state.schedule.enabled)
            assertTrue(rig.state.snapshots.isEmpty())
            assertTrue(rig.state.snapshotsLoaded)
        }

    @Test
    fun `switching on automatic backup and the interval is stored`() =
        rigTest { rig ->
            rig.send(BackupEvent.SetAutoBackup(true))
            rig.send(BackupEvent.SetInterval(48))

            assertTrue(rig.schedule.current.enabled)
            assertEquals(48, rig.schedule.current.intervalHours)
        }

    @Test
    fun `back up now writes a snapshot says so and lists it`() =
        rigTest { rig ->
            rig.library.seed(titles = listOf(title("a")))

            rig.send(BackupEvent.BackUpNow)

            assertEquals(1, rig.state.snapshots.size)
            assertEquals(1, rig.store.list().size)
            assertFalse(assertNotNull(rig.state.message).isError)
            assertNotNull(rig.schedule.current.lastAtEpochMillis)
        }

    @Test
    fun `the export flow goes from the groups to a password to a file to share`() =
        rigTest { rig ->
            rig.library.seed(titles = listOf(title("a")))

            rig.send(BackupEvent.StartExport)
            val choosing = assertIs<BackupFlow.ChoosingExport>(rig.state.flow)
            assertTrue(choosing.groups.any { it.selected })

            rig.send(BackupEvent.ContinueExport)
            assertIs<BackupFlow.AskingExportPassword>(rig.state.flow)

            rig.send(BackupEvent.ConfirmExport(password = null))
            assertIs<BackupFlow.Idle>(rig.state.flow)
            val request = assertIs<BackupRequest.ShareFile>(assertNotNull(rig.state.request))
            assertTrue(request.name.endsWith(".boundlessbk"))
            assertTrue(fileSystem.exists(request.path.toPath()))

            rig.send(BackupEvent.RequestHandled(request.requestId))
            assertNull(rig.state.request)
        }

    @Test
    fun `a shared export is deleted when the page is left`() =
        rigTest { rig ->
            rig.library.seed(titles = listOf(title("a")))
            rig.send(BackupEvent.StartExport)
            rig.send(BackupEvent.ContinueExport)
            rig.send(BackupEvent.ConfirmExport(password = null))
            val request = assertIs<BackupRequest.ShareFile>(assertNotNull(rig.state.request))
            rig.send(BackupEvent.RequestHandled(request.requestId))
            assertTrue(fileSystem.exists(request.path.toPath()))

            rig.holder.clear()

            assertFalse(fileSystem.exists(request.path.toPath()))
        }

    @Test
    fun `cancelling the export dialog returns to the page`() =
        rigTest { rig ->
            rig.send(BackupEvent.StartExport)
            rig.send(BackupEvent.Cancel)

            assertIs<BackupFlow.Idle>(rig.state.flow)
        }

    @Test
    fun `a picked file shows its sections with counts and a restore adds the titles`() =
        rigTest { rig ->
            val file = rig.backupFile()

            rig.send(BackupEvent.FilePicked(file.toString()))
            val choosing = assertIs<BackupFlow.ChoosingRestore>(rig.state.flow)
            assertFalse(choosing.isReadingPreview)
            val library = choosing.rows.first { it.section == BackupSectionId.LibraryAndCategories }
            assertEquals(RestoreAvailability.Available, library.availability)
            assertEquals(2, assertNotNull(library.preview).toAdd)
            assertEquals(RestoreAvailability.NotInFile, choosing.rows.first { it.section == BackupSectionId.TrackingLinks }.availability)

            rig.send(BackupEvent.ConfirmRestore)

            val finished = assertIs<BackupFlow.Finished>(rig.state.flow)
            assertEquals(2, rig.library.titles.size)
            assertEquals(1, rig.history.history.size)
            assertTrue(
                finished.summary.results
                    .getValue(BackupSectionId.LibraryAndCategories)
                    .added == 2,
            )
            assertEquals(1, rig.store.list().size)
            rig.send(BackupEvent.DismissResult)
            assertIs<BackupFlow.Idle>(rig.state.flow)
        }

    @Test
    fun `with the safety snapshot off a restore writes no snapshot`() =
        rigTest { rig ->
            rig.send(BackupEvent.SetSafetySnapshot(false))
            val file = rig.backupFile()

            rig.send(BackupEvent.FilePicked(file.toString()))
            rig.send(BackupEvent.ConfirmRestore)

            assertIs<BackupFlow.Finished>(rig.state.flow)
            assertTrue(rig.store.list().isEmpty())
        }

    @Test
    fun `an encrypted file asks for the password and says when it was wrong`() =
        rigTest { rig ->
            val file = rig.backupFile(password = "hunter2")

            rig.send(BackupEvent.FilePicked(file.toString()))
            assertEquals(BackupFlow.AskingPassword(wrong = false, unlocking = false), rig.state.flow)

            rig.send(BackupEvent.PasswordEntered("nope"))
            assertEquals(BackupFlow.AskingPassword(wrong = true, unlocking = false), rig.state.flow)

            rig.send(BackupEvent.PasswordEntered("hunter2"))
            assertIs<BackupFlow.ChoosingRestore>(rig.state.flow)
        }

    @Test
    fun `leaving the restore dialog deletes the copy the picker made but not a snapshot`() =
        rigTest { rig ->
            val file = rig.backupFile()

            rig.send(BackupEvent.FilePicked(file.toString()))
            rig.send(BackupEvent.Cancel)

            assertIs<BackupFlow.Idle>(rig.state.flow)
            assertFalse(fileSystem.exists(file))
        }

    @Test
    fun `deleting a snapshot removes it from the list and the folder`() =
        rigTest { rig ->
            rig.send(BackupEvent.BackUpNow)
            val name =
                rig.state.snapshots
                    .single()
                    .fileName

            rig.send(BackupEvent.DeleteSnapshot(name))

            assertTrue(rig.state.snapshots.isEmpty())
            assertTrue(rig.store.list().isEmpty())
        }
}
