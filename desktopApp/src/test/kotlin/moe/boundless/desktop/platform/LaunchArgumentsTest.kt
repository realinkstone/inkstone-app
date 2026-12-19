package moe.boundless.desktop.platform

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchArgumentsTest {
    @Test
    fun `an existing comic or book is a file and a link or a missing file is not`() {
        val directory = Files.createTempDirectory("boundless-args")
        val comic = Files.createFile(directory.resolve("Issue 1.CBZ"))
        val note = Files.createFile(directory.resolve("notes.txt"))

        assertEquals(comic, LaunchArguments.fileOf("\"$comic\""))
        assertNull(LaunchArguments.fileOf(note.toString()))
        assertNull(LaunchArguments.fileOf(directory.resolve("missing.epub").toString()))
        assertNull(LaunchArguments.fileOf("boundless://series/a/b"))
        assertNull(LaunchArguments.fileOf(""))
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `the switches stay with the process that reads them`() {
        assertEquals(listOf("boundless://x"), LaunchArguments.forwardable(listOf("--minimized", "boundless://x")))
    }

    @Test
    fun `an opened file waits once until the importer takes it`() {
        val files = OpenedFiles()
        val file = Files.createTempFile("boundless-open", ".pdf")

        files.offer(file)
        files.offer(file)

        assertEquals(listOf(file), files.pending.value)
        assertEquals(listOf(file), files.drain())
        assertEquals(emptyList(), files.pending.value)
        Files.deleteIfExists(file)
    }
}
