package moe.boundless.kmp.reader.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.reading.ReadingSettingsScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The Reading settings page of More over the shared Mint [ReadingSettingsScreen], opened on [kind]. General, Comics and Novels each
 * have their own holder, made for the page surface and kept apart by key, so a kind the reader comes back to is as it was.
 */
@Composable
fun ReadingSettingsRoute(
    kind: ReadingSettingsKind,
    onBack: () -> Unit,
    onOpenTextReplace: () -> Unit = {},
) {
    val holders =
        ReadingSettingsKind.entries.map {
            koinViewModel<ReadingSettingsViewModel>(key = "reading_settings_" + it.name, parameters = { parametersOf(it, true) })
        }
    val general by holders[ReadingSettingsKind.General.ordinal].state.collectAsStateWithLifecycle()
    val comics by holders[ReadingSettingsKind.Comics.ordinal].state.collectAsStateWithLifecycle()
    val novels by holders[ReadingSettingsKind.Novels.ordinal].state.collectAsStateWithLifecycle()
    MintPage { padding, animate ->
        ReadingSettingsScreen(
            general,
            comics,
            novels,
            kind,
            { shown, event -> holders[shown.ordinal].onEvent(event) },
            onBack,
            onOpenTextReplace,
            contentPadding = padding,
            animate = animate,
        )
    }
}
