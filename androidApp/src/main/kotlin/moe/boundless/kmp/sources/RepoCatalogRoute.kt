package moe.boundless.kmp.sources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.sources.RepoCatalogScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The catalog of the repository at [repoUrl]: connects the shared [RepoCatalogViewModel] to the shared Mint [RepoCatalogScreen].
 * [onBack] leaves the screen. [onOpenSettings] is the action of the hint shown when the content gate hides every listing; a screen
 * cannot navigate by itself, so the shell maps it to showing the More tab, which first pops every pushed page.
 */
@Composable
fun RepoCatalogRoute(
    repoUrl: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    // Keyed by the address, so a screen shown for another repository gets its own holder.
    val viewModel = koinViewModel<RepoCatalogViewModel>(key = repoUrl, parameters = { parametersOf(repoUrl) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (RepoCatalogEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate ->
        RepoCatalogScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            onOpenSettings = onOpenSettings,
            contentPadding = padding,
            animate = animate,
        )
    }
}
