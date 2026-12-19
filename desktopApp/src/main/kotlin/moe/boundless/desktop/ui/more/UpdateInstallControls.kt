package moe.boundless.desktop.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.platform.InstallerLauncher
import moe.boundless.desktop.platform.InstallerOutcome
import moe.boundless.desktop.platform.InstallerSource
import moe.boundless.desktop.platform.MacUpdateInstaller
import moe.boundless.desktop.platform.UpdateInstaller
import moe.boundless.desktop.ui.AccentButton
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.LocalWindowCommands
import moe.boundless.desktop.ui.TextAction
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import java.nio.file.Path
import java.nio.file.Paths

/** Where the update stands on this page. */
internal sealed interface InstallStep {
    data object Idle : InstallStep

    /** The installer is arriving; [progress] is 0 to 1, or null while its size is unknown. */
    data class Downloading(
        val progress: Float?,
    ) : InstallStep

    /** The installer is verified and waits for the reader to run it. */
    data class Ready(
        val file: Path,
    ) : InstallStep

    data class Failed(
        val text: String,
    ) : InstallStep
}

/** The sentence for a download that did not end in a verified installer. */
internal fun InstallerOutcome.failureText(): String =
    when (this) {
        is InstallerOutcome.Ready -> {
            ""
        }

        InstallerOutcome.NoInstaller -> {
            if (HostOs.current == HostOs.MacOs) "There is no newer Mac build to install yet." else "This release has no Windows installer."
        }

        InstallerOutcome.NoChecksum -> {
            "This release does not list a checksum for its installer, so it was not downloaded."
        }

        InstallerOutcome.Mismatch -> {
            "The download did not match its checksum and was deleted."
        }

        InstallerOutcome.Failed -> {
            "The download did not finish. Try again later."
        }
    }

/** The update the About page offers: download the installer of the newest release, verify it, and run it on a click. */
internal class UpdateInstall(
    private val installer: InstallerSource,
) {
    var step: InstallStep by mutableStateOf(InstallStep.Idle)
        private set

    /** Starts the download unless one is running. */
    fun start(scope: CoroutineScope) {
        if (step is InstallStep.Downloading) return
        step = InstallStep.Downloading(null)
        scope.launch {
            val outcome = installer.prepare { step = InstallStep.Downloading(it) }
            step = if (outcome is InstallerOutcome.Ready) InstallStep.Ready(outcome.file) else InstallStep.Failed(outcome.failureText())
        }
    }

    /** The line under the title of the row. */
    fun subtitle(): String =
        when (val current = step) {
            InstallStep.Idle -> "Reader downloads the installer, checks it against the release, and asks before it runs."
            is InstallStep.Downloading -> current.progress?.let { "Downloading, ${(it * PERCENT).toInt()} percent." } ?: "Downloading."
            is InstallStep.Ready -> "The installer is verified. Reader closes and the installer takes over."
            is InstallStep.Failed -> current.text
        }

    private companion object {
        const val PERCENT = 100
    }
}

@Composable
internal fun rememberUpdateInstall(): UpdateInstall =
    remember {
        val directory = Paths.get(System.getProperty("java.io.tmpdir")).resolve("Inkstone-update")
        UpdateInstall(
            if (HostOs.current == HostOs.MacOs) {
                MacUpdateInstaller(directory, DesktopBuild.USER_AGENT, DesktopBuild.MAC_BUILD)
            } else {
                UpdateInstaller(directory, DesktopBuild.USER_AGENT)
            },
        )
    }

/** The buttons of the update row, by step. */
@Composable
internal fun UpdateInstallButtons(
    install: UpdateInstall,
    releaseUrl: String,
    notices: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val commands = LocalWindowCommands.current
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        when (val step = install.step) {
            is InstallStep.Downloading -> {
                step.progress?.let { MonoLabel("${(it * 100).toInt()}%", color = MintColors.Body) }
                MintSpinner()
            }

            is InstallStep.Ready -> {
                MintTextAction("Install now", {
                    if (InstallerLauncher.run(step.file)) commands.quitApp() else notices("The installer could not be started.")
                }, tone = MintTone.Accent)
            }

            else -> {
                MintTextAction("Release page", {
                    if (!ExternalLinks.browse(releaseUrl)) notices("The release page could not be opened.")
                }, tone = MintTone.Dim)
                MintTextAction(
                    if (step is InstallStep.Failed) "Try again" else "Download and install",
                    { install.start(scope) },
                    tone = MintTone.Accent,
                )
            }
        }
    }
}
