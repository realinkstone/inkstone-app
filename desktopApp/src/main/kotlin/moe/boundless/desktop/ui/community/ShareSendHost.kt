package moe.boundless.desktop.ui.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.social.shares.ShareSendViewModel
import moe.boundless.ui.app.share.ShareSendSheet
import org.koin.core.parameter.parametersOf

/** Share With a Friend: the shared Mint sheet over the send holder of [draft]. A new holder for each opening. */
@Composable
internal fun ShareSendHost(
    draft: ShareDraft,
    onDismiss: () -> Unit,
) {
    val holder = rememberScopedHolder<ShareSendViewModel>("share-send") { parametersOf(draft) }
    val state by holder.state.collectAsState()
    MintHost { ShareSendSheet(state, holder::onEvent, onDismiss, animate = !LocalReduceMotion.current) }
}
