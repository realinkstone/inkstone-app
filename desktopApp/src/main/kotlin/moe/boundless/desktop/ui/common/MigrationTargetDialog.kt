package moe.boundless.desktop.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.library.migration.MigrationSetupEvent
import moe.boundless.feature.library.migration.MigrationSetupViewModel
import moe.boundless.ui.app.library.MigrationTargetSheet
import org.koin.core.parameter.parametersOf

/** The titles of a migration as the route carries them: their library keys, one per line, because a route argument is a primitive. */
internal fun migrationKeys(titles: List<SeriesRef>): String = titles.joinToString("\n") { libraryKey(it) }

/**
 * "Migrate to": the shared Mint sheet with the options of the next run and the installed sources [titles] can move to. A click on a
 * source ends the sheet with [onPick]; nothing is changed until the migration page's Move is confirmed.
 */
@Composable
internal fun MigrationTargetDialog(
    titles: List<SeriesRef>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val keys = remember(titles) { titles.map { libraryKey(it) } }
    val holder = rememberScopedHolder<MigrationSetupViewModel>("migration-setup:${keys.joinToString(",")}") { parametersOf(keys) }
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: MigrationSetupEvent -> holder.onEvent(event) } }
    MintHost { MigrationTargetSheet(state, send, onPick, onDismiss, animate = !LocalReduceMotion.current) }
}
