package moe.boundless.desktop.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignViewModel
import moe.boundless.ui.app.library.CategoryAssignSheet
import org.koin.core.parameter.parametersOf

/**
 * The category question for [series]: the shared Mint sheet, with its state holder kept as long as the sheet is open. [onDismiss] runs
 * when it is closed and when Save has finished.
 */
@Composable
internal fun AssignCategoriesDialog(
    series: List<SeriesRef>,
    onDismiss: () -> Unit,
) {
    val key = "assign:" + series.joinToString(",") { "${it.sourceId}:${it.mangaId}" }
    val holder = rememberScopedHolder<CategoryAssignViewModel>(key) { parametersOf(series) }
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: CategoryAssignEvent -> holder.onEvent(event) } }
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state.done) { if (state.done) dismiss() }
    MintHost { CategoryAssignSheet(state, send, onDismiss, animate = !LocalReduceMotion.current) }
}
