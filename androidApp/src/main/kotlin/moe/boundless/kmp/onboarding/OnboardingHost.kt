package moe.boundless.kmp.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.feature.settings.onboarding.OnboardingEvent
import moe.boundless.feature.settings.onboarding.OnboardingViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.navsettings.rememberCinematicSidebar
import moe.boundless.kmp.navsettings.showsSidebarChoice
import moe.boundless.kmp.settings.appearance.icon.AppIconVariant
import moe.boundless.kmp.settings.appearance.icon.AppIcons
import moe.boundless.kmp.shortcuts.ShortcutPublisher
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.onboarding.OnboardingPlatform
import moe.boundless.ui.app.onboarding.OnboardingScreen
import moe.boundless.ui.app.settings.navigation.NavigationChoice
import org.koin.compose.viewmodel.koinViewModel

private const val STANDARD = "standard"
private const val CINEMATIC = "cinematic"

/**
 * Puts the first run introduction in front of [content] until it is finished or skipped. An install that already had settings,
 * and a launch before the store has been read, draw [content] at once, so the app never waits for a page it will not show.
 */
@Composable
internal fun OnboardingHost(content: @Composable () -> Unit) {
    val viewModel = koinViewModel<OnboardingViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.status == OnboardingStatus.Pending) {
        OnboardingRoute(onFinish = { viewModel.onEvent(OnboardingEvent.Finish) })
    } else {
        content()
    }
}

/** The shared Mint [OnboardingScreen] over the Appearance state, with the launcher icon and the sidebar this device stores. */
@Composable
private fun OnboardingRoute(onFinish: () -> Unit) {
    val appearance = koinViewModel<AppearanceViewModel>()
    val state by appearance.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val window = LocalWindowInfo.current.containerDpSize
    val offersSidebar = showsSidebarChoice(window.width.value, window.height.value)
    val cinematic = rememberCinematicSidebar()
    var icon by remember { mutableStateOf(AppIcons.current(context)) }
    val standardTitle = stringResource(R.string.navsettings_sidebar_style_standard)
    val cinematicTitle = stringResource(R.string.navsettings_sidebar_style_cinematic)
    val platform =
        OnboardingPlatform(
            appIcon = icon.storedId,
            onAppIcon = { id ->
                val picked = AppIconVariant.entries.firstOrNull { it.storedId == id }
                if (picked != null && picked != icon) {
                    AppIcons.select(context, picked)
                    icon = picked
                    scope.launch { ShortcutPublisher.republish(context) }
                }
            },
            sidebarLooks =
                if (offersSidebar) {
                    listOf(NavigationChoice(STANDARD, standardTitle, null), NavigationChoice(CINEMATIC, cinematicTitle, null))
                } else {
                    emptyList()
                },
            sidebarLook = if (cinematic.on) CINEMATIC else STANDARD,
            onSidebarLook = { cinematic.set(it == CINEMATIC) },
        )
    MintPage { padding, animate ->
        OnboardingScreen(state, appearance::onEvent, onFinish, platform, contentPadding = padding, animate = animate)
    }
}
