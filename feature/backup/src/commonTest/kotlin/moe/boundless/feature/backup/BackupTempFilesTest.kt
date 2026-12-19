package moe.boundless.feature.backup

import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupTempFilesTest {
    private val fileSystem = FileSystem.SYSTEM
    private val cache: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-temp-sweep-${Random.nextLong().toULong().toString(16)}"
    private val directories = BackupDirectories(cache = cache, snapshots = cache / "snapshots")

    @AfterTest
    fun clean() {
        fileSystem.deleteRecursively(cache, mustExist = false)
    }

    private fun file(path: Path) {
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { writeUtf8("x") }
    }

    @Test
    fun `a launch sweep clears the share and import folders`() {
        file(cache / "backup-share" / "a.boundlessbk")
        file(cache / "backup-import" / "b.tmp")
        file(cache / "import" / "c.tmp")
        BackupTempFiles.sweep(directories, fileSystem)
        assertFalse(fileSystem.exists(cache / "backup-share" / "a.boundlessbk"))
        assertFalse(fileSystem.exists(cache / "backup-import" / "b.tmp"))
        assertFalse(fileSystem.exists(cache / "import" / "c.tmp"))
    }

    @Test
    fun `a launch sweep leaves other files of the cache`() {
        file(cache / "images" / "keep.bin")
        BackupTempFiles.sweep(directories, fileSystem)
        assertTrue(fileSystem.exists(cache / "images" / "keep.bin"))
    }

    @Test
    fun `a launch sweep with nothing to clear does nothing`() {
        BackupTempFiles.sweep(directories, fileSystem)
    }
}
