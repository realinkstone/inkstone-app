package moe.boundless.feature.backup.auto

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupScheduleSettings
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestorePreview
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.data.testing.FakeBackupSchedulePreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.engine.BackupService
import moe.boundless.feature.backup.engine.ExportedBackup
import okio.FileSystem
import okio.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AutoBackupRunnerTest {
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_000_000_000L)
        }

    private class GatedService : BackupService {
        var exports = 0
        val gate = CompletableDeferred<Unit>()

        override suspend fun export(
            sections: Set<BackupSectionId>,
            password: String?,
            target: Path,
            onProgress: (done: Int, total: Int) -> Unit,
        ): Outcome<ExportedBackup> {
            exports++
            gate.await()
            return Outcome.Success(ExportedBackup(target, sections, 10L, 0, 0))
        }

        override suspend fun open(
            file: Path,
            password: String?,
        ): Outcome<OpenResult> = error("not used")

        override suspend fun preview(
            backup: OpenedBackup,
            selection: Set<BackupSectionId>,
        ): Outcome<RestorePreview> = error("not used")

        override fun restore(
            backup: OpenedBackup,
            selection: Set<BackupSectionId>,
        ): Flow<RestoreProgress> = emptyFlow()
    }

    @Test
    fun `two due checks at once write one backup`() =
        runTest {
            val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-auto-${clock.now().toEpochMilliseconds()}-${this.hashCode()}"
            val service = GatedService()
            val schedule = FakeBackupSchedulePreferences(BackupScheduleSettings(enabled = true))
            val store = SnapshotStore(BackupDirectories(cache = dir / "cache", snapshots = dir / "snapshots"))
            val runner =
                AutoBackupRunner(service, store, schedule, NoErrorLog, clock, TestDispatcherProvider(StandardTestDispatcher(testScheduler)))

            val first = async { runner.runIfDue() }
            val second = async { runner.runIfDue() }
            runCurrent()
            service.gate.complete(Unit)
            runCurrent()

            assertEquals(1, service.exports)
            assertNotNull(first.await())
            assertNull(second.await())
            FileSystem.SYSTEM.deleteRecursively(dir, mustExist = false)
        }
}
