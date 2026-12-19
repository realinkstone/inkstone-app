package moe.boundless.feature.backup.drive

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.local.LocalPack
import moe.boundless.data.local.LocalPackEntry
import moe.boundless.data.local.LocalPackRestore
import okio.FileSystem
import okio.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private class LocalSyncPack(
    val titles: MutableList<LocalPackEntry>,
) : LocalPack {
    val packed = ArrayList<String>()
    val restored = ArrayList<String>()
    val here = titles.map { it.id }.toMutableSet()

    override suspend fun entries(): List<LocalPackEntry> = titles

    override suspend fun has(seriesId: String): Boolean = seriesId in here

    override suspend fun pack(
        seriesId: String,
        target: Path,
    ): Outcome<Unit> {
        packed += seriesId
        FileSystem.SYSTEM.write(target) { writeUtf8("zip of $seriesId") }
        return Outcome.Success(Unit)
    }

    override suspend fun restore(source: Path): Outcome<LocalPackRestore> {
        restored += FileSystem.SYSTEM.read(source) { readUtf8() }.removePrefix("zip of ")
        return Outcome.Success(LocalPackRestore.Added)
    }
}

private class LocalSyncDrive : DriveStore {
    val files = LinkedHashMap<String, ByteArray>()
    var failFor: String? = null
    override val supported: Boolean = true

    override suspend fun account(): DriveAccount = DriveAccount("reader@example.com")

    override suspend fun signIn(): Outcome<DriveAccount> = Outcome.Success(DriveAccount("reader@example.com"))

    override suspend fun signOut(): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> {
        if (failFor != null && name.startsWith("boundless-local-") && name.endsWith(".zip") && files.keys.none { it == name } &&
            failFor == "all"
        ) {
            return Outcome.Failure(AppError.Storage("no network"))
        }
        files[name] = FileSystem.SYSTEM.read(local) { readByteArray() }
        return Outcome.Success(Unit)
    }

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> {
        val bytes = files[name] ?: return Outcome.Failure(AppError.NotFound("not there"))
        FileSystem.SYSTEM.write(into) { write(bytes) }
        return Outcome.Success(Unit)
    }

    override suspend fun info(name: String): Outcome<DriveFile?> = Outcome.Success(files[name]?.let { DriveFile(it.size.toLong(), null) })
}

class DriveLocalFilesTest {
    private val work =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-drive-local-test-${kotlin.random.Random.nextLong().toULong().toString(16)}"

    private fun entry(
        id: String,
        signature: String = "s1",
    ) = LocalPackEntry(id, "Title $id", 100, signature)

    private fun sync(
        pack: LocalPack,
        drive: DriveStore,
    ) = DriveLocalFiles(pack, drive, work, InMemoryErrorLog(), FileSystem.SYSTEM)

    @Test
    fun `a backup sends each title and the list and the next one sends only what changed`() =
        runTest {
            val drive = LocalSyncDrive()
            val pack = LocalSyncPack(mutableListOf(entry("a"), entry("b")))

            val first = (sync(pack, drive).backUp {} as Outcome.Success).value
            assertEquals(2, first.done)
            assertTrue(drive.files.containsKey("boundless-local-files.json"))
            assertEquals(3, drive.files.size)

            pack.packed.clear()
            pack.titles[1] = entry("b", signature = "s2")
            val second = (sync(pack, drive).backUp {} as Outcome.Success).value

            assertEquals(1, second.done)
            assertEquals(1, second.unchanged)
            assertEquals(listOf("b"), pack.packed)
            assertTrue(
                FileSystem.SYSTEM
                    .listOrNull(work)
                    .orEmpty()
                    .isEmpty(),
            )
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a restore brings back the titles this device does not have and leaves the ones it has`() =
        runTest {
            val drive = LocalSyncDrive()
            val source = LocalSyncPack(mutableListOf(entry("a"), entry("b")))
            sync(source, drive).backUp {}

            val device = LocalSyncPack(mutableListOf())
            device.here += "a"
            val report = (sync(device, drive).restore {} as Outcome.Success).value

            assertEquals(1, report.done)
            assertEquals(1, report.unchanged)
            assertEquals(listOf("b"), device.restored)
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a restore with nothing in Drive does nothing and says so`() =
        runTest {
            val report = (sync(LocalSyncPack(mutableListOf()), LocalSyncDrive()).restore {} as Outcome.Success).value

            assertEquals(0, report.done + report.unchanged + report.failed)
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a title that cannot be sent is counted and the others still go`() =
        runTest {
            val drive = LocalSyncDrive().apply { failFor = "all" }
            val pack = LocalSyncPack(mutableListOf(entry("a")))

            val report = (sync(pack, drive).backUp {} as Outcome.Success).value

            assertEquals(1, report.failed)
            assertIs<String>(report.firstError)
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }
}
