package moe.boundless.kmp.library

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoriesViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.library.CategoriesScreen
import org.koin.compose.viewmodel.koinViewModel

/** Manage Categories, pushed over the shell: connects the shared [CategoriesViewModel] to the shared Mint [CategoriesScreen]. */
@Composable
fun CategoriesRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<CategoriesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (CategoriesEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintHost {
        CategoriesScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = !rememberReduceMotion(),
        )
    }
}
