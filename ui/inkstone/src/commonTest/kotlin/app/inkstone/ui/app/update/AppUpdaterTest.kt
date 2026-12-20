package app.inkstone.ui.app.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val SUM = "9595ad609c4b5e9f115dfbc2dbca7766c99bfbd73f0384b3c3561564aa0047fc"
private const val BASE = "https://github.com/realinkstone/inkstone-app/releases/download"

private class FakePlatform(
    var quietly: Boolean = true,
    var mismatch: Boolean = false,
) : UpdatePlatform {
    val downloads = mutableListOf<Pair<String, String>>()
    val installs = mutableListOf<String>()

    override val action: UpdateAction = UpdateAction.Restart

    override fun pick(update: UpdateInfo): UpdateAsset? = UpdateFiles.pick(update.assets, UpdateTarget.Windows)

    override fun mayDownloadQuietly(): Boolean = quietly

    override suspend fun readText(url: String): String = "$SUM  inkstone-v0.2.0-windows-x64.msi\n"

    override suspend fun download(
        asset: UpdateAsset,
        sha256: String,
        onProgress: (Float?) -> Unit,
    ): String {
        downloads += asset.name to sha256
        if (mismatch) throw UpdateProblem("The download did not match its checksum and was deleted.")
        onProgress(0.5f)
        onProgress(1f)
        return "/updates/${asset.name}"
    }

    override suspend fun install(file: String): InstallStart {
        installs += file
        return InstallStart.Started
    }

    override fun clean(keep: String?) {}
}

private fun release(
    version: String,
    withSums: Boolean = true,
): UpdateCheckResult {
    val files = listOf("inkstone-v$version-windows-x64.msi", "inkstone-v$version-linux-amd64.deb")
    val names = if (withSums) files + "SHA256SUMS.txt" else files
    val assets = names.map { UpdateAsset(it, "$BASE/v$version/$it", 1) }
    return UpdateCheckResult(
        AppUpdateStatus.Available,
        UpdateInfo(version, "https://github.com/realinkstone/inkstone-app/releases/tag/v$version", assets),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdaterTest {
    private fun TestScope.updater(
        platform: FakePlatform,
        answer: UpdateCheckResult,
    ) = AppUpdater("0.1.0", platform, { answer }, backgroundScope, firstCheck = 40.seconds, every = 4.hours)

    @Test
    fun aNewerReleaseIsDownloadedAndVerifiedButNotInstalled() =
        runTest {
            val platform = FakePlatform()
            val updates = updater(platform, release("0.2.0"))
            updates.checkNow()
            runCurrent()
            val ready = assertIs<AppUpdateState.Ready>(updates.state.value)
            assertEquals("0.2.0", ready.version)
            assertEquals("https://github.com/realinkstone/inkstone-app/releases/tag/v0.2.0", ready.notesUrl)
            assertEquals(listOf("inkstone-v0.2.0-windows-x64.msi" to SUM), platform.downloads)
            assertTrue(platform.installs.isEmpty())
        }

    @Test
    fun theButtonInstallsTheVerifiedFile() =
        runTest {
            val platform = FakePlatform()
            val updates = updater(platform, release("0.2.0"))
            updates.checkNow()
            runCurrent()
            updates.installAndRestart()
            runCurrent()
            assertEquals(listOf("/updates/inkstone-v0.2.0-windows-x64.msi"), platform.installs)
            assertIs<AppUpdateState.Installing>(updates.state.value)
        }

    @Test
    fun theSameVersionIsUpToDate() =
        runTest {
            val platform = FakePlatform()
            val updates = updater(platform, release("0.1.0"))
            updates.checkNow()
            runCurrent()
            assertEquals(AppUpdateState.UpToDate, updates.state.value)
            assertTrue(platform.downloads.isEmpty())
        }

    @Test
    fun anOlderReleaseIsNeverDownloaded() =
        runTest {
            val platform = FakePlatform()
            val updates = updater(platform, release("0.0.9"))
            updates.checkNow()
            runCurrent()
            assertEquals(AppUpdateState.UpToDate, updates.state.value)
            assertTrue(platform.downloads.isEmpty())
            updates.installAndRestart()
            runCurrent()
            assertTrue(platform.installs.isEmpty())
        }

    @Test
    fun aReleaseWithoutChecksumsIsNotDownloaded() =
        runTest {
            val platform = FakePlatform()
            val updates = updater(platform, release("0.2.0", withSums = false))
            updates.checkNow()
            runCurrent()
            assertIs<AppUpdateState.Failed>(updates.state.value)
            assertTrue(platform.downloads.isEmpty())
        }

    @Test
    fun aDownloadThatDoesNotMatchItsChecksumFails() =
        runTest {
            val platform = FakePlatform(mismatch = true)
            val updates = updater(platform, release("0.2.0"))
            updates.checkNow()
            runCurrent()
            val failed = assertIs<AppUpdateState.Failed>(updates.state.value)
            assertTrue("checksum" in failed.message)
            updates.installAndRestart()
            runCurrent()
            assertTrue(platform.installs.isEmpty())
        }

    @Test
    fun aQuietFailureSaysNothingAndAnAskedOneSaysWhy() =
        runTest {
            val updates = updater(FakePlatform(), UpdateCheckResult.Failed)
            updates.start()
            advanceTimeBy(41.seconds)
            runCurrent()
            assertEquals(AppUpdateState.Idle, updates.state.value)
            updates.checkNow()
            runCurrent()
            assertIs<AppUpdateState.Failed>(updates.state.value)
        }

    @Test
    fun theFirstQuietCheckWaitsAfterLaunch() =
        runTest {
            val platform = FakePlatform()
            val updates = updater(platform, release("0.2.0"))
            updates.start()
            advanceTimeBy(30.seconds)
            runCurrent()
            assertEquals(AppUpdateState.Idle, updates.state.value)
            advanceTimeBy(11.seconds)
            runCurrent()
            assertIs<AppUpdateState.Ready>(updates.state.value)
        }

    @Test
    fun aMeteredNetworkWaitsUntilThePersonAsks() =
        runTest {
            val platform = FakePlatform(quietly = false)
            val updates = updater(platform, release("0.2.0"))
            updates.start()
            advanceTimeBy(41.seconds)
            runCurrent()
            assertIs<AppUpdateState.Waiting>(updates.state.value)
            assertTrue(platform.downloads.isEmpty())
            updates.checkNow()
            runCurrent()
            assertIs<AppUpdateState.Ready>(updates.state.value)
        }

    @Test
    fun laterPutsTheCardAwayAndKeepsTheUpdate() =
        runTest {
            val updates = updater(FakePlatform(), release("0.2.0"))
            updates.checkNow()
            runCurrent()
            assertFalse(updates.postponed.value)
            updates.later()
            assertTrue(updates.postponed.value)
            assertIs<AppUpdateState.Ready>(updates.state.value)
        }
}
