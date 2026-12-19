package moe.boundless.desktop.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.platform.StartWithWindows
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.updates.AppUpdatesEvent
import moe.boundless.feature.settings.updates.AppUpdatesViewModel
import moe.boundless.feature.settings.updates.UpdateOutcome
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel

/** About: the version, the check for a newer release, the options of this PC, and the folders the app keeps its data and logs in. */
@Composable
internal fun AboutScreen() {
    val holder = rememberHolder<AppUpdatesViewModel>()
    val state by holder.state.collectAsState()
    val notices = LocalNotices.current
    val paths = LocalDesktopPaths.current
    val install = rememberUpdateInstall()
    val start = remember { StartWithWindows.current() }
    var startOn by remember(start) { mutableStateOf(start.isOn()) }

    LaunchedEffect(state.outcome) {
        when (state.outcome ?: return@LaunchedEffect) {
            UpdateOutcome.UpToDate -> notices("You have the newest version.")
            UpdateOutcome.Failed -> notices("The check did not finish. Try again later.")
            is UpdateOutcome.Available -> Unit
        }
        holder.onEvent(AppUpdatesEvent.OutcomeShown)
    }
    SettingsMintPage { padding, animate, onBack ->
        MintSettingsPage("About", onBack, contentPadding = padding, animate = animate) {
            MonoLabel("Version ${DesktopBuild.VERSION} (${DesktopBuild.NUMBER})", color = MintColors.Body)

            MintSection("Updates")
            val available = state.available
            MintLineRow(
                if (available != null) "Version ${available.version} is available" else "Check for a newer version",
                note = if (available != null) install.subtitle() else "Reader looks at its public releases.",
            ) {
                when {
                    state.checking -> {
                        MintSpinner()
                    }

                    available != null -> {
                        UpdateInstallButtons(install, available.releaseUrl, notices)
                    }

                    else -> {
                        MintTextAction(
                            "Check now",
                            { holder.onEvent(AppUpdatesEvent.CheckNow(DesktopBuild.VERSION)) },
                            tone = MintTone.Accent,
                        )
                    }
                }
            }

            MintSection("Windows")
            MintToggleRow(
                "Start with Windows",
                startOn,
                { want ->
                    if (start.available) {
                        if (start.set(want)) {
                            startOn = want
                        } else {
                            notices("Windows did not accept the change.")
                        }
                    }
                },
                note = startWithWindowsSubtitle(start.available),
            )

            MintSection("Your data")
            MintActionRow(
                "Library and settings",
                { if (!ExternalLinks.open(paths.dataDirectory)) notices("The folder could not be opened.") },
                trailing = "→",
                note = paths.dataDirectory.toString(),
            )
            MintActionRow(
                "Logs",
                { if (!ExternalLinks.open(paths.logsDirectory)) notices("The folder could not be opened.") },
                trailing = "→",
                note = paths.logsDirectory.toString(),
            )

            MintSection("Fonts")
            MintBody("Bricolage Grotesque, SIL Open Font License 1.1.", color = MintColors.Dim)
        }
    }
}
