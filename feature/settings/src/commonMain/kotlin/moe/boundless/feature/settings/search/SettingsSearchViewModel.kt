package moe.boundless.feature.settings.search

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel

/**
 * State holder of the Search Settings page: the query, the settings that hold every word of it, and the page a tapped result opens.
 * The index is searched at once for each keystroke, since it is a few hundred short entries. A result stays what it was when
 * the reader taps it, so the id it carries is the entry's place in the platform's index.
 */
public class SettingsSearchViewModel internal constructor(
    platform: SettingsPlatform,
    private val index: List<SettingsSearchEntry> = SettingsSearchIndex.forPlatform(platform),
) : ScreenViewModel<SettingsSearchUiState, SettingsSearchEvent>() {
    private val mutableState = MutableStateFlow(SettingsSearchUiState())
    override val state: StateFlow<SettingsSearchUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()

    override fun onEvent(event: SettingsSearchEvent) {
        when (event) {
            is SettingsSearchEvent.SetQuery -> {
                search(event.text)
            }

            SettingsSearchEvent.ClearQuery -> {
                search("")
            }

            is SettingsSearchEvent.Open -> {
                open(event.id)
            }

            is SettingsSearchEvent.NavHandled -> {
                mutableState.update {
                    if (it.navRequest?.id ==
                        event.id
                    ) {
                        it.copy(navRequest = null)
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun search(text: String) {
        val matches = SettingsSearch.find(text, index)
        mutableState.update {
            it.copy(
                query = text,
                hasWords = SettingsSearch.words(text).isNotEmpty(),
                results =
                    matches.map { match ->
                        SearchResultRow(match.position, LabelRuns(match.runs), match.entry.section, match.entry.subtitle)
                    },
            )
        }
    }

    private fun open(id: Int) {
        val entry = index.getOrNull(id) ?: return
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), entry.destination)) }
    }
}
