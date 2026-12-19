package moe.boundless.desktop.ui.comments

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.relativeTime
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberTitleHolder
import moe.boundless.feature.series.comments.CommentsEvent
import moe.boundless.feature.series.comments.CommentsRequest
import moe.boundless.feature.series.comments.CommentsViewModel
import moe.boundless.ui.app.community.CommentsOptions
import moe.boundless.ui.app.community.CommentsScreen
import org.koin.core.parameter.parametersOf

/** The comments page (Route.Comments): the room of a title, opened from a chapter so "This chapter" is on offer. */
@Composable
internal fun CommentsScreen(route: Route.Comments) {
    val request =
        remember(route) { CommentsRequest(SeriesRef(route.sourceId, route.mangaId), route.chapterId.takeIf { it.isNotBlank() }) }
    CommentsPage(request)
}

/** The comments of the thread a shared link names (Route.ThreadComments), read by its id alone; the bar names the title. */
@Composable
internal fun ThreadCommentsScreen(route: Route.ThreadComments) {
    val request = remember(route) { CommentsRequest(series = null, threadId = route.threadId) }
    CommentsPage(request)
}

/** The comments of the title of [request]: connects the holder to the Mint comments every platform shares. */
@Composable
private fun CommentsPage(request: CommentsRequest) {
    val holder = rememberTitleHolder<CommentsViewModel>(key = "comments:$request", parameters = { parametersOf(request) })
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: CommentsEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val clipboard = LocalClipboardWriter.current
    val options =
        remember(clipboard, navigator) {
            CommentsOptions(
                ago = { relativeTime(it) },
                onCopy = { clipboard.write(it) },
                onSignIn = { navigator.push(Route.Profile) },
            )
        }
    MintPushed { padding, animate ->
        CommentsScreen(state, send, onBack = { navigator.pop() }, options = options, contentPadding = padding, animate = animate)
    }
}
