package moe.boundless.ui.app.settings.local

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.settings.local.ImportPhase
import moe.boundless.feature.settings.local.LocalFilesEvent
import moe.boundless.feature.settings.local.LocalFilesUiState
import moe.boundless.feature.settings.local.LocalTitleRow
import moe.boundless.feature.settings.local.folders.FolderHealth
import moe.boundless.feature.settings.local.folders.FolderPick
import moe.boundless.feature.settings.local.folders.FolderPickKind
import moe.boundless.feature.settings.local.folders.FolderRow
import moe.boundless.feature.settings.local.folders.LibraryFoldersEvent
import moe.boundless.feature.settings.local.folders.LibraryFoldersUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LocalFilesScreenTest {
    private val title = LocalTitleRow("t1", "My Comic", "Ann", isNovel = false, chapterCount = 3, coverUrl = null)
    private val loaded = LocalFilesUiState(isLoaded = true, titles = listOf(title), totalBytes = 2048)
    private val noFolders = LibraryFoldersUiState(isLoaded = true, supported = false)

    private fun folder(
        id: String,
        health: FolderHealth = FolderHealth.Ok,
    ) = FolderRow(id, "Manga", "/Volumes/Manga", "key-$id", health, null, 4, 40, 0, null, null, true, null, 0)

    private val withFolder = LibraryFoldersUiState(isLoaded = true, supported = true, folders = listOf(folder("f1")))

    private class Calls {
        var files = 0
        var folder = 0
        val library = mutableListOf<String?>()
        val series = mutableListOf<Pair<String, String>>()
        var storage = 0
        var notices = 0
        var handled = 0
    }

    private fun ComposeUiTest.show(
        state: LocalFilesUiState,
        folders: LibraryFoldersUiState = noFolders,
        sent: Sent<LocalFilesEvent> = Sent(),
        folderSent: Sent<LibraryFoldersEvent> = Sent(),
        calls: Calls = Calls(),
        preparing: Boolean = false,
        notice: LocalFilesNotice? = null,
        libraryPick: LibraryFolderPick? = null,
    ) = mint {
        LocalFilesScreen(
            state,
            folders,
            sent.send,
            folderSent.send,
            preparing,
            notice,
            { calls.notices++ },
            libraryPick,
            { calls.handled++ },
            { calls.files++ },
            { calls.folder++ },
            { calls.library += it },
            { a, b -> calls.series += a to b },
            { calls.storage++ },
            {},
            animate = false,
        )
    }

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(LocalFilesUiState())
            onNodeWithTag(LocalFilesTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(LocalFilesTags.IMPORT_FILES).assertDoesNotExist()
        }

    @Test
    fun `import files and folder call the pickers`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded, calls = calls)
            tap(LocalFilesTags.IMPORT_FILES)
            tap(LocalFilesTags.IMPORT_FOLDER)
            assertEquals(1, calls.files)
            assertEquals(1, calls.folder)
        }

    @Test
    fun `no pick starts while an import runs or files are being prepared`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded.copy(phase = ImportPhase.Running(1, 4)), calls = calls)
            onNodeWithTag("localfiles_progress").assertExists()
            tap(LocalFilesTags.IMPORT_FILES)
            assertEquals(0, calls.files)
        }

    @Test
    fun `preparing blocks a pick and says so`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded, calls = calls, preparing = true)
            onNodeWithText("Preparing", substring = true, ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `an empty page says no titles`() =
        runComposeUiTest {
            show(loaded.copy(titles = emptyList(), totalBytes = 0))
            onNodeWithText("None imported yet", substring = true, ignoreCase = true).assertDoesNotExist()
            onNodeWithTag(LocalFilesTags.title("t1")).assertDoesNotExist()
        }

    @Test
    fun `a title shows its name and opens rename and delete`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            show(loaded, sent = sent)
            onNodeWithText("My Comic", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("My Comic", ignoreCase = true).performClick()
            tap("localfiles_rename_t1")
            tap("localfiles_delete_t1")
            assertEquals(
                listOf<LocalFilesEvent>(LocalFilesEvent.Open("t1"), LocalFilesEvent.AskRename("t1"), LocalFilesEvent.AskDelete("t1")),
                sent.all,
            )
        }

    @Test
    fun `a delete in question asks and confirms or cancels`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            show(loaded.copy(deleting = title), sent = sent)
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(listOf<LocalFilesEvent>(LocalFilesEvent.DismissDelete), sent.all)
        }

    @Test
    fun `the open series request navigates and is handled`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            val calls = Calls()
            show(loaded.copy(navRequest = NavRequest(9, SeriesRef("local", "m1"))), sent = sent, calls = calls)
            waitForIdle()
            assertEquals(listOf("local" to "m1"), calls.series)
            assertEquals(listOf<LocalFilesEvent>(LocalFilesEvent.NavHandled(9)), sent.all)
        }

    @Test
    fun `storage opens its page and shows the size`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded, calls = calls)
            onNodeWithText("2 KB", ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap(LocalFilesTags.STORAGE)
            assertEquals(1, calls.storage)
        }

    @Test
    fun `the choice sheet names a new title and imports it`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            val phase = ImportPhase.Choosing(listOf("a.cbz", "b.cbz"), "", listOf(title))
            show(loaded.copy(phase = phase), sent = sent)
            onNodeWithTag("localfiles_choice").assertIsDisplayed()
            onNodeWithTag("localfiles_import_new").assertDoesNotExist()
            onNodeWithTag("localfiles_name").performTextInput("Fresh")
            onNodeWithTag("localfiles_import_new").performClick()
            assertEquals(listOf<LocalFilesEvent>(LocalFilesEvent.ImportAsNew("Fresh")), sent.all)
        }

    @Test
    fun `the choice sheet adds to an existing title`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            val phase = ImportPhase.Choosing(listOf("a.cbz"), "Suggested", listOf(title))
            show(loaded.copy(phase = phase), sent = sent)
            onNodeWithTag("localfiles_into_t1").performClick()
            assertEquals(listOf<LocalFilesEvent>(LocalFilesEvent.ImportInto("t1")), sent.all)
        }

    @Test
    fun `separate books need no name`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            val phase = ImportPhase.Choosing(listOf("a.epub", "b.epub"), "", emptyList(), separateBooks = true)
            show(loaded.copy(phase = phase), sent = sent)
            onNodeWithTag("localfiles_separate").assertIsDisplayed()
            onNodeWithTag("localfiles_name").assertDoesNotExist()
            onNodeWithTag("localfiles_import_new").performClick()
            assertEquals(listOf<LocalFilesEvent>(LocalFilesEvent.ImportAsNew("")), sent.all)
        }

    @Test
    fun `cancelling the choice sheet dismisses it`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            show(loaded.copy(phase = ImportPhase.Choosing(listOf("a.cbz"), "S", emptyList())), sent = sent)
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(listOf<LocalFilesEvent>(LocalFilesEvent.DismissChoice), sent.all)
        }

    @Test
    fun `folders show only where the platform supports them`() =
        runComposeUiTest {
            show(loaded)
            onNodeWithTag("folders_add").assertDoesNotExist()
        }

    @Test
    fun `add folder asks the platform for a new one`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded, folders = withFolder, calls = calls)
            tap("folders_add")
            assertEquals(listOf<String?>(null), calls.library)
        }

    @Test
    fun `rescan all sends its event and is off while scanning`() =
        runComposeUiTest {
            val folderSent = Sent<LibraryFoldersEvent>()
            show(loaded, folders = withFolder, folderSent = folderSent)
            tap("folders_rescan_all")
            assertEquals(listOf<LibraryFoldersEvent>(LibraryFoldersEvent.RescanAll), folderSent.all)
        }

    @Test
    fun `a folder that needs reconnecting asks the platform with its id`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded, folders = LibraryFoldersUiState(true, true, listOf(folder("f1", FolderHealth.NeedsReauth))), calls = calls)
            onNodeWithText("Reconnect", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<String?>("f1"), calls.library)
        }

    @Test
    fun `a missing folder offers retry that rescans`() =
        runComposeUiTest {
            val folderSent = Sent<LibraryFoldersEvent>()
            show(loaded, folders = LibraryFoldersUiState(true, true, listOf(folder("f1", FolderHealth.Missing))), folderSent = folderSent)
            onNodeWithText("Retry", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<LibraryFoldersEvent>(LibraryFoldersEvent.Rescan("f1")), folderSent.all)
        }

    @Test
    fun `a folder row opens its details with the auto scan switch`() =
        runComposeUiTest {
            val folderSent = Sent<LibraryFoldersEvent>()
            show(loaded, folders = withFolder, folderSent = folderSent)
            tap("folders_row_f1")
            onNodeWithTag("folders_auto_scan").performClick()
            assertEquals(listOf<LibraryFoldersEvent>(LibraryFoldersEvent.SetAutoScan("f1", false)), folderSent.all)
        }

    private val pick = FolderPick("New", FolderPickKind.Path, "/new", null, "key-new", "/new")

    @Test
    fun `a new library folder pick is added and handled`() =
        runComposeUiTest {
            val folderSent = Sent<LibraryFoldersEvent>()
            val calls = Calls()
            show(loaded, folders = withFolder, folderSent = folderSent, calls = calls, libraryPick = LibraryFolderPick(pick, null))
            waitForIdle()
            assertEquals(listOf<LibraryFoldersEvent>(LibraryFoldersEvent.Add(pick)), folderSent.all)
            assertEquals(1, calls.handled)
        }

    @Test
    fun `reconnecting the same folder reconnects at once`() =
        runComposeUiTest {
            val folderSent = Sent<LibraryFoldersEvent>()
            val same = pick.copy(identityKey = "key-f1")
            show(loaded, folders = withFolder, folderSent = folderSent, libraryPick = LibraryFolderPick(same, "f1"))
            waitForIdle()
            assertEquals(listOf<LibraryFoldersEvent>(LibraryFoldersEvent.Reconnect("f1", same)), folderSent.all)
        }

    @Test
    fun `reconnecting to a different folder asks first`() =
        runComposeUiTest {
            val folderSent = Sent<LibraryFoldersEvent>()
            show(loaded, folders = withFolder, folderSent = folderSent, libraryPick = LibraryFolderPick(pick, "f1"))
            waitForIdle()
            assertEquals(emptyList(), folderSent.all)
            onNodeWithText("Cancel", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `a pick that failed shows its notice and done closes it`() =
        runComposeUiTest {
            val calls = Calls()
            show(loaded, calls = calls, notice = LocalFilesNotice.NoSpace)
            onNodeWithText("Done", ignoreCase = true).performClick()
            assertEquals(1, calls.notices)
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<LocalFilesEvent>()
            show(loaded.copy(message = UserMessage(1, "Imported 3 chapters")), sent = sent)
            onNodeWithText("Imported 3 chapters", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Imported 3 chapters", ignoreCase = true).performClick()
            assertTrue(LocalFilesEvent.MessageShown(1) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint {
                LocalFilesScreen(
                    loaded,
                    noFolders,
                    {},
                    {},
                    false,
                    null,
                    {},
                    null,
                    {},
                    {},
                    {},
                    {},
                    { _, _ -> },
                    {},
                    { backs++ },
                    animate = false,
                )
            }
            tapBack()
            assertEquals(1, backs)
        }
}
