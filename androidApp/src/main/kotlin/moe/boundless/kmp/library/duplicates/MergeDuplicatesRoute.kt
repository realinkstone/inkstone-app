package moe.boundless.kmp.library.duplicates

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.duplicates.MergeDuplicatesViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.library.MergeDuplicatesScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Merge Duplicates page: the saved titles that are one book, merged on one tap and put back on another. */
@Composable
fun MergeDuplicatesRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<MergeDuplicatesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintHost {
        MergeDuplicatesScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = !rememberReduceMotion(),
        )
    }
}
