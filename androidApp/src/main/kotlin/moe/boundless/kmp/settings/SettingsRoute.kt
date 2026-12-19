package moe.boundless.kmp.settings

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.data.translation.TranslationPlatform
import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsRow
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.feature.settings.updates.AppUpdatesEvent
import moe.boundless.feature.settings.updates.AppUpdatesViewModel
import moe.boundless.feature.settings.updates.UpdateOutcome
import moe.boundless.kmp.R
import moe.boundless.kmp.appupdate.AppInstaller
import moe.boundless.kmp.appupdate.appVersionName
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.reader.wiring.LocalOpenDriveBackup
import moe.boundless.kmp.reader.wiring.LocalOpenReadingSettings
import moe.boundless.kmp.reader.wiring.LocalOpenTextToSpeech
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.more.MoreLink
import moe.boundless.ui.app.more.MoreScreen
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val SUPPORT_MAIL = "mailto:support@boundless.moe?subject=Boundless%20Support"
private const val DISCORD_URL = "https://boundless.moe/discord"
private const val PRIVACY_URL = "https://boundless.moe/privacy"
private const val TERMS_URL = "https://boundless.moe/terms"
private const val RELEASES_URL = "https://github.com/realinkstone/inkstone-app/releases"

/**
 * The More tab: the shared Mint hub over the [SettingsViewModel]. A line opens a page the shell pushes over the tabs, an outward
 * link, or the update check. [onOpenSearch] pushes the Search Settings page.
 */
@Composable
fun SettingsRoute(
    onOpen: (SettingsDestination) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenContent: () -> Unit = {},
    onOpenSourcePreferences: () -> Unit = {},
    onOpenModeration: () -> Unit = {},
    onOpenLanguage: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenCommunity: () -> Unit = {},
) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SettingsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val updates = koinViewModel<AppUpdatesViewModel>()
    val update by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val openReading = LocalOpenReadingSettings.current
    val openSpeech = LocalOpenTextToSpeech.current
    val openDrive = LocalOpenDriveBackup.current
    val translation = koinInject<TranslationPlatform>().supported
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(SettingsEvent.NavHandled(id)) },
        perform = onOpen,
    )
    val offered =
        remember(translation, state.isCreator) {
            MoreLink.entries
                .filter { it !in ANDROID_MISSING }
                .filter { (it != MoreLink.Translation || translation) && (it != MoreLink.Moderation || state.isCreator) }
                .toSet()
        }
    val checking = stringResource(R.string.updates_row_checking)
    val available = update.available?.let { stringResource(R.string.updates_row_available, it.version) }
    val notes =
        when {
            update.checking -> mapOf(MoreLink.CheckForUpdates to checking)
            available != null -> mapOf(MoreLink.CheckForUpdates to available)
            else -> emptyMap()
        }
    val row = { r: SettingsRow -> onEvent(SettingsEvent.OpenRow(r)) }
    MintHost {
        MoreScreen(
            offered = offered,
            onOpen = { link ->
                when (link) {
                    MoreLink.Profile -> {
                        onOpenProfile()
                    }

                    MoreLink.Account -> {
                        row(SettingsRow.AccountSync)
                    }

                    MoreLink.Community -> {
                        onOpenCommunity()
                    }

                    MoreLink.Backup -> {
                        row(SettingsRow.Backup)
                    }

                    MoreLink.DriveBackup -> {
                        openDrive()
                    }

                    MoreLink.Appearance -> {
                        row(SettingsRow.Appearance)
                    }

                    MoreLink.Navigation -> {
                        row(SettingsRow.Navigation)
                    }

                    MoreLink.Reading -> {
                        openReading()
                    }

                    MoreLink.Tts -> {
                        openSpeech()
                    }

                    MoreLink.Translation -> {
                        row(SettingsRow.Translation)
                    }

                    MoreLink.LibraryUpdates -> {
                        row(SettingsRow.LibraryUpdates)
                    }

                    MoreLink.Downloads -> {
                        row(SettingsRow.Downloads)
                    }

                    MoreLink.Tracking -> {
                        row(SettingsRow.Tracking)
                    }

                    MoreLink.LocalFiles -> {
                        row(SettingsRow.LocalFiles)
                    }

                    MoreLink.Servers -> {
                        row(SettingsRow.Servers)
                    }

                    MoreLink.RecentUpdates -> {
                        row(SettingsRow.RecentUpdates)
                    }

                    MoreLink.Upcoming -> {
                        row(SettingsRow.Upcoming)
                    }

                    MoreLink.Statistics -> {
                        row(SettingsRow.Statistics)
                    }

                    MoreLink.Sources -> {
                        row(SettingsRow.Sources)
                    }

                    MoreLink.SourcePreferences -> {
                        onOpenSourcePreferences()
                    }

                    MoreLink.Content -> {
                        onOpenContent()
                    }

                    MoreLink.SourceSafety -> {
                        row(SettingsRow.SourceSafety)
                    }

                    MoreLink.ParentalControls -> {
                        row(SettingsRow.ParentalControls)
                    }

                    MoreLink.AppLock -> {
                        row(SettingsRow.AppLock)
                    }

                    MoreLink.Notifications -> {
                        row(SettingsRow.Notifications)
                    }

                    MoreLink.Permissions -> {
                        row(SettingsRow.Permissions)
                    }

                    MoreLink.Network -> {
                        row(SettingsRow.Network)
                    }

                    MoreLink.Storage -> {
                        onOpen(SettingsDestination.Storage)
                    }

                    MoreLink.WhatsNew -> {
                        uri.openUri(RELEASES_URL)
                    }

                    MoreLink.Contact -> {
                        uri.openUri(SUPPORT_MAIL)
                    }

                    MoreLink.Discord -> {
                        uri.openUri(DISCORD_URL)
                    }

                    MoreLink.ErrorLog -> {
                        row(SettingsRow.ErrorLog)
                    }

                    MoreLink.Moderation -> {
                        onOpenModeration()
                    }

                    MoreLink.CheckForUpdates -> {
                        if (!update.checking) updates.onEvent(AppUpdatesEvent.CheckNow(appVersionName(context)))
                    }

                    MoreLink.Privacy -> {
                        uri.openUri(PRIVACY_URL)
                    }

                    MoreLink.Terms -> {
                        uri.openUri(TERMS_URL)
                    }

                    MoreLink.Language -> {
                        onOpenLanguage()
                    }

                    MoreLink.ReadingActivity, MoreLink.Advanced, MoreLink.Diagnostics, MoreLink.ICloud -> {}
                }
            },
            version = remember(context) { versionOf(context) },
            onSearch = onOpenSearch,
            notes = notes,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
        val outcome = update.outcome
        if (outcome != null) {
            val close = { updates.onEvent(AppUpdatesEvent.OutcomeShown) }
            MintDialog(
                title =
                    stringResource(
                        if (outcome is UpdateOutcome.Available) R.string.updates_dialog_available_title else R.string.updates_row,
                    ),
                onDismiss = close,
                message =
                    when (outcome) {
                        is UpdateOutcome.Available -> stringResource(R.string.updates_dialog_available_body, outcome.update.version)
                        UpdateOutcome.UpToDate -> stringResource(R.string.updates_dialog_up_to_date)
                        UpdateOutcome.Failed -> stringResource(R.string.updates_dialog_failed)
                    },
            ) {
                if (outcome is UpdateOutcome.Available) {
                    MintTextAction(stringResource(R.string.updates_dialog_later), close, tone = MintTone.Dim)
                    MintTextAction(stringResource(R.string.updates_dialog_view), {
                        AppInstaller.start(context, outcome.update)
                        close()
                    }, tone = MintTone.Accent)
                } else {
                    MintTextAction(stringResource(R.string.updates_dialog_ok), close, tone = MintTone.Accent)
                }
            }
        }
    }
}

/** Links Android has no page for. */
private val ANDROID_MISSING =
    setOf(MoreLink.ReadingActivity, MoreLink.Advanced, MoreLink.Diagnostics, MoreLink.ICloud)

/** "3.7.0 (190)": the version and build to quote when writing to support. */
private fun versionOf(context: Context): String =
    runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        "${info.versionName} ($code)"
    }.getOrElse { "" }
