package moe.boundless.kmp.browse.catalog

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.browse.catalog.CatalogueDestination
import moe.boundless.feature.browse.catalog.CatalogueGridEvent
import moe.boundless.feature.browse.catalog.CatalogueGridRequest
import moe.boundless.feature.browse.catalog.CatalogueGridViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.browse.CatalogueGridScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The full catalogue grid as a pushed page: connects the shared [CatalogueGridViewModel], opened with [order] and [tag], to the Mint
 * [CatalogueGridScreen]. Opening a title is the shell's, through [onOpenSeries].
 */
@Composable
internal fun CatalogueGridRoute(
    order: CatalogOrder,
    tag: String,
    onBack: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
) {
    val viewModel =
        koinViewModel<CatalogueGridViewModel>(
            key = "catalogue-$order-$tag",
            parameters = { parametersOf(CatalogueGridRequest(order, tag)) },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (CatalogueGridEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { _ -> onEvent(CatalogueGridEvent.NavHandled) },
        perform = { destination ->
            when (destination) {
                is CatalogueDestination.OpenSeries -> onOpenSeries(destination.series)
                is CatalogueDestination.OpenGrid -> Unit
            }
        },
    )
    MintHost {
        CatalogueGridScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
    }
}
