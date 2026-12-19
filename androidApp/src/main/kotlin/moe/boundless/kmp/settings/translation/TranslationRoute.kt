package moe.boundless.kmp.settings.translation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.translation.TranslationEvent
import moe.boundless.feature.settings.translation.TranslationViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.TranslationScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Live Translation page over the shared Mint [TranslationScreen]. */
@Composable
fun TranslationRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<TranslationViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (TranslationEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onEvent(TranslationEvent.Resumed) }
    MintPage { padding, animate -> TranslationScreen(state, onEvent, onBack, contentPadding = padding, animate = animate) }
}
