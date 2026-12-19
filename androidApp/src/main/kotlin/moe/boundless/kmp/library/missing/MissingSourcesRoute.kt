package moe.boundless.kmp.library.missing

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.missing.MissingSourcesViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.library.MissingSourcesScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Missing Sources page: what the library lacks, what the saved repositories offer for it, and one tap to install it. */
@Composable
fun MissingSourcesRoute(
    onBack: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenMigration: (titleKeys: List<String>, targetId: String) -> Unit,
) {
    val viewModel = koinViewModel<MissingSourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintHost {
        MissingSourcesScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onBack = onBack,
            onOpenSources = onOpenSources,
            onOpenMigration = onOpenMigration,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = !rememberReduceMotion(),
        )
    }
}
