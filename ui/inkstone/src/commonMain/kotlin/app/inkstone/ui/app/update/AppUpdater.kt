package app.inkstone.ui.app.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** How handing a verified file to the installer went. */
public enum class InstallStart {
    /** The installer has it. On Windows and macOS the app is closing. */
    Started,

    /** Android has to be told first that Inkstone may install apps; its settings page is open. */
    NeedsPermission,

    /** The file is gone (a cache was cleared), so it has to be downloaded again. */
    Missing,

    Failed,
}

/** A failure with words the person can read. Anything else thrown reads as a download that did not finish. */
public class UpdateProblem(
    message: String,
) : Exception(message)

/** What each platform does for [AppUpdater]: which file it takes, how it downloads and verifies it, and how it installs it. */
public interface UpdatePlatform {
    public val action: UpdateAction

    /** The file of a release this device installs, or null when there is none for it. */
    public fun pick(update: UpdateInfo): UpdateAsset?

    /** Whether a download may start without being asked for (Android says no on a metered network). */
    public fun mayDownloadQuietly(): Boolean = true

    /** The text at [url] (the release's checksums). */
    public suspend fun readText(url: String): String

    /**
     * Downloads [asset] into the update folder and checks its SHA-256 against [sha256] before it is kept, returning its path. A file
     * already there with the right checksum is kept without a download. A file that does not match is deleted and an
     * [UpdateProblem] thrown.
     */
    public suspend fun download(
        asset: UpdateAsset,
        sha256: String,
        onProgress: (Float?) -> Unit,
    ): String

    /** Hands the verified [file] to the installer. */
    public suspend fun install(file: String): InstallStart

    /** Deletes what earlier updates left in the update folder, except [keep]. */
    public fun clean(keep: String?)
}

/**
 * The shared update engine. A quiet check runs [firstCheck] after [start] and then every [every]; a newer release is downloaded
 * and verified in the background, and nothing is installed until [installAndRestart]. [releases] is the engine's release check
 * (GitHub's latest release, which is never a draft or a prerelease).
 */
public class AppUpdater(
    override val currentVersion: String,
    private val platform: UpdatePlatform,
    private val releases: suspend (String) -> UpdateCheckResult,
    private val scope: CoroutineScope,
    private val firstCheck: Duration = 40.seconds,
    private val every: Duration = 4.hours,
) : AppUpdates {
    private val mutableState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    private val mutablePostponed = MutableStateFlow(false)
    private val busy = Mutex()
    private var loop: Job? = null
    private var file: String? = null

    override val action: UpdateAction get() = platform.action
    override val state: StateFlow<AppUpdateState> = mutableState.asStateFlow()
    override val postponed: StateFlow<Boolean> = mutablePostponed.asStateFlow()

    /** Starts the quiet checks. A second call does nothing. */
    public fun start() {
        if (loop != null) return
        loop =
            scope.launch {
                delay(firstCheck)
                while (isActive) {
                    cycle(asked = false)
                    delay(every)
                }
            }
    }

    override fun checkNow() {
        scope.launch { cycle(asked = true) }
    }

    override fun later() {
        mutablePostponed.value = true
    }

    override fun installAndRestart() {
        val ready = mutableState.value as? AppUpdateState.Ready ?: return
        val path = file ?: return
        scope.launch {
            if (!busy.tryLock()) return@launch
            val outcome =
                try {
                    install(ready, path)
                } finally {
                    busy.unlock()
                }
            // The file was gone: it is fetched again, and the card comes back when it is verified.
            if (outcome == InstallStart.Missing) cycle(asked = true)
        }
    }

    private suspend fun install(
        ready: AppUpdateState.Ready,
        path: String,
    ): InstallStart {
        mutableState.value = AppUpdateState.Installing(ready.version)
        val outcome =
            try {
                platform.install(path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                InstallStart.Failed
            }
        when (outcome) {
            // On Windows and macOS the app closes now. Elsewhere the system's installer has taken over, so the card goes.
            InstallStart.Started -> {
                if (platform.action != UpdateAction.Restart) {
                    mutablePostponed.value = true
                    mutableState.value = ready.copy(note = null)
                }
            }

            InstallStart.NeedsPermission -> {
                mutableState.value = ready.copy(note = "Allow Inkstone to install apps, then press Install update again.")
            }

            InstallStart.Failed -> {
                mutableState.value = ready.copy(note = "The installer could not be started. Try again.")
            }

            InstallStart.Missing -> {
                file = null
                mutableState.value = AppUpdateState.Idle
            }
        }
        return outcome
    }

    private suspend fun cycle(asked: Boolean) {
        if (!busy.tryLock()) return
        try {
            check(asked)
        } finally {
            busy.unlock()
        }
    }

    private suspend fun check(asked: Boolean) {
        val before = mutableState.value
        // Inkstone is closing for the update: nothing more to check.
        if (before is AppUpdateState.Installing) return
        val ready = before as? AppUpdateState.Ready
        if (ready == null) mutableState.value = AppUpdateState.Checking
        val result =
            try {
                releases(currentVersion)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateCheckResult.Failed
            }
        val update = result.update
        when {
            result.status == AppUpdateStatus.Failed -> {
                // A quiet check that fails says nothing; one the person asked for says why.
                mutableState.value =
                    when {
                        ready != null -> ready
                        asked -> AppUpdateState.Failed("Inkstone could not reach GitHub. Check the connection and try again.")
                        else -> before
                    }
            }

            update == null || !UpdateFiles.isNewer(update.version, currentVersion) -> {
                mutableState.value = ready ?: AppUpdateState.UpToDate
                if (ready == null) platform.clean(keep = null)
            }

            // The one downloaded already is the newest.
            ready != null && !UpdateFiles.isNewer(update.version, ready.version) -> {
                mutableState.value = ready
            }

            !asked && !platform.mayDownloadQuietly() -> {
                mutableState.value =
                    ready ?: AppUpdateState.Waiting(update.version, "Inkstone ${update.version} downloads on Wi-Fi, or press Download.")
            }

            else -> {
                fetch(update, ready)
            }
        }
    }

    private suspend fun fetch(
        update: UpdateInfo,
        ready: AppUpdateState.Ready?,
    ) {
        val version = update.version
        try {
            val asset = platform.pick(update) ?: throw UpdateProblem("Inkstone $version is out, but not yet for this device.")
            val sums =
                update.assets.firstOrNull { it.name.equals(UpdateFiles.SUMS_NAME, ignoreCase = true) }
                    ?: throw UpdateProblem("Inkstone $version lists no checksums, so it was not downloaded.")
            mutableState.value = AppUpdateState.Downloading(version, null)
            if (!UpdateFiles.isTrustedUrl(sums.url) || !UpdateFiles.isTrustedUrl(asset.url)) {
                throw UpdateProblem("Inkstone $version points outside GitHub, so it was not downloaded.")
            }
            val expected =
                UpdateFiles.checksumFor(platform.readText(sums.url), asset.name)
                    ?: throw UpdateProblem("Inkstone $version lists no checksum for this device's file, so it was not downloaded.")
            var shown = -1
            val path =
                platform.download(asset, expected) { progress ->
                    val percent = progress?.let { (it * PERCENT).toInt() } ?: -1
                    if (percent != shown) {
                        shown = percent
                        mutableState.value = AppUpdateState.Downloading(version, progress)
                    }
                }
            file = path
            platform.clean(keep = path)
            mutableState.value = AppUpdateState.Ready(version, update.releaseUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: UpdateProblem) {
            mutableState.value = ready ?: AppUpdateState.Failed(e.message.orEmpty())
        } catch (e: Exception) {
            mutableState.value = ready ?: AppUpdateState.Failed("The download did not finish. Inkstone tries again later.")
        }
    }

    private companion object {
        const val PERCENT = 100
    }
}
