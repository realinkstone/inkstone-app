package moe.boundless.desktop.ui.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.feature.settings.onboarding.OnboardingEvent
import moe.boundless.feature.settings.onboarding.OnboardingViewModel
import moe.boundless.ui.app.onboarding.OnboardingPlatform
import moe.boundless.ui.app.onboarding.OnboardingScreen

/**
 * Puts the first run introduction in front of [content] until it is finished or skipped. An install that already had settings, and a
 * launch before the store has been read, draw [content] at once, so the app never waits for a page it will not show.
 */
@Composable
internal fun OnboardingHost(content: @Composable () -> Unit) {
    val holder = rememberHolder<OnboardingViewModel>()
    val state by holder.state.collectAsState()
    if (state.status == OnboardingStatus.Pending) {
        Introduction(onFinish = { holder.onEvent(OnboardingEvent.Finish) })
    } else {
        content()
    }
}

/** The shared Mint introduction over the Appearance state. The desktop has no app icon to change and one sidebar look. */
@Composable
private fun Introduction(onFinish: () -> Unit) {
    val appearance = rememberHolder<AppearanceViewModel>()
    val state by appearance.state.collectAsState()
    val send = remember(appearance) { { event: AppearanceEvent -> appearance.onEvent(event) } }
    MintPushed { padding, animate ->
        OnboardingScreen(state, send, onFinish, OnboardingPlatform(), contentPadding = padding, animate = animate)
    }
}
