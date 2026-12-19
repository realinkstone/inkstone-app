package moe.boundless.feature.backup.drive

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSets
import moe.boundless.core.model.backup.RestorePreview
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.feature.backup.engine.BackupService
import moe.boundless.feature.backup.engine.ExportedBackup
import okio.FileSystem
import okio.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class FixedClock : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(1_800_000_000_000L)
}

private class MemoryDrive : DriveStore {
    val files = LinkedHashMap<String, ByteArray>()
    var failUpload = false
    override val supported: Boolean = true

    override suspend fun account(): DriveAccount = DriveAccount("reader@example.com")

    override suspend fun signIn(): Outcome<DriveAccount> = Outcome.Success(DriveAccount("reader@example.com"))

    override suspend fun signOut(): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> {
        if (failUpload) return Outcome.Failure(AppError.Network("offline"))
        files[name] = FileSystem.SYSTEM.read(local) { readByteArray() }
        return Outcome.Success(Unit)
    }

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> {
        val bytes = files[name] ?: return Outcome.Failure(AppError.NotFound("missing"))
        FileSystem.SYSTEM.write(into) { write(bytes) }
        return Outcome.Success(Unit)
    }

    override suspend fun info(name: String): Outcome<DriveFile?> = Outcome.Success(files[name]?.let { DriveFile(it.size.toLong(), 1L) })
}

private class WritingBackup : BackupService {
    val exports = mutableListOf<Set<BackupSectionId>>()

    override suspend fun export(
        sections: Set<BackupSectionId>,
        password: String?,
        target: Path,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ExportedBackup> {
        exports += sections
        FileSystem.SYSTEM.write(target) { writeUtf8("backup") }
        return Outcome.Success(ExportedBackup(target, sections, 6L, 0, 0))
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

class DriveBackupServiceTest {
    private val fileSystem = FileSystem.SYSTEM
    private val work: Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-drive-test-${kotlin.random.Random.nextLong().toULong().toString(16)}"

    private fun service(
        backup: BackupService,
        drive: DriveStore,
    ) = DriveBackupService(
        backup,
        drive,
        work,
        FixedClock(),
        moe.boundless.core.testing
            .InMemoryErrorLog(),
        fileSystem,
    )

    @Test
    fun `a backup writes every section under the one name and leaves no temporary file`() =
        runTest {
            val backup = WritingBackup()
            val drive = MemoryDrive()

            val result = service(backup, drive).backUp()

            assertEquals(6L, assertIs<Outcome.Success<DriveFile>>(result).value.sizeBytes)
            assertEquals(listOf(DriveBackupService.BACKUP_NAME), drive.files.keys.toList())
            assertEquals(BackupSets.Full, backup.exports.single())
            assertTrue(fileSystem.listOrNull(work).orEmpty().isEmpty())
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a failed upload says so and leaves no temporary file`() =
        runTest {
            val drive = MemoryDrive().apply { failUpload = true }

            val result = service(WritingBackup(), drive).backUp()

            val error = assertIs<Outcome.Failure>(result).error
            assertTrue(error.message.contains("Google Drive"))
            assertTrue(fileSystem.listOrNull(work).orEmpty().isEmpty())
            fileSystem.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a restore with no backup in Drive is not found`() =
        runTest {
            val result = service(WritingBackup(), MemoryDrive()).restore()

            assertIs<AppError.NotFound>(assertIs<Outcome.Failure>(result).error)
            fileSystem.deleteRecursively(work, mustExist = false)
        }
}

private class MemoryAutoPreferences(
    var value: moe.boundless.core.model.backup.DriveAutoBackupSettings,
) : moe.boundless.core.preferences.DriveAutoBackupPreferences {
    override val settings: Flow<moe.boundless.core.model.backup.DriveAutoBackupSettings> get() = flowOf(value)

    override suspend fun update(
        change: (moe.boundless.core.model.backup.DriveAutoBackupSettings) -> moe.boundless.core.model.backup.DriveAutoBackupSettings,
    ) {
        value = change(value)
    }

    override suspend fun current(): moe.boundless.core.model.backup.DriveAutoBackupSettings = value
}

private class SignedOutDrive(
    private val inner: MemoryDrive,
) : DriveStore by inner {
    override suspend fun account(): DriveAccount? = null
}

class DriveAutoBackupRunnerTest {
    private val work: Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-drive-auto-${kotlin.random.Random.nextLong().toULong().toString(16)}"
    private val now = 1_800_000_000_000L

    private fun runner(
        drive: DriveStore,
        prefs: MemoryAutoPreferences,
    ) = DriveAutoBackup(
        DriveBackupService(
            WritingBackup(),
            drive,
            work,
            FixedClock(),
            moe.boundless.core.testing
                .InMemoryErrorLog(),
            FileSystem.SYSTEM,
        ),
        prefs,
        FixedClock(),
        moe.boundless.core.testing
            .InMemoryErrorLog(),
        moe.boundless.data.testing
            .TestDispatcherProvider(kotlinx.coroutines.test.StandardTestDispatcher()),
    )

    private fun prefs(
        every: moe.boundless.core.model.backup.DriveBackupEvery,
        agoMinutes: Long?,
        enabled: Boolean = true,
    ) = MemoryAutoPreferences(
        moe.boundless.core.model.backup
            .DriveAutoBackupSettings(enabled, every, agoMinutes?.let { now - it * 60_000L }),
    )

    @Test
    fun `a due backup goes to Drive and the time is kept`() =
        runTest {
            val drive = MemoryDrive()
            val prefs = prefs(moe.boundless.core.model.backup.DriveBackupEvery.HalfHour, agoMinutes = 31)

            assertEquals(DriveAutoResult.BackedUp, runner(drive, prefs).look(opening = false))
            assertEquals(listOf(DriveBackupService.BACKUP_NAME), drive.files.keys.toList())
            assertEquals(now, prefs.value.lastAtEpochMillis)
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `nothing goes before its time while off or without an account`() =
        runTest {
            val drive = MemoryDrive()

            assertEquals(
                DriveAutoResult.NotDue,
                runner(drive, prefs(moe.boundless.core.model.backup.DriveBackupEvery.Hour, 10)).look(false),
            )
            assertEquals(
                DriveAutoResult.NotDue,
                runner(drive, prefs(moe.boundless.core.model.backup.DriveBackupEvery.Hour, null, enabled = false)).look(true),
            )
            assertEquals(
                DriveAutoResult.NotSignedIn,
                runner(SignedOutDrive(drive), prefs(moe.boundless.core.model.backup.DriveBackupEvery.Hour, null)).look(false),
            )
            assertTrue(drive.files.isEmpty())
        }

    @Test
    fun `every app open backs up on an opening`() =
        runTest {
            val drive = MemoryDrive()
            val prefs = prefs(moe.boundless.core.model.backup.DriveBackupEvery.AppOpen, agoMinutes = 60)

            assertEquals(DriveAutoResult.NotDue, runner(drive, prefs).look(opening = false))
            assertEquals(DriveAutoResult.BackedUp, runner(drive, prefs).look(opening = true))
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }

    @Test
    fun `a failed upload is a failure and keeps the old time`() =
        runTest {
            val drive = MemoryDrive().apply { failUpload = true }
            val prefs = prefs(moe.boundless.core.model.backup.DriveBackupEvery.Day, agoMinutes = null)

            assertEquals(DriveAutoResult.Failed, runner(drive, prefs).look(opening = false))
            assertEquals(null, prefs.value.lastAtEpochMillis)
            FileSystem.SYSTEM.deleteRecursively(work, mustExist = false)
        }
}
