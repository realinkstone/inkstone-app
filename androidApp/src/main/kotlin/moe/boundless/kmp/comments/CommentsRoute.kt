package moe.boundless.kmp.comments

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.series.comments.CommentsRequest
import moe.boundless.feature.series.comments.CommentsViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.community.CommentsOptions
import moe.boundless.ui.app.community.CommentsScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The comments of a title: the shared Mint screen over the shared [CommentsViewModel]. Keyed by the request, so a screen shown for
 * another title, another chapter or a thread a link names gets its own holder.
 */
@Composable
internal fun CommentsRoute(
    request: CommentsRequest,
    onBack: () -> Unit,
) {
    val viewModel = koinViewModel<CommentsViewModel>(key = request.toString(), parameters = { parametersOf(request) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val options =
        remember(context) {
            CommentsOptions(
                ago = { millis ->
                    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                },
                onCopy = { text ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("comment", text))
                },
            )
        }
    MintPage { padding, animate ->
        CommentsScreen(state, viewModel::onEvent, onBack, options, contentPadding = padding, animate = animate)
    }
}
