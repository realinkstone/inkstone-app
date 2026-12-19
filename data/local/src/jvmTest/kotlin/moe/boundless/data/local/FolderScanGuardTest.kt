package moe.boundless.data.local

import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.local.folders.FolderScanGuard
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FolderScanGuardTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-folder-guard").toString().toPath()
    private val state = temp / "folder_guard"
    private val log = InMemoryErrorLog()

    private fun guard(token: String) = FolderScanGuard(state, log, fileSystem, token)

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private fun markers() = fileSystem.list(state).count { it.name.startsWith("step-") }

    @Test
    fun `a step is marked while it runs and the marker is gone after`() =
        runTest {
            val guard = guard("a")
            val marker = guard.enter("f1", "a.epub", "1:2", "import a.epub")
            assertEquals(1, markers())
            guard.leave(marker)
            assertEquals(0, markers())
            assertFalse(guard.isFileRefused("f1", "a.epub", "1:2"))
        }

    @Test
    fun `a file whose step was left behind is skipped at the next start until it changes`() =
        runTest {
            guard("a").enter("f1", "a.epub", "1:2", "import a.epub")
            val next = guard("b")
            assertTrue(next.isFileRefused("f1", "a.epub", "1:2"))
            assertFalse(next.isFileRefused("f1", "a.epub", "9:9"))
            assertFalse(next.isFileRefused("f1", "b.epub", "1:2"))
            assertEquals(0, markers())
            assertTrue(log.entries.isNotEmpty())
            assertTrue(guard("c").isFileRefused("f1", "a.epub", "1:2"))
        }

    @Test
    fun `a folder step left behind pauses the folder until it is scanned by hand`() =
        runTest {
            guard("a").enter("f1", "", "", "open and list")
            val next = guard("b")
            assertTrue(next.isFolderPaused("f1"))
            assertFalse(next.isFolderPaused("f2"))
            next.forgiveFolder("f1")
            assertFalse(next.isFolderPaused("f1"))
            assertFalse(guard("c").isFolderPaused("f1"))
        }
}
