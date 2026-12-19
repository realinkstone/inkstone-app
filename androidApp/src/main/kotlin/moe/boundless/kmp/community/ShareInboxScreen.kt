package moe.boundless.kmp.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.TitleShare
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.shares.ShareCardViewModel
import moe.boundless.feature.social.shares.ShareInboxEvent
import moe.boundless.feature.social.shares.ShareInboxViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.community.ShareCardScreen
import moe.boundless.ui.app.community.ShareInboxScreen
import moe.boundless.ui.app.community.ShareNav
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Shared With You: the shared Mint inbox over its holder, with the opened card drawn over a holder of its own. */
@Composable
internal fun ShareInboxRoute(nav: CommunityNav) {
    val viewModel = koinViewModel<ShareInboxViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    OnReturn(loaded = state.phase != SocialPhase.Loading) {
        if (state.phase != SocialPhase.Loading) viewModel.onEvent(ShareInboxEvent.Refresh)
    }
    MintPage { padding, animate ->
        ShareInboxScreen(
            state,
            viewModel::onEvent,
            nav.back,
            card = { share, box, close -> ShareCardHost(share, box, nav, close, padding, animate) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

@Composable
private fun ShareCardHost(
    share: TitleShare,
    box: ShareBox,
    nav: CommunityNav,
    onClose: () -> Unit,
    padding: androidx.compose.foundation.layout.PaddingValues,
    animate: Boolean,
) {
    val viewModel = koinViewModel<ShareCardViewModel>(key = "share-card-${share.id}-$box", parameters = { parametersOf(share, box) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Start Reading leaves a resume request the series page takes once it can continue.
    val shareNav =
        remember(nav) {
            ShareNav(
                openSeries = { series, resume ->
                    if (resume) ShareResume.request(series)
                    nav.openSeries(series)
                },
                searchFor = nav.openSearchFor,
            )
        }
    ShareCardScreen(state, viewModel::onEvent, shareNav, onClose, contentPadding = padding, animate = animate)
}
