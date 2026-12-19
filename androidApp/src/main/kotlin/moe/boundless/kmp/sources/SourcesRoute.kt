package moe.boundless.kmp.sources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.sources.home.SourcesDestination
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.sources.SourcesScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * The Sources page, pushed over the tabs from the More hub, an empty Browse or Search, or a `boundless://addrepo` link: connects the
 * shared [SourcesHomeViewModel] to the shared Mint [SourcesScreen]. Opening a repository or a source's settings is the shell's to
 * perform, so the screen asks through [onOpenRepo] and [onOpenSourceSettings] and then acknowledges the request. [onBack] leaves the
 * page. A [prefillRepoUrl] from a link is put in the add field once and never added by itself: the reader taps Add.
 */
@Composable
fun SourcesRoute(
    onBack: () -> Unit,
    prefillRepoUrl: String? = null,
    onOpenRepo: (String) -> Unit = {},
    onOpenSourceSettings: (String) -> Unit = {},
) {
    val viewModel = koinViewModel<SourcesHomeViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (SourcesHomeEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    // Saved, not remembered: a page pushed over this one takes it out of composition, and a plain flag would be new on the way back.
    var prefillSent by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(prefillRepoUrl) {
        prefillEventsToSend(prefillRepoUrl, prefillSent)?.let { events ->
            prefillSent = true
            events.forEach(onEvent)
        }
    }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(SourcesHomeEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is SourcesDestination.RepoCatalog -> onOpenRepo(destination.repoUrl)
                is SourcesDestination.SourceSettings -> onOpenSourceSettings(destination.sourceId)
            }
        },
    )
    MintPage { padding, animate ->
        SourcesScreen(state = state, onEvent = onEvent, onBack = onBack, contentPadding = padding, animate = animate)
    }
}

/**
 * The events that put the address of a link in the add field and ask to add it, which brings up the terms the repository is added under,
 * or null for a page opened without one (or with a blank one). Nothing is saved until the reader accepts the terms.
 */
internal fun prefillEventsFor(prefillRepoUrl: String?): List<SourcesHomeEvent>? =
    prefillRepoUrl
        ?.takeIf {
            it.isNotBlank()
        }?.let { listOf(SourcesHomeEvent.AddRepoUrlChanged(it), SourcesHomeEvent.AddRepo) }

/** [prefillEventsFor] unless the address was already [alreadySent], so a return to the page does not ask again for one the reader used. */
internal fun prefillEventsToSend(
    prefillRepoUrl: String?,
    alreadySent: Boolean,
): List<SourcesHomeEvent>? = if (alreadySent) null else prefillEventsFor(prefillRepoUrl)
