package moe.boundless.feature.settings.local

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.local.FolderPreview
import moe.boundless.data.local.FolderSummary
import moe.boundless.data.local.ImportReport
import moe.boundless.data.local.ImportTarget
import moe.boundless.data.local.ImportedChapter
import moe.boundless.data.local.ImportedSeries
import moe.boundless.data.local.LocalFiles
import moe.boundless.data.local.LocalImporter
import moe.boundless.data.local.LocalLibrary
import moe.boundless.data.local.LocalMedium
import moe.boundless.data.local.PickedFile
import moe.boundless.data.local.PickedFolder
import moe.boundless.data.local.SkippedFile
import moe.boundless.feature.settings.runSettingsScreenTest
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeLocalLibrary(
    initial: List<ImportedSeries> = emptyList(),
    counts: Map<String, Int> = emptyMap(),
) : LocalLibrary {
    val rows = MutableStateFlow(initial)
    val countRows = MutableStateFlow(counts)
    var removed = emptyList<String>()
    var bytes = 0L

    override fun observeSeries(): Flow<List<ImportedSeries>> = rows

    override fun observeChapterCounts(): Flow<Map<String, Int>> = countRows

    override suspend fun chapterCounts(): Map<String, Int> = countRows.value

    override fun observeHasTitles(): Flow<Boolean> = rows.map { it.isNotEmpty() }

    override suspend fun series(id: String): ImportedSeries? = rows.value.firstOrNull { it.id == id }

    override suspend fun allSeries(): List<ImportedSeries> = rows.value

    override suspend fun chapters(seriesId: String): List<ImportedChapter> = emptyList()

    override suspend fun chapter(
        seriesId: String,
        chapterId: String,
    ): ImportedChapter? = null

    override suspend fun maxNumber(seriesId: String): Double = 0.0

    override suspend fun totalBytes(): Long = bytes

    override suspend fun addSeries(series: ImportedSeries) {
        rows.value += series
    }

    override suspend fun addChapter(chapter: ImportedChapter) = Unit

    override suspend fun updateDetails(
        id: String,
        title: String,
        author: String?,
        summary: String?,
    ) {
        rows.value = rows.value.map { if (it.id == id) it.copy(title = title, author = author, summary = summary) else it }
    }

    override suspend fun updateCover(
        id: String,
        coverFile: String?,
        checkVersion: Int?,
    ) = Unit

    override suspend fun renameChapter(
        seriesId: String,
        chapterId: String,
        title: String,
    ) = Unit

    override suspend fun setPageCount(
        seriesId: String,
        chapterId: String,
        pageCount: Int,
    ) = Unit

    override suspend fun seriesForFolder(folderId: String): List<ImportedSeries> = rows.value.filter { it.sourceFolderId == folderId }

    override suspend fun chaptersForFolder(folderId: String): List<ImportedChapter> = emptyList()

    val summaries = MutableStateFlow<Map<String, FolderSummary>>(emptyMap())

    override fun observeFolderSummaries(): Flow<Map<String, FolderSummary>> = summaries

    override suspend fun setSourceMissing(
        seriesId: String,
        chapterId: String,
        missing: Boolean,
    ) = Unit

    override suspend fun moveChapterSource(
        seriesId: String,
        chapterId: String,
        sourceKey: String,
        fingerprint: String,
        fileName: String?,
    ) = Unit

    override suspend fun replaceChapter(chapter: ImportedChapter) = Unit

    override suspend fun setSeriesFolder(
        seriesId: String,
        folderId: String,
        dirKey: String,
    ) = Unit

    override suspend fun detachFolder(folderId: String) = Unit

    override suspend fun adoptFolderOrphans(folderId: String) = Unit

    override suspend fun removeSeries(id: String) {
        removed += id
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun removeChapter(
        seriesId: String,
        chapterId: String,
    ) = Unit
}

private class FakeImporter(
    var answer: Outcome<ImportReport> = Outcome.Success(ImportReport("local-1", 2, emptyList())),
    var folderChapters: List<String> = listOf("Chapter 1", "Chapter 2"),
    var pictureBooks: Set<String> = emptySet(),
) : LocalImporter {
    var seen: Pair<List<PickedFile>, ImportTarget>? = null
    var seenFolder: Pair<PickedFolder, ImportTarget>? = null

    override suspend fun previewFolder(folder: PickedFolder): FolderPreview = FolderPreview(folderChapters, pictureBooks)

    override suspend fun pictureBooks(files: List<PickedFile>): Set<String> = pictureBooks

    override suspend fun importFolder(
        folder: PickedFolder,
        target: ImportTarget,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ImportReport> {
        seenFolder = folder to target
        onProgress(1, 2)
        return answer
    }

    override suspend fun import(
        files: List<PickedFile>,
        target: ImportTarget,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ImportReport> {
        seen = files to target
        onProgress(1, files.size)
        return answer
    }
}

private fun series(
    id: String,
    title: String = id,
    medium: LocalMedium = LocalMedium.Comics,
    cover: String? = null,
) = ImportedSeries(id, title, null, null, cover, medium, createdAtEpochMillis = 1L)

class LocalFilesViewModelTest {
    private val files = LocalFiles("/data/local_imports".toPath())

    private fun make(
        store: ViewModelStore,
        library: FakeLocalLibrary,
        importer: FakeImporter = FakeImporter(),
    ): LocalFilesViewModel {
        val factory = viewModelFactory { addInitializer(LocalFilesViewModel::class) { LocalFilesViewModel(library, importer, files) } }
        return ViewModelProvider.create(store, factory)[LocalFilesViewModel::class]
    }

    @Test
    fun `the titles follow the library with their chapter counts and cover addresses`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val library =
                FakeLocalLibrary(
                    listOf(series("a", "Alpha", cover = "cover.jpg"), series("b", "Beta", LocalMedium.Novel)),
                    mapOf("a" to 3),
                )
            library.bytes = 1234
            val vm = make(store, library)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertEquals(1234L, state.totalBytes)
            assertEquals(listOf("Alpha", "Beta"), state.titles.map { it.title })
            assertEquals(listOf(3, 0), state.titles.map { it.chapterCount })
            assertEquals(listOf(false, true), state.titles.map { it.isNovel })
            assertEquals("file:///data/local_imports/a/cover.jpg", state.titles[0].coverUrl)
            assertNull(state.titles[1].coverUrl)
            store.clear()
        }

    @Test
    fun `picking files opens the choice with a suggested title and the titles of the same medium`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val library = FakeLocalLibrary(listOf(series("c1", "Comic"), series("n1", "Novel", LocalMedium.Novel)))
            val vm = make(store, library)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(
                LocalFilesEvent.FilesPicked(
                    listOf(PickedPath("Dungeon Vol 1.cbz", "/cache/1"), PickedPath("Dungeon Vol 2.cbz", "/cache/2")),
                ),
            )
            dispatcher.scheduler.advanceUntilIdle()

            val phase = assertIs<ImportPhase.Choosing>(vm.state.value.phase)
            assertEquals("Dungeon", phase.suggestedTitle)
            assertEquals(listOf("Dungeon Vol 1.cbz", "Dungeon Vol 2.cbz"), phase.fileNames)
            assertEquals(listOf("Comic"), phase.existing.map { it.title })
            store.clear()
        }

    @Test
    fun `a pick of both mediums offers no existing title`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary(listOf(series("c1"))))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("a.cbz", "/c/1"), PickedPath("b.epub", "/c/2"))))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(assertIs<ImportPhase.Choosing>(vm.state.value.phase).existing.isEmpty())
            store.clear()
        }

    @Test
    fun `an epub the importer says is made of pictures is a comic and offers the comic titles`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val library = FakeLocalLibrary(listOf(series("c1", "Comic"), series("n1", "Novel", LocalMedium.Novel)))
            val vm = make(store, library, FakeImporter(pictureBooks = setOf("Manga Vol 1.epub")))
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("Manga Vol 1.epub", "/c/1"))))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(listOf("Comic"), assertIs<ImportPhase.Choosing>(vm.state.value.phase).existing.map { it.title })
            store.clear()
        }

    @Test
    fun `importing as a new title hands the files to the importer as temporary copies and shows the result`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val importer =
                FakeImporter(
                    Outcome.Success(ImportReport("local-9", 1, listOf(SkippedFile("b.bin", "This type of file isn't supported.")))),
                )
            val vm = make(store, FakeLocalLibrary(), importer)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("a.cbz", "/c/1"), PickedPath("b.bin", "/c/2"))))
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.ImportAsNew("My Title"))
            dispatcher.scheduler.advanceUntilIdle()

            val (given, target) = assertNotNull(importer.seen)
            assertEquals(listOf("a.cbz", "b.bin"), given.map { it.name })
            assertTrue(given.all { it.temporary })
            assertEquals(ImportTarget.NewTitle("My Title"), target)
            val phase = assertIs<ImportPhase.Finished>(vm.state.value.phase)
            assertEquals("local-9", phase.seriesId)
            assertEquals(1, phase.imported)
            assertEquals(listOf(SkippedRow("b.bin", "This type of file isn't supported.")), phase.skipped)
            assertNull(phase.failure)

            vm.onEvent(LocalFilesEvent.DismissResult)
            assertEquals(ImportPhase.Idle, vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `two or more books picked together ask for no name because each becomes a title of its own`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary(listOf(series("n1", "Novel", LocalMedium.Novel))))
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("One.epub", "/c/1"), PickedPath("Two.EPUB", "/c/2"))))
            dispatcher.scheduler.advanceUntilIdle()

            val phase = assertIs<ImportPhase.Choosing>(vm.state.value.phase)
            assertTrue(phase.separateBooks)
            // The books can still all be added to a title the reader has.
            assertEquals(listOf("Novel"), phase.existing.map { it.title })
            store.clear()
        }

    @Test
    fun `one book or volumes of a comic or a book with a text file are not separate books`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary())
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("One.epub", "/c/1"))))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(assertIs<ImportPhase.Choosing>(vm.state.value.phase).separateBooks)
            vm.onEvent(LocalFilesEvent.DismissChoice)

            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("Vol 1.cbz", "/c/2"), PickedPath("Vol 2.cbz", "/c/3"))))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(assertIs<ImportPhase.Choosing>(vm.state.value.phase).separateBooks)
            vm.onEvent(LocalFilesEvent.DismissChoice)

            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("One.epub", "/c/4"), PickedPath("notes.txt", "/c/5"))))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(assertIs<ImportPhase.Choosing>(vm.state.value.phase).separateBooks)
            store.clear()
        }

    @Test
    fun `books that became several titles finish with the count and no single title to open`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val importer = FakeImporter(Outcome.Success(ImportReport("local-1", 3, emptyList(), listOf("local-1", "local-2", "local-3"))))
            val vm = make(store, FakeLocalLibrary(), importer)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(
                LocalFilesEvent.FilesPicked(
                    listOf(PickedPath("a.epub", "/c/1"), PickedPath("b.epub", "/c/2"), PickedPath("c.epub", "/c/3")),
                ),
            )
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.ImportAsNew("ignored"))
            dispatcher.scheduler.advanceUntilIdle()

            val phase = assertIs<ImportPhase.Finished>(vm.state.value.phase)
            assertNull(phase.seriesId)
            assertEquals(3, phase.titles)
            assertEquals(3, phase.imported)
            store.clear()
        }

    @Test
    fun `a pick that made one title still opens it`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary(), FakeImporter(Outcome.Success(ImportReport("local-9", 1, emptyList()))))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("a.epub", "/c/1"))))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.ImportAsNew("A"))
            dispatcher.scheduler.advanceUntilIdle()

            val phase = assertIs<ImportPhase.Finished>(vm.state.value.phase)
            assertEquals("local-9", phase.seriesId)
            assertEquals(1, phase.titles)
            store.clear()
        }

    @Test
    fun `importing into a title and a failed import`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val importer =
                FakeImporter(
                    Outcome.Failure(AppError.InvalidInput("Comics and prose can't be imported together; pick one medium at a time.")),
                )
            val vm = make(store, FakeLocalLibrary(listOf(series("c1"))), importer)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("a.cbz", "/c/1"))))
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.ImportInto("c1"))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ImportTarget.ExistingTitle("c1"), importer.seen?.second)
            val phase = assertIs<ImportPhase.Finished>(vm.state.value.phase)
            assertNull(phase.seriesId)
            assertEquals("Comics and prose can't be imported together; pick one medium at a time.", phase.failure)
            store.clear()
        }

    @Test
    fun `dismissing the choice drops the pick and importing without a pick does nothing`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val importer = FakeImporter()
            val vm = make(store, FakeLocalLibrary(), importer)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.ImportAsNew("x"))
            dispatcher.scheduler.advanceUntilIdle()
            assertNull(importer.seen)

            vm.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("a.cbz", "/c/1"))))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.DismissChoice)
            assertEquals(ImportPhase.Idle, vm.state.value.phase)
            vm.onEvent(LocalFilesEvent.ImportAsNew("x"))
            dispatcher.scheduler.advanceUntilIdle()
            assertNull(importer.seen)
            store.clear()
        }

    @Test
    fun `picking a folder opens the choice with its chapters and the folder name as the title`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val library = FakeLocalLibrary(listOf(series("c1", "Comic"), series("n1", "Novel", LocalMedium.Novel)))
            val vm = make(store, library)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.FolderPicked("Dungeon", "/cache/tree"))
            dispatcher.scheduler.advanceUntilIdle()

            val phase = assertIs<ImportPhase.Choosing>(vm.state.value.phase)
            assertTrue(phase.isFolder)
            assertEquals("Dungeon", phase.suggestedTitle)
            assertEquals(listOf("Chapter 1", "Chapter 2"), phase.fileNames)
            assertEquals(listOf("Comic"), phase.existing.map { it.title })
            store.clear()
        }

    @Test
    fun `importing a picked folder goes to the folder import with the folder as it was given`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val importer = FakeImporter()
            val vm = make(store, FakeLocalLibrary(), importer)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.FolderPicked("Dungeon", "/docs/Dungeon", temporary = false))
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.ImportAsNew("Dungeon"))
            dispatcher.scheduler.advanceUntilIdle()

            val (folder, target) = assertNotNull(importer.seenFolder)
            assertEquals("Dungeon", folder.name)
            assertEquals(false, folder.temporary)
            assertEquals(ImportTarget.NewTitle("Dungeon"), target)
            assertNull(importer.seen)
            assertIs<ImportPhase.Finished>(vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `a folder with nothing to import says so instead of opening the choice`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary(), FakeImporter(folderChapters = emptyList()))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.FolderPicked("Empty", "/cache/tree"))
            dispatcher.scheduler.advanceUntilIdle()
            val phase = assertIs<ImportPhase.Finished>(vm.state.value.phase)
            assertEquals("This folder has no comics or books in it.", phase.failure)
            store.clear()
        }

    @Test
    fun `an empty pick opens nothing`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary())
            vm.onEvent(LocalFilesEvent.FilesPicked(emptyList()))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ImportPhase.Idle, vm.state.value.phase)
            store.clear()
        }

    @Test
    fun `opening a title asks for its series page once`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeLocalLibrary(listOf(series("a"))))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LocalFilesEvent.Open("a"))
            val request = assertNotNull(vm.state.value.navRequest)
            assertEquals(SeriesRef("local", "a"), request.destination)
            vm.onEvent(LocalFilesEvent.NavHandled(request.id))
            assertNull(vm.state.value.navRequest)
            store.clear()
        }

    @Test
    fun `deleting asks first then removes the rows and the files`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val library = FakeLocalLibrary(listOf(series("a", "Alpha"), series("b", "Beta")))
            val vm = make(store, library)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.AskDelete("a"))
            assertEquals(
                "Alpha",
                vm.state.value.deleting
                    ?.title,
            )
            vm.onEvent(LocalFilesEvent.DismissDelete)
            assertNull(vm.state.value.deleting)
            assertTrue(library.removed.isEmpty())

            vm.onEvent(LocalFilesEvent.AskDelete("a"))
            vm.onEvent(LocalFilesEvent.ConfirmDelete)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf("a"), library.removed)
            assertEquals(
                listOf("Beta"),
                vm.state.value.titles
                    .map { it.title },
            )
            assertEquals(
                "Deleted Alpha.",
                vm.state.value.message
                    ?.text,
            )
            store.clear()
        }

    @Test
    fun `renaming trims the title and an empty or unchanged name changes nothing`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val library = FakeLocalLibrary(listOf(series("a", "Alpha")))
            val vm = make(store, library)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LocalFilesEvent.AskRename("a"))
            vm.onEvent(LocalFilesEvent.Rename("   "))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                "Alpha",
                library.rows.value
                    .single()
                    .title,
            )
            assertNull(vm.state.value.renaming)

            vm.onEvent(LocalFilesEvent.AskRename("a"))
            vm.onEvent(LocalFilesEvent.Rename("  Renamed  "))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                "Renamed",
                library.rows.value
                    .single()
                    .title,
            )
            assertFalse(vm.state.value.renaming != null)
            store.clear()
        }
}
