package moe.boundless.kmp.settings.tts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.tts.TtsEvent
import moe.boundless.feature.settings.tts.TtsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.pages.TtsScreen
import org.koin.compose.viewmodel.koinViewModel
import java.util.Locale

/** The Text to Speech page over the shared Mint [TtsScreen]; a voice's language code is worded in the reader's language. */
@Composable
fun TextToSpeechRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<TtsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (TtsEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    MintPage { padding, animate ->
        TtsScreen(
            state,
            onEvent,
            onBack,
            languageName = { code -> Locale.forLanguageTag(code).displayName.ifBlank { code } },
            contentPadding = padding,
            animate = animate,
        )
    }
}
