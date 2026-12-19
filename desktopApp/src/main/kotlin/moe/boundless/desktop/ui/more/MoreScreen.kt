package moe.boundless.desktop.ui.more

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.resilience.Resilience
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.PageHeader
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.desktop.ui.common.ColumnScrollbar
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.FitSpec
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.LocalLinkOpener
import moe.boundless.desktop.ui.nav.CommunityRoute
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.MoreRoute
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.ScrollEdges
import moe.boundless.desktop.ui.settings.appearOnce
import moe.boundless.desktop.ui.settings.rowHover
import moe.boundless.desktop.ui.settings.scrollEdgeFade
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.security.safety.SafetySurfaceOffers
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.feature.settings.account.AccountUiState
import moe.boundless.feature.settings.account.AccountViewModel
import moe.boundless.feature.settings.discord.DiscordSettingsEvent
import moe.boundless.feature.settings.discord.DiscordSettingsViewModel
import moe.boundless.feature.settings.search.SettingsSearchEvent
import moe.boundless.feature.settings.search.SettingsSearchUiState
import moe.boundless.kmp.ui.panel.PanelCard
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.more.MoreLink
import moe.boundless.ui.app.more.MoreScreen as MintMoreScreen

/** The switch of the Discord group: whether reading activity shows on the reader's Discord profile, and the way to flip it. */
@Stable
internal class ReadingActivitySwitch(
    val on: Boolean,
    val onChange: (Boolean) -> Unit,
)

/** The switch of the Discord group, or null where Discord is not on offer: the same fact that puts its level on the Source Safety page. */
@Composable
internal fun rememberReadingActivity(): ReadingActivitySwitch? {
    val discord = rememberHolder<DiscordSettingsViewModel>()
    val discordState by discord.state.collectAsState()
    val koin = LocalKoin.current
    val offered by remember(koin) {
        koin.getOrNull<SafetySurfaceOffers>()?.extra?.map { SafetySurface.DiscordPresence in it } ?: flowOf(false)
    }.collectAsState(false)
    return remember(offered, discordState.enabled, discord) {
        if (offered) ReadingActivitySwitch(discordState.enabled) { discord.onEvent(DiscordSettingsEvent.SetEnabled(it)) } else null
    }
}

/**
 * More: the shared Mint hub. Pages push over the tab, outward links open in the browser, Discord activity flips in place, and Search
 * pushes the settings search.
 */
@Composable
internal fun MoreScreen() {
    val settings = rememberHolder<SettingsViewModel>()
    val settingsState by settings.state.collectAsState()
    val activity = rememberReadingActivity()
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    val links = LocalLinkOpener.current
    val clipboard = LocalClipboardWriter.current
    val offered =
        remember(settingsState.isCreator, activity != null) {
            MoreLink.entries
                .filter { it !in DESKTOP_MISSING }
                .filter { (it != MoreLink.Moderation || settingsState.isCreator) && (it != MoreLink.ReadingActivity || activity != null) }
                .toSet()
        }
    val notes = if (activity != null) mapOf(MoreLink.ReadingActivity to if (activity.on) "ON" else "OFF") else emptyMap()
    val open = { url: String -> if (!links(url)) notices(MoreText.LINK_FAILED) }
    MintHost {
        MintMoreScreen(
            offered = offered,
            onOpen = { link ->
                when (link) {
                    MoreLink.Profile -> {
                        navigator.push(Route.Profile)
                    }

                    MoreLink.Account -> {
                        navigator.push(Route.AccountSync)
                    }

                    MoreLink.Community -> {
                        navigator.push(CommunityRoute.Home)
                    }

                    MoreLink.ReadingActivity -> {
                        activity?.let { it.onChange(!it.on) }
                    }

                    MoreLink.Backup -> {
                        navigator.push(Route.Backup)
                    }

                    MoreLink.Appearance -> {
                        navigator.push(MoreRoute.Appearance)
                    }

                    MoreLink.Navigation -> {
                        navigator.push(Route.NavigationSettings)
                    }

                    MoreLink.Reading -> {
                        navigator.push(Route.ReadingSettings())
                    }

                    MoreLink.LibraryUpdates -> {
                        navigator.push(Route.LibraryUpdates)
                    }

                    MoreLink.Downloads -> {
                        navigator.push(Route.Downloads)
                    }

                    MoreLink.Tracking -> {
                        navigator.push(Route.Tracking)
                    }

                    MoreLink.LocalFiles -> {
                        navigator.push(Route.LocalFiles)
                    }

                    MoreLink.Servers -> {
                        navigator.push(Route.Servers)
                    }

                    MoreLink.RecentUpdates -> {
                        navigator.push(Route.Updates)
                    }

                    MoreLink.Upcoming -> {
                        navigator.push(Route.Upcoming)
                    }

                    MoreLink.Statistics -> {
                        navigator.push(Route.Stats)
                    }

                    MoreLink.Sources -> {
                        navigator.push(Route.Sources())
                    }

                    MoreLink.SourcePreferences -> {
                        navigator.push(Route.SourcePreferences)
                    }

                    MoreLink.Content -> {
                        navigator.push(Route.ContentSettings)
                    }

                    MoreLink.SourceSafety -> {
                        navigator.push(Route.SourceSafety)
                    }

                    MoreLink.ParentalControls -> {
                        navigator.push(Route.ParentalControls)
                    }

                    MoreLink.AppLock -> {
                        navigator.push(Route.AppLock)
                    }

                    MoreLink.Notifications -> {
                        navigator.push(Route.Notifications)
                    }

                    MoreLink.Network -> {
                        navigator.push(Route.Network)
                    }

                    MoreLink.Storage -> {
                        navigator.push(Route.Storage)
                    }

                    MoreLink.Advanced -> {
                        navigator.push(MoreRoute.Advanced)
                    }

                    MoreLink.ErrorLog -> {
                        navigator.push(Route.ErrorLog)
                    }

                    MoreLink.Moderation -> {
                        navigator.push(Route.Moderation)
                    }

                    MoreLink.CheckForUpdates -> {
                        navigator.push(MoreRoute.About)
                    }

                    MoreLink.WhatsNew -> {
                        open(RELEASES_URL)
                    }

                    MoreLink.Discord -> {
                        open(COMMUNITY_URL)
                    }

                    MoreLink.Privacy -> {
                        open(PRIVACY_URL)
                    }

                    MoreLink.Terms -> {
                        open(TERMS_URL)
                    }

                    MoreLink.Contact -> {
                        if (!MailLink.compose(SUPPORT_ADDRESS)) {
                            clipboard.write(SUPPORT_ADDRESS)
                            notices(MoreText.MAIL_FAILED)
                        }
                    }

                    MoreLink.Diagnostics -> {
                        val session = Resilience.current
                        if (session != null) {
                            clipboard.write(Resilience.clipboardText(session))
                            notices(MoreText.DIAGNOSTICS_COPIED)
                        } else {
                            notices(MoreText.DIAGNOSTICS_MISSING)
                        }
                    }

                    MoreLink.Language -> {
                        navigator.push(MoreRoute.Language)
                    }

                    MoreLink.DriveBackup, MoreLink.Tts, MoreLink.Permissions, MoreLink.ICloud, MoreLink.Translation -> {}
                }
            },
            version = "${DesktopBuild.VERSION} (${DesktopBuild.NUMBER})",
            onSearch = { if (navigator.top != Route.SettingsSearch) navigator.push(Route.SettingsSearch) },
            notes = notes,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
        )
    }
}

/** Links the desktop has no page for. */
private val DESKTOP_MISSING =
    setOf(MoreLink.DriveBackup, MoreLink.Tts, MoreLink.Permissions, MoreLink.ICloud, MoreLink.Translation)

internal const val SUPPORT_ADDRESS = "support@boundless.moe"
internal const val COMMUNITY_URL = "https://boundless.moe/discord"
internal const val PRIVACY_URL = "https://boundless.moe/privacy"
internal const val TERMS_URL = "https://boundless.moe/terms"
internal const val RELEASES_URL = "https://github.com/realinkstone/inkstone-app/releases"
