package moe.boundless.kmp.library.assign

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.library.CategoryAssignSheet
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The sheet's own holder store, cleared when it leaves so the next sheet for the same titles starts fresh. */
private class SheetStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

/** The shared Mint category sheet over [series]. [onDismiss] runs on close and once Save has finished. */
@Composable
fun AssignCategoriesSheet(
    series: List<SeriesRef>,
    onDismiss: () -> Unit,
) {
    val owner = remember { SheetStoreOwner() }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val viewModel =
        koinViewModel<CategoryAssignViewModel>(
            viewModelStoreOwner = owner,
            key = AssignRules.viewModelKey(series),
            parameters = { parametersOf(series) },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (CategoryAssignEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state.done) { if (state.done) dismiss() }
    MintHost { CategoryAssignSheet(state, onEvent, onDismiss, animate = !rememberReduceMotion()) }
}
