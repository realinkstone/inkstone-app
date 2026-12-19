package moe.boundless.kmp.library.migration

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.library.migration.MigrationViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.library.MigrationScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.random.Random

/** The migration page: searches the target source for each chosen title, sorts the results, and moves the ones the reader keeps. */
@Composable
fun MigrationRoute(
    titleKeys: List<String>,
    targetId: String,
    matchTarget: Boolean,
    onBack: () -> Unit,
) {
    val nonce = rememberSaveable { Random.nextLong() }
    val viewModel =
        koinViewModel<MigrationViewModel>(
            key = "migration-$targetId-$nonce",
            parameters = { parametersOf(titleKeys, targetId, matchTarget) },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintHost {
        MigrationScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onBack = onBack,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
            animate = !rememberReduceMotion(),
        )
    }
}
