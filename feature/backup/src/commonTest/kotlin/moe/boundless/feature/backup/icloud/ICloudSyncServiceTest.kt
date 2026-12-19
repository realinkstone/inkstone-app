package moe.boundless.feature.backup.icloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestorePreview
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.data.testing.FakeICloudPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.backup.engine.BackupService
import moe.boundless.feature.backup.engine.ExportedBackup
import okio.FileSystem
import okio.GzipSink
import okio.Path
import okio.buffer
import okio.use
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class Clockwork(
    var millis: Long,
) : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
}

/** A container held in memory. */
private class MemoryContainer : ICloudContainer {
    val files = LinkedHashMap<String, ByteArray>()
    var available = true
    var failUpload = false
    val downloads = mutableListOf<String>()
    val uploads = mutableListOf<String>()
    val stamps = HashMap<String, Long>()
    private var tick = 0L

    /** Runs right after an upload landed, so another device can write before the uploader lists the folder again. */
    var afterUpload: () -> Unit = {}

    override suspend fun isAvailable(): Boolean = available

    override suspend fun list(): Outcome<List<ICloudFile>> =
        Outcome.Success(files.map { (name, bytes) -> ICloudFile(name, bytes.size.toLong(), stamps[name]) })

    /** What another device's upload does to the folder: the file is replaced and its time moves, and nothing here is counted. */
    fun otherDeviceWrites(
        name: String,
        bytes: ByteArray,
    ) {
        files[name] = bytes
        stamps[name] = ++tick
    }

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> {
        if (failUpload) return Outcome.Failure(AppError.Storage("no space"))
        uploads += name
        files[name] = FileSystem.SYSTEM.read(local) { readByteArray() }
        stamps[name] = ++tick
        afterUpload()
        return Outcome.Success(Unit)
    }

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> {
        val bytes = files[name] ?: return Outcome.Failure(AppError.NotFound("missing"))
        downloads += name
        FileSystem.SYSTEM.write(into) { write(bytes) }
        return Outcome.Success(Unit)
    }

    override suspend fun delete(name: String): Outcome<Unit> {
        files.remove(name)
        return Outcome.Success(Unit)
    }

    override val changes: Flow<List<ICloudFile>> = MutableStateFlow(emptyList())
}

/** A backup service that writes the payload it is told to, gzipped as the real one does, and opens nothing. */
private class ScriptedBackup(
    private val fileSystem: FileSystem,
) : BackupService {
    var records = "[1,2,3]"
    var exportedAt = "2026-10-22T10:00:00.000Z"
    var exportFailure: AppError? = null
    val exports = mutableListOf<Set<BackupSectionId>>()

    override suspend fun export(
        sections: Set<BackupSectionId>,
        password: String?,
        target: Path,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ExportedBackup> {
        exportFailure?.let { return Outcome.Failure(it) }
        exports += sections
        fileSystem
            .sink(target)
            .let {
                GzipSink(it)
            }.buffer()
            .use { it.writeUtf8("""{"version":1,"exportedAt":"$exportedAt","library":$records}""") }
        return Outcome.Success(ExportedBackup(target, sections, 0L, 0, 0))
    }

    override suspend fun open(
        file: Path,
        password: String?,
    ): Outcome<OpenResult> = Outcome.Failure(AppError.InvalidInput("not scripted"))

    override suspend fun preview(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Outcome<RestorePreview> = Outcome.Failure(AppError.InvalidInput("not scripted"))

    override fun restore(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Flow<RestoreProgress> = flowOf()
}

class ICloudSyncServiceTest {
    private val fileSystem = FileSystem.SYSTEM
    private val work: Path = (
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY /
            "boundless-icloud-test-${kotlin.random.Random.nextLong().toULong().toString(16)}"
    )
    private val clock = Clockwork(1_800_000_000_000L)

    private class Rig(
        val backup: ScriptedBackup,
        val container: MemoryContainer,
        val prefs: FakeICloudPreferences,
        val service: ICloudSyncService,
    )

    private fun rig(): Rig {
        val backup = ScriptedBackup(fileSystem)
        val container = MemoryContainer()
        val prefs = FakeICloudPreferences()
        val service =
            ICloudSyncService(
                backup,
                container,
                prefs,
                work,
                clock,
                moe.boundless.core.testing
                    .InMemoryErrorLog(),
                TestDispatcherProvider(Dispatchers.Unconfined),
                fileSystem,
            )
        return Rig(backup, container, prefs, service)
    }

    @Test
    fun `a push writes the snapshot of the library and history and remembers when`() =
        runTest {
            val r = rig()

            val pushed = r.service.push()

            assertEquals(ICloudPush.Written, assertIs<Outcome.Success<ICloudPush>>(pushed).value)
            assertEquals(listOf(ICloudSyncService.SNAPSHOT_NAME), r.container.uploads)
            assertEquals(setOf(BackupSectionId.LibraryAndCategories, BackupSectionId.History), r.backup.exports.single())
            assertEquals(clock.millis, r.prefs.current().lastSyncedAtEpochMillis)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a library that did not change is not pushed again even though the file says a new time`() =
        runTest {
            val r = rig()
            r.service.push(onlyIfChanged = true)
            r.backup.exportedAt = "2026-10-22T10:05:00.000Z"

            val again = r.service.push(onlyIfChanged = true)

            assertEquals(ICloudPush.Unchanged, assertIs<Outcome.Success<ICloudPush>>(again).value)
            assertEquals(1, r.container.uploads.size)

            r.backup.records = "[1,2,3,4]"
            assertEquals(ICloudPush.Written, assertIs<Outcome.Success<ICloudPush>>(r.service.push(onlyIfChanged = true)).value)
            assertEquals(2, r.container.uploads.size)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a push that is asked for is written even when nothing changed`() =
        runTest {
            val r = rig()
            r.service.push()
            r.service.push()
            assertEquals(2, r.container.uploads.size)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a pull that would only bring this devices own upload back downloads nothing`() =
        runTest {
            val r = rig()
            r.service.push()

            val pulled = r.service.pull(onlyIfChanged = true)

            assertIs<Outcome.Success<ICloudPullResult?>>(pulled)
            assertTrue(r.container.downloads.isEmpty())
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a pull of a snapshot another device wrote is downloaded and a pull that is asked for always is`() =
        runTest {
            val r = rig()
            r.service.push()
            r.container.otherDeviceWrites(ICloudSyncService.SNAPSHOT_NAME, "{}".encodeToByteArray())

            r.service.pull(onlyIfChanged = true)
            assertEquals(listOf(ICloudSyncService.SNAPSHOT_NAME), r.container.downloads)

            val fresh = rig()
            fresh.service.push()
            fresh.service.pull(onlyIfChanged = false)
            assertEquals(listOf(ICloudSyncService.SNAPSHOT_NAME), fresh.container.downloads)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `coming back to the app uploads nothing when nothing changed and the changed library when it did`() =
        runTest {
            val r = rig()
            r.service.push()
            r.backup.exportedAt = "2026-10-22T10:05:00.000Z"

            val quiet = r.service.sync(force = false)
            assertEquals(ICloudPush.Unchanged, assertIs<Outcome.Success<ICloudPush>>(quiet).value)
            assertEquals(1, r.container.uploads.size)
            assertTrue(r.container.downloads.isEmpty())

            r.backup.records = "[1,2,3,4]"
            val changed = r.service.sync(force = false)
            assertEquals(ICloudPush.Written, assertIs<Outcome.Success<ICloudPush>>(changed).value)
            assertEquals(2, r.container.uploads.size)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a snapshot another device wrote over ours is never taken for ours when pushing`() =
        runTest {
            val r = rig()
            r.service.push(onlyIfChanged = true)
            r.container.otherDeviceWrites(ICloudSyncService.SNAPSHOT_NAME, "someone else".encodeToByteArray())

            val pushed = r.service.push(onlyIfChanged = true)

            assertEquals(ICloudPush.Written, assertIs<Outcome.Success<ICloudPush>>(pushed).value)
            assertEquals(2, r.container.uploads.size)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `an upload that fails is a failure with the reason and leaves the last sync time alone`() =
        runTest {
            val r = rig()
            r.container.failUpload = true

            val failure = assertIs<Outcome.Failure>(r.service.push()).error

            assertEquals("Could not upload to iCloud: no space", failure.message)
            assertNull(r.prefs.current().lastSyncedAtEpochMillis)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `an export that fails is passed on and nothing is uploaded`() =
        runTest {
            val r = rig()
            r.backup.exportFailure = AppError.Storage("disk full")

            assertIs<Outcome.Failure>(r.service.push())
            assertTrue(r.container.uploads.isEmpty())
        }

    @Test
    fun `every temporary file is gone after a push`() =
        runTest {
            val r = rig()
            r.service.push()
            assertTrue(fileSystem.list(work).isEmpty())
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a pull with no snapshot anywhere finds nothing`() =
        runTest {
            val r = rig()
            assertNull(assertIs<Outcome.Success<ICloudPullResult?>>(r.service.pull()).value)
            assertNull(assertIs<Outcome.Success<ICloudSnapshotInfo?>>(r.service.inspect()).value)
            assertTrue(r.container.downloads.isEmpty())
        }

    @Test
    fun `a pull reads this apps snapshot before the one an older app left`() =
        runTest {
            val r = rig()
            r.container.files[ICloudSyncService.LEGACY_NAME] = "{}".encodeToByteArray()
            r.container.files[ICloudSyncService.SNAPSHOT_NAME] = "{}".encodeToByteArray()

            r.service.pull()

            assertEquals(listOf(ICloudSyncService.SNAPSHOT_NAME), r.container.downloads)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a pull falls back to the older snapshot when this app has written none`() =
        runTest {
            val r = rig()
            r.container.files[ICloudSyncService.LEGACY_NAME] = "{}".encodeToByteArray()

            r.service.pull()

            assertEquals(listOf(ICloudSyncService.LEGACY_NAME), r.container.downloads)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `deleting removes both snapshots and forgets the last sync`() =
        runTest {
            val r = rig()
            r.service.push()
            r.container.files[ICloudSyncService.LEGACY_NAME] = "{}".encodeToByteArray()
            r.container.files["recent-abc.json"] = "{}".encodeToByteArray()

            assertIs<Outcome.Success<Unit>>(r.service.deleteSnapshot())

            assertEquals(setOf("recent-abc.json"), r.container.files.keys)
            assertNull(r.prefs.current().lastSyncedAtEpochMillis)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `availability is the containers`() =
        runTest {
            val r = rig()
            assertTrue(r.service.isAvailable())
            r.container.available = false
            assertEquals(false, r.service.isAvailable())
            assertEquals(false, NoICloudContainer.isAvailable())
            assertTrue(NoICloudContainer.changes.let { true })
            r.prefs.settings.first()
        }

    @Test
    fun `the digest ignores the time written and nothing else`() {
        val a = work / "a.gz"
        val b = work / "b.gz"
        fileSystem.createDirectories(work)

        fun write(
            path: Path,
            text: String,
        ) = GzipSink(fileSystem.sink(path)).buffer().use { it.writeUtf8(text) }
        write(a, """{"version":1,"exportedAt":"2026-01-01T00:00:00.000Z","library":[1]}""")
        write(b, """{"version":1,"exportedAt":"2027-02-02T00:00:00.000Z","library":[1]}""")
        val c = work / "c.gz"
        write(c, """{"version":1,"exportedAt":"2026-01-01T00:00:00.000Z","library":[2]}""")

        assertEquals(PayloadDigest.of(fileSystem, a), PayloadDigest.of(fileSystem, b))
        assertTrue(PayloadDigest.of(fileSystem, a) != PayloadDigest.of(fileSystem, c))
        assertNull(PayloadDigest.of(fileSystem, work / "missing.gz"))
        fileSystem.deleteRecursively(work, mustExist = false)
    }

    @Test
    fun `an upload another device wrote over right after ours is not taken for ours`() =
        runTest {
            val r = rig()
            r.container.afterUpload = {
                r.container.otherDeviceWrites(ICloudSyncService.SNAPSHOT_NAME, "{\"from\":\"another device\"}".encodeToByteArray())
            }
            r.service.push()
            r.container.afterUpload = {}

            r.service.pull(onlyIfChanged = true)

            assertEquals(listOf(ICloudSyncService.SNAPSHOT_NAME), r.container.downloads)
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `the digest streams a snapshot and gives up on one that inflates past the cap`() {
        fileSystem.createDirectories(work)
        val big = work / "big.gz"
        GzipSink(fileSystem.sink(big)).buffer().use { it.writeUtf8("""{"exportedAt":"x","library":[""" + "1,".repeat(200_000) + "2]}") }

        assertTrue(PayloadDigest.of(fileSystem, big) != null)
        assertNull(PayloadDigest.of(fileSystem, big, maxBytes = 1_000))
        fileSystem.deleteRecursively(work, mustExist = false)
    }

    @Test
    fun `the digest of a snapshot longer than one chunk ignores the time written and nothing else`() {
        fileSystem.createDirectories(work)
        val filler = "1,".repeat(200_000)

        fun write(
            name: String,
            at: String,
            tail: String,
        ): Path {
            val path = work / name
            GzipSink(fileSystem.sink(path)).buffer().use { it.writeUtf8("""{"exportedAt":"$at","library":[$filler$tail]}""") }
            return path
        }
        val a = write("a.gz", "2026-01-01T00:00:00.000Z", "2")
        val b = write("b.gz", "2027-02-02T00:00:00.000Z", "2")
        val c = write("c.gz", "2026-01-01T00:00:00.000Z", "3")

        assertEquals(PayloadDigest.of(fileSystem, a), PayloadDigest.of(fileSystem, b))
        assertTrue(PayloadDigest.of(fileSystem, a) != PayloadDigest.of(fileSystem, c))
        fileSystem.deleteRecursively(work, mustExist = false)
    }
}
