package moe.boundless.kmp.library.migration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.library.migration.MigrationSetupViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.random.Random
import moe.boundless.ui.app.library.MigrationTargetSheet as MintMigrationTargetSheet

/** "Migrate to": the shared Mint sheet for [titles]. A tap on a source ends it with [onPick]. */
@Composable
internal fun MigrationTargetSheet(
    titles: List<SeriesRef>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val keys = remember(titles) { titles.map { libraryKey(it) } }
    val nonce = rememberSaveable { Random.nextLong() }
    val viewModel = koinViewModel<MigrationSetupViewModel>(key = "migration-setup-$nonce", parameters = { parametersOf(keys) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintHost { MintMigrationTargetSheet(state, viewModel::onEvent, onPick, onDismiss, animate = !rememberReduceMotion()) }
}
