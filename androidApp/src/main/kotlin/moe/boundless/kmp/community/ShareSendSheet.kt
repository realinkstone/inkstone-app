package moe.boundless.kmp.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.feature.social.shares.ShareSendViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import moe.boundless.ui.app.share.ShareSendSheet as MintShareSendSheet

/** Share With a Friend: the shared Mint sheet over the send holder of [draft]. A new holder for each opening. */
@Composable
internal fun ShareSendSheet(
    draft: ShareDraft,
    onDismiss: () -> Unit,
) {
    val opening = rememberSaveable { System.nanoTime() }
    val viewModel = koinViewModel<ShareSendViewModel>(key = "share-send-$opening", parameters = { parametersOf(draft) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintHost {
        MintShareSendSheet(state = state, onEvent = viewModel::onEvent, onDismiss = onDismiss, animate = !rememberReduceMotion())
    }
}
