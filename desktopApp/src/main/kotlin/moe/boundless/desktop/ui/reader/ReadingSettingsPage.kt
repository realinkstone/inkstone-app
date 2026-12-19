package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.ui.app.settings.reading.ReadingSettingsScreen
import org.koin.core.parameter.parametersOf

/**
 * The Reading settings page pushed over the tabs, over the shared Mint [ReadingSettingsScreen], opened on the kind the route names
 * (`General`, `Comics` or `Novels`). Each kind has its own holder, made for the page and kept apart by key, so a kind the reader comes
 * back to is as it was. A change writes the one document the readers watch, so a reader that is open reflects it at once.
 */
@Composable
internal fun ReadingSettingsPage(route: Route.ReadingSettings) {
    val kind = ReadingSettingsKind.entries.firstOrNull { it.name == route.kind } ?: ReadingSettingsKind.Comics
    val holders =
        ReadingSettingsKind.entries.map {
            rememberHolder<ReadingSettingsViewModel>(key = "reading_settings_" + it.name, parameters = { parametersOf(it, true) })
        }
    val general by holders[ReadingSettingsKind.General.ordinal].state.collectAsState()
    val comics by holders[ReadingSettingsKind.Comics.ordinal].state.collectAsState()
    val novels by holders[ReadingSettingsKind.Novels.ordinal].state.collectAsState()
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    // A notice a holder raises is shown once, as every notice of the window is.
    for ((index, state) in listOf(general, comics, novels).withIndex()) {
        LaunchedEffect(state.message?.id) {
            val message = state.message ?: return@LaunchedEffect
            notices(message.text)
            holders[index].onEvent(ReadingSettingsEvent.MessageShown(message.id))
        }
    }
    MintPushed { padding, animate ->
        ReadingSettingsScreen(
            general,
            comics,
            novels,
            kind,
            { shown, event -> holders[shown.ordinal].onEvent(event) },
            { navigator.pop() },
            { navigator.push(Route.TextReplacement) },
            contentPadding = padding,
            animate = animate,
        )
    }
}
