package moe.boundless.kmp.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.ui.app.community.ViewerCommunity
import org.koin.compose.viewmodel.koinViewModel

/**
 * Reads the reader's own guild once, so the profile card can wear its frame and Season chip. A reader with no guild, signed out or
 * offline gets an empty answer and the card stays as it was: this is decoration, never a reason for an error.
 */
internal class ViewerCommunityViewModel(
    private val guilds: GuildsRepository,
) : ViewModel() {
    private val mutable = MutableStateFlow(ViewerCommunity())
    val state: StateFlow<ViewerCommunity> = mutable.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            val answer = guilds.mine()
            val guild = (answer as? CommunityResult.Success)?.value ?: return@launch
            mutable.value =
                ViewerCommunity.of(guild.card)
        }
    }
}

/** The frame and chip the reader's own card wears, kept current while the card is on screen. */
@Composable
internal fun rememberViewerCommunity(signedIn: Boolean): ViewerCommunity {
    if (!signedIn) return remember { ViewerCommunity() }
    val viewModel = koinViewModel<ViewerCommunityViewModel>()
    val state: State<ViewerCommunity> = viewModel.state.collectAsStateWithLifecycle()
    OnReturn(loaded = state.value != ViewerCommunity()) { viewModel.reload() }
    return state.value
}
