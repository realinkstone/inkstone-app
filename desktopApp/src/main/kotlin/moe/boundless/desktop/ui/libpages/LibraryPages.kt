package moe.boundless.desktop.ui.libpages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoriesViewModel
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.library.LibraryUpdatesViewModel
import moe.boundless.feature.library.duplicates.MergeDuplicatesEvent
import moe.boundless.feature.library.duplicates.MergeDuplicatesViewModel
import moe.boundless.feature.library.migration.MigrationEvent
import moe.boundless.feature.library.migration.MigrationViewModel
import moe.boundless.feature.library.missing.MissingSourcesEvent
import moe.boundless.feature.library.missing.MissingSourcesViewModel
import moe.boundless.ui.app.library.CategoriesScreen
import moe.boundless.ui.app.library.LibraryUpdatesScreen
import moe.boundless.ui.app.library.MergeDuplicatesScreen
import moe.boundless.ui.app.library.MigrationScreen
import moe.boundless.ui.app.library.MissingSourcesScreen
import org.koin.core.parameter.parametersOf
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Manage Categories: connects the shared holder to the Mint page every platform shares. */
@Composable
internal fun CategoriesScreen() {
    val holder = rememberHolder<CategoriesViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: CategoriesEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    MintPushed { padding, animate ->
        CategoriesScreen(state = state, onEvent = send, onBack = { navigator.pop() }, contentPadding = padding, animate = animate)
    }
}

/** The Missing Sources page. The search belongs to the page: it runs again each time the page opens. */
@Composable
internal fun MissingScreen() {
    val holder = rememberScopedHolder<MissingSourcesViewModel>("missing-sources")
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: MissingSourcesEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    MintPushed { padding, animate ->
        MissingSourcesScreen(
            state = state,
            onEvent = send,
            onBack = { navigator.pop() },
            onOpenSources = { navigator.push(Route.Sources()) },
            onOpenMigration = { keys, target -> navigator.push(Route.Migration(keys.joinToString("\n"), target)) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

/** The Merge Duplicates page. The comparison belongs to the page: it runs again each time the page opens. */
@Composable
internal fun DuplicatesScreen() {
    val holder = rememberScopedHolder<MergeDuplicatesViewModel>("merge-duplicates")
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: MergeDuplicatesEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    MintPushed { padding, animate ->
        MergeDuplicatesScreen(state = state, onEvent = send, onBack = { navigator.pop() }, contentPadding = padding, animate = animate)
    }
}

/** The library keys a [Route.Migration] carries, one per line. */
internal fun migrationKeysOf(titleKeys: String): List<String> = titleKeys.split('\n').filter { it.isNotBlank() }

/** The migration page: searches the target source for each chosen title and moves the ones the reader keeps. */
@Composable
internal fun MigrationScreen(route: Route.Migration) {
    val keys = remember(route.titleKeys) { migrationKeysOf(route.titleKeys) }
    val holder =
        rememberScopedHolder<MigrationViewModel>("migration:${route.targetId}:${route.titleKeys}") {
            parametersOf(keys, route.targetId, route.matchTarget)
        }
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: MigrationEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    MintPushed { padding, animate ->
        MigrationScreen(state = state, onEvent = send, onBack = { navigator.pop() }, contentPadding = padding, animate = animate)
    }
}

/** The Library Updates page. F5 checks now. The desktop page has no notification rows. */
@Composable
internal fun UpdatesScreen() {
    val holder = rememberHolder<LibraryUpdatesViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: LibraryUpdatesEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect {
            if (it == Shortcut.Refresh && navigator.top is Route.LibraryUpdates && !state.progress.running) {
                send(LibraryUpdatesEvent.UpdateNow)
            }
        }
    }
    MintPushed { padding, animate ->
        LibraryUpdatesScreen(
            state = state,
            notificationsOn = true,
            onEvent = send,
            onBack = { navigator.pop() },
            onOpenSystemSettings = {},
            stamp = { millis -> STAMP.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
