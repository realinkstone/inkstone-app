package moe.boundless.feature.settings.local.folders

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.data.local.FolderSummary
import moe.boundless.data.local.folders.AddedFolder
import moe.boundless.data.local.folders.FolderGrant
import moe.boundless.data.local.folders.FolderKind
import moe.boundless.data.local.folders.FolderScanReport
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.data.local.folders.FolderState
import moe.boundless.data.local.folders.ScanPhase
import moe.boundless.data.local.folders.ScanProgress
import moe.boundless.data.local.folders.WatchedFolder
import moe.boundless.data.local.folders.WatchedFolders
import moe.boundless.feature.settings.local.FakeLocalLibrary
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeWatchedFolders(
    initial: List<WatchedFolder> = emptyList(),
) : WatchedFolders {
    val rows = MutableStateFlow(initial)

    override val folders: Flow<List<WatchedFolder>> = rows

    override suspend fun all(): List<WatchedFolder> = rows.value

    override suspend fun byId(id: String): WatchedFolder? = rows.value.firstOrNull { it.id == id }

    override suspend fun add(grant: FolderGrant): AddedFolder {
        val existing = rows.value.firstOrNull { it.identityKey == grant.identityKey }
        if (existing != null) return AddedFolder(existing, added = false)
        val created = folder("f${rows.value.size + 1}", grant.name, grant.identityKey)
        rows.value += created
        return AddedFolder(created, added = true)
    }

    override suspend fun relink(
        id: String,
        grant: FolderGrant,
    ) = update(id) { it.copy(uri = grant.uri, identityKey = grant.identityKey, state = FolderState.Ok, lastError = null) }

    override suspend fun update(
        id: String,
        change: (WatchedFolder) -> WatchedFolder,
    ) {
        rows.value = rows.value.map { if (it.id == id) change(it) else it }
    }

    override suspend fun remove(id: String): WatchedFolder? =
        rows.value.firstOrNull { it.id == id }.also {
            rows.value =
                rows.value.filterNot { f -> f.id == id }
        }

    override suspend fun ignoreSeries(
        folderId: String,
        seriesId: String,
    ) = update(folderId) { it.copy(ignoredSeriesIds = it.ignoredSeriesIds + seriesId) }
}

private class FakeScanner(
    private val folders: FakeWatchedFolders,
    override val supported: Boolean = true,
) : FolderScanner {
    val progressRows = MutableStateFlow<Map<String, ScanProgress>>(emptyMap())
    val scans = mutableListOf<Pair<String, Boolean>>()
    val removed = mutableListOf<Pair<String, Boolean>>()
    var relinked: Pair<String, FolderGrant>? = null
    var missingRemoved = 2

    override val progress: StateFlow<Map<String, ScanProgress>> = progressRows

    override suspend fun scan(
        folderId: String,
        manual: Boolean,
    ) {
        scans += folderId to manual
    }

    override suspend fun scanAll(manual: Boolean) {
        for (folder in folders.all()) scan(folder.id, manual)
    }

    override fun cancel(folderId: String) = Unit

    override suspend fun addFolder(grant: FolderGrant): AddedFolder = folders.add(grant).also { scans += it.folder.id to true }

    override suspend fun relink(
        folderId: String,
        grant: FolderGrant,
    ) {
        relinked = folderId to grant
        folders.relink(folderId, grant)
    }

    override suspend fun removeFolder(
        folderId: String,
        deleteCopies: Boolean,
    ) {
        removed += folderId to deleteCopies
        folders.remove(folderId)
    }

    override suspend fun removeMissingChapters(folderId: String): Int = missingRemoved

    override fun start() = Unit

    override fun resumed() = Unit
}

private fun folder(
    id: String,
    name: String,
    identity: String = "/$name",
) = WatchedFolder(id, name, FolderKind.Path, identity, null, identity, identity, addedAtEpochMillis = 1)

private fun pick(
    name: String,
    identity: String = "/$name",
) = FolderPick(name, FolderPickKind.Path, identity, null, identity, identity)

class LibraryFoldersViewModelTest {
    private fun make(
        store: ViewModelStore,
        folders: FakeWatchedFolders,
        scanner: FakeScanner,
        library: FakeLocalLibrary = FakeLocalLibrary(),
    ): LibraryFoldersViewModel {
        val factory =
            viewModelFactory { addInitializer(LibraryFoldersViewModel::class) { LibraryFoldersViewModel(folders, library, scanner) } }
        return ViewModelProvider.create(store, factory)[LibraryFoldersViewModel::class]
    }

    @Test
    fun `a device that cannot watch folders says so`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val folders = FakeWatchedFolders()
            val vm = make(store, folders, FakeScanner(folders, supported = false))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.supported)
            store.clear()
        }

    @Test
    fun `the rows follow the folders their counts and the scan in progress`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val folders =
                FakeWatchedFolders(
                    listOf(
                        folder(
                            "f1",
                            "Manga",
                        ).copy(lastReport = FolderScanReport(added = 3, failed = 1, messages = listOf("a.cbz: broken"), atEpochMillis = 5)),
                    ),
                )
            val scanner = FakeScanner(folders)
            val library =
                FakeLocalLibrary().also {
                    it.summaries.value =
                        mapOf(
                            "f1" to FolderSummary(titles = 2, chapters = 9, missing = 1),
                        )
                }
            val vm = make(store, folders, scanner, library)
            dispatcher.scheduler.advanceUntilIdle()

            val row =
                vm.state.value.folders
                    .single()
            assertEquals("Manga", row.name)
            assertEquals(2, row.titles)
            assertEquals(9, row.chapters)
            assertEquals(1, row.missingChapters)
            assertEquals(1, row.failedFiles)
            assertNull(row.scan)
            assertFalse(vm.state.value.scanningAny)

            scanner.progressRows.value = mapOf("f1" to ScanProgress(ScanPhase.Importing, done = 2, total = 4, name = "Chapter 3"))
            dispatcher.scheduler.advanceUntilIdle()
            val scanning =
                vm.state.value.folders
                    .single()
                    .scan
            assertNotNull(scanning)
            assertEquals(FolderScanStep.Importing, scanning.step)
            assertEquals(0.5f, scanning.fraction)
            assertTrue(vm.state.value.scanningAny)
            store.clear()
        }

    @Test
    fun `a state the folder is in reads as its health`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val folders =
                FakeWatchedFolders(
                    listOf(
                        folder("a", "A").copy(state = FolderState.NeedsReauth),
                        folder("b", "B").copy(state = FolderState.Missing),
                        folder("c", "C").copy(state = FolderState.Unreadable, lastError = "Cannot list"),
                    ),
                )
            val vm = make(store, folders, FakeScanner(folders))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                listOf(FolderHealth.NeedsReauth, FolderHealth.Missing, FolderHealth.Unreadable),
                vm.state.value.folders
                    .map { it.health },
            )
            assertEquals(
                "Cannot list",
                vm.state.value.folders
                    .last()
                    .lastError,
            )
            store.clear()
        }

    @Test
    fun `adding a folder scans it and says so and the same folder again says it was already there`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val folders = FakeWatchedFolders()
            val scanner = FakeScanner(folders)
            val vm = make(store, folders, scanner)
            vm.onEvent(LibraryFoldersEvent.Add(pick("Manga")))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                "Added \"Manga\". Scanning it now.",
                vm.state.value.message
                    ?.text,
            )
            assertEquals(listOf("f1" to true), scanner.scans)

            vm.onEvent(
                LibraryFoldersEvent.MessageShown(
                    vm.state.value.message!!
                        .id,
                ),
            )
            vm.onEvent(LibraryFoldersEvent.Add(pick("Manga")))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                "\"Manga\" is already a library folder. Scanning it again.",
                vm.state.value.message
                    ?.text,
            )
            store.clear()
        }

    @Test
    fun `rescan auto scan restore and remove reach the scanner and the store`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val folders = FakeWatchedFolders(listOf(folder("f1", "Manga").copy(ignoredSeriesIds = listOf("s1"))))
            val scanner = FakeScanner(folders)
            val vm = make(store, folders, scanner)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LibraryFoldersEvent.Rescan("f1"))
            vm.onEvent(LibraryFoldersEvent.SetAutoScan("f1", false))
            vm.onEvent(LibraryFoldersEvent.RestoreIgnored("f1"))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(folders.byId("f1")!!.autoScan)
            assertTrue(folders.byId("f1")!!.ignoredSeriesIds.isEmpty())
            assertEquals(listOf("f1" to true, "f1" to true), scanner.scans)

            vm.onEvent(LibraryFoldersEvent.Remove("f1", deleteCopies = true))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf("f1" to true), scanner.removed)
            assertTrue(
                vm.state.value.folders
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `reconnecting hands the new grant to the scanner and removing missing chapters says how many`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val folders = FakeWatchedFolders(listOf(folder("f1", "Manga")))
            val scanner = FakeScanner(folders)
            val vm = make(store, folders, scanner)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LibraryFoldersEvent.Reconnect("f1", pick("Manga", "/moved")))
            vm.onEvent(LibraryFoldersEvent.RemoveMissing("f1"))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals("f1", scanner.relinked?.first)
            assertEquals("/moved", scanner.relinked?.second?.identityKey)
            assertEquals(
                "Removed 2 chapters.",
                vm.state.value.message
                    ?.text,
            )
            store.clear()
        }
}
