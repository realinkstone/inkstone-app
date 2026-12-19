package moe.boundless.kmp.settings.appearance

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.feature.settings.frame.FrameRateEvent
import moe.boundless.feature.settings.frame.FrameRateViewModel
import moe.boundless.kmp.HighRefreshRate
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.settings.appearance.icon.AppIconVariant
import moe.boundless.kmp.settings.appearance.icon.AppIcons
import moe.boundless.kmp.shortcuts.ShortcutPublisher
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.settings.FrameRateScreen
import moe.boundless.ui.app.settings.MintSettingsLink
import org.koin.compose.viewmodel.koinViewModel
import moe.boundless.ui.app.settings.AppearanceScreen as MintAppearanceScreen

/**
 * The Appearance page, pushed over the tabs from the More hub: connects the shared [AppearanceViewModel] to the stateless
 * [AppearanceScreen]. A choice is one write to the look store, and the root that collects the look restyles the whole app at once.
 * [onBack] leaves the page.
 */
@Composable
fun AppearanceRoute(
    onBack: () -> Unit,
    onOpenLibraryCards: () -> Unit = {},
    onOpenCardBadges: () -> Unit = {},
    onOpenSeriesPage: () -> Unit = {},
) {
    val viewModel = koinViewModel<AppearanceViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (AppearanceEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    var frameRate by rememberSaveable { mutableStateOf(false) }
    val animate = !rememberReduceMotion()
    if (frameRate) {
        BackHandler { frameRate = false }
        FrameRatePage(onBack = { frameRate = false }, animate = animate)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var icon by remember { mutableStateOf(AppIcons.current(context)) }
    val links =
        listOf(
            MintSettingsLink(
                stringResource(R.string.appearance_series_page),
                stringResource(R.string.appearance_series_page_summary),
                AppearanceTags.SERIES_PAGE,
                onOpenSeriesPage,
            ),
            MintSettingsLink(
                stringResource(R.string.appearance_library_cards),
                stringResource(R.string.appearance_library_cards_summary),
                AppearanceTags.LIBRARY_CARDS,
                onOpenLibraryCards,
            ),
            MintSettingsLink(
                stringResource(R.string.appearance_card_badges),
                stringResource(R.string.appearance_card_badges_summary),
                AppearanceTags.CARD_BADGES,
                onOpenCardBadges,
            ),
            MintSettingsLink(
                stringResource(R.string.appearance_frame_rate_title),
                stringResource(R.string.appearance_frame_rate_summary),
                AppearanceTags.FRAME_RATE,
            ) { frameRate = true },
        )
    MintHost {
        MintAppearanceScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            links = links,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = animate,
            appIcon = icon.storedId,
            onAppIcon = { id ->
                val picked = AppIconVariant.entries.firstOrNull { it.storedId == id }
                if (picked != null && picked != icon) {
                    AppIcons.select(context, picked)
                    icon = picked
                    // The shortcuts follow the icon, so they are drawn again in its accent.
                    scope.launch { ShortcutPublisher.republish(context) }
                }
            },
        )
    }
}

// Frame rate in Mint: the display's top rate goes to the model first, so the locks it offers are the display's own.
@Composable
private fun FrameRatePage(
    onBack: () -> Unit,
    animate: Boolean,
) {
    val viewModel = koinViewModel<FrameRateViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    LaunchedEffect(activity) {
        val top = activity?.let { HighRefreshRate.rates(it).maxOrNull() }
        if (top != null) viewModel.onEvent(FrameRateEvent.SetDeviceHertz(top.toInt()))
    }
    MintHost {
        FrameRateScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = animate,
        )
    }
}
