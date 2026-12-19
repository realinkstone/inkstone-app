package moe.boundless.kmp.settings.moderation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.moderation.ModerationEvent
import moe.boundless.feature.settings.moderation.ModerationViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.moderation.ModerationScreen
import org.koin.compose.viewmodel.koinViewModel

/** The creator's moderation panel over the shared Mint [ModerationScreen]. */
@Composable
fun ModerationRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<ModerationViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (ModerationEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate ->
        ModerationScreen(
            state,
            onEvent,
            relative = { relativeTime(it.toLongOrNull()) },
            dateTime = { dateTime(it.toLongOrNull()) },
            dateOnly = { dateOnly(it.toLongOrNull()) },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}
