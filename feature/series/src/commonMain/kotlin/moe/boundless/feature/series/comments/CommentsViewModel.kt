package moe.boundless.feature.series.comments

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.comments.ChapterNumbers
import moe.boundless.data.comments.Comment
import moe.boundless.data.comments.CommentBodies
import moe.boundless.data.comments.CommentDraft
import moe.boundless.data.comments.CommentTarget
import moe.boundless.data.comments.CommentsRepository
import moe.boundless.data.comments.SpoilerRules
import moe.boundless.data.comments.ThreadItem
import moe.boundless.data.comments.VisibilityMode
import moe.boundless.data.comments.buildThreadItems
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadState
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository

private const val MAX_RATING = 5
private const val MAX_REASON = 500

// How long after the last keystroke the picker searches.
private const val GIF_DEBOUNCE_MILLIS = 350L

/**
 * State holder of the comments of one title: the thread behind the series, its comments filtered by chapter and by how far the
 * reader has read, and the spoilers hidden until they ask. Signed out it only reads; signed in the reader can post, vote, react,
 * delete their own comments, report and block, each through the account's access token. Every change runs on one lane, one step at
 * a time, and the state is built on the lane and set on the main dispatcher, as the other holders do.
 */
public class CommentsViewModel internal constructor(
    private val request: CommentsRequest,
    private val runtime: SourceRuntime,
    private val installed: InstalledSourceRepository,
    private val comments: CommentsRepository,
    private val readMarks: ReadMarks,
    private val dispatchers: DispatcherProvider,
    private val accounts: AccountRepository? = null,
) : ScreenViewModel<CommentsUiState, CommentsEvent>() {
    private val mutableState = MutableStateFlow(CommentsUiState())
    override val state: StateFlow<CommentsUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)

    // Everything below belongs to the lane.
    private var phase: CommentsPhase = CommentsPhase.Loading
    private var title = ""
    private var locked = false
    private var thread: List<Comment> = emptyList()
    private var chapterNumbers: Map<String, Double> = emptyMap()
    private var read = ReadState.None
    private var filter = VisibilityMode.All
    private var protection = true
    private var refreshing = false
    private var generation = 0
    private val revealed = HashSet<String>()
    private val expanded = HashSet<String>()
    private var roomId: String? = null
    private var viewerId: String? = null
    private var signedIn = false
    private var posting = false
    private var canAnimate = false
    private var attached: AttachedGif? = null
    private var gifOpen = false
    private var gifQuery = ""
    private var gifTiles: List<GifTile> = emptyList()
    private var gifPhase: GifPickerPhase = GifPickerPhase.Loading
    private var gifNext: String? = null
    private var gifLoadingMore = false
    private var gifGeneration = 0
    private var gifJob: Job? = null
    private var message: UserMessage? = null
    private val ids = IdSequence()

    init {
        viewModelScope.launch(lane) { load() }
        if (accounts != null) {
            // A sign in or a sign out changes what the room shows (how the reader voted, whom they blocked), so it reads again.
            viewModelScope.launch(lane) {
                var first = true
                accounts.state.collect { account ->
                    viewerId = (account as? AccountState.SignedIn)?.session?.userId
                    canAnimate = (account as? AccountState.SignedIn)?.profile?.canAnimate == true
                    val now = account is AccountState.SignedIn
                    val changed = now != signedIn
                    signedIn = now
                    if (changed && !first) load() else publish()
                    first = false
                }
            }
        }
        request.series?.let { series ->
            viewModelScope.launch(lane) {
                readMarks.observe(series).collect { next ->
                    read = next
                    publish()
                }
            }
        }
    }

    override fun onEvent(event: CommentsEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    private suspend fun handle(event: CommentsEvent) {
        when (event) {
            CommentsEvent.Retry -> {
                phase = CommentsPhase.Loading
                publish()
                load()
            }

            CommentsEvent.Refresh -> {
                refreshing = true
                publish()
                load()
            }

            is CommentsEvent.SelectFilter -> {
                filter = event.filter.toMode()
                publish()
            }

            is CommentsEvent.SetSpoilerProtection -> {
                protection = event.enabled
                publish()
            }

            is CommentsEvent.Reveal -> {
                revealed += event.commentId
                publish()
            }

            is CommentsEvent.ExpandReplies -> {
                expanded += event.parentId
                publish()
            }

            is CommentsEvent.Post -> {
                post(event)
            }

            CommentsEvent.OpenGifPicker -> {
                openGifPicker()
            }

            CommentsEvent.CloseGifPicker -> {
                gifJob?.cancel()
                gifGeneration += 1
                gifOpen = false
                publish()
            }

            is CommentsEvent.SearchGifs -> {
                searchGifs(event.query)
            }

            CommentsEvent.LoadMoreGifs -> {
                if (gifOpen && gifNext != null && !gifLoadingMore && gifPhase == GifPickerPhase.Ready) {
                    gifLoadingMore = true
                    publish()
                    fetchGifs(reset = false)
                }
            }

            CommentsEvent.RetryGifs -> {
                if (gifOpen) startGifSearch(delayMillis = 0)
            }

            is CommentsEvent.AttachGif -> {
                gifTiles.firstOrNull { it.id == event.id }?.let { attached = AttachedGif(it.url, it.previewUrl, it.title) }
                gifJob?.cancel()
                gifGeneration += 1
                gifOpen = false
                publish()
            }

            CommentsEvent.RemoveGif -> {
                attached = null
                publish()
            }

            is CommentsEvent.Vote -> {
                vote(event.commentId, event.value)
            }

            is CommentsEvent.React -> {
                react(event.commentId, event.emoji)
            }

            is CommentsEvent.Delete -> {
                delete(event.commentId)
            }

            is CommentsEvent.Report -> {
                report(event.commentId, event.reason)
            }

            is CommentsEvent.SetBlocked -> {
                setBlocked(event.userId, event.blocked)
            }

            is CommentsEvent.MessageShown -> {
                if (message?.id == event.id) {
                    message = null
                    publish()
                }
            }
        }
    }

    private suspend fun load() {
        val asked = ++generation
        val outcome = fetch()
        if (asked != generation) return
        refreshing = false
        when (outcome) {
            is Outcome.Failure -> {
                // A refresh that fails over comments already shown keeps them, and says nothing the reader cannot retry by pulling again.
                if (phase !is CommentsPhase.Ready) phase = CommentsPhase.Failed(outcome.error.toScreenError())
            }

            is Outcome.Success -> {
                thread = outcome.value
                phase = CommentsPhase.Ready
            }
        }
        publish()
    }

    private suspend fun fetch(): Outcome<List<Comment>> {
        val series = request.series ?: return fetchLinked(request.threadId.orEmpty())
        val client =
            when (val found = runtime.clientFor(series.sourceId)) {
                is Outcome.Failure -> return found
                is Outcome.Success -> found.value
            }
        val details =
            when (val found = client.details(series.mangaId)) {
                is Outcome.Failure -> return found
                is Outcome.Success -> found.value
            }
        // The numbers of the chapters tell how far the reader has read and which chapter the comments were opened from. A source that
        // cannot list them leaves the progress at nothing, and the thread still reads.
        chapterNumbers = (client.chapters(series.mangaId) as? Outcome.Success)?.value?.associate { it.id to it.number }.orEmpty()
        title = details.title
        val medium =
            installed.installed
                .first()
                .firstOrNull { it.id == series.sourceId }
                ?.medium
        val target =
            CommentTarget(
                sourceId = series.sourceId,
                mangaId = series.mangaId,
                title = details.title,
                medium = if (medium == SourceMedium.Novel) "novel" else "manga",
                coverUrl = details.image?.takeIf { it.isNotBlank() },
            )
        val room =
            when (val found = comments.thread(target)) {
                is Outcome.Failure -> return found
                is Outcome.Success -> found.value
            }
        locked = room.locked
        roomId = room.id
        return comments.comments(room.id, accounts?.accessToken())
    }

    // A thread a link named: its preview gives the title and the id it goes by now, and the comments are those of that id. With no
    // series there is no progress, so protection blurs every comment tied to a chapter until it is revealed or turned off.
    private suspend fun fetchLinked(threadId: String): Outcome<List<Comment>> {
        val room =
            when (val found = comments.preview(threadId)) {
                is Outcome.Failure -> return found
                is Outcome.Success -> found.value
            }
        title = room.displayTitle
        locked = room.locked
        roomId = room.id
        return comments.comments(room.id, accounts?.accessToken())
    }

    // MARK: writing

    // A write needs a token that works now; without one the reader is told to sign in, and nothing is sent.
    private suspend fun openGifPicker() {
        if (!signedIn || !canAnimate || locked) return
        gifOpen = true
        gifQuery = ""
        startGifSearch(delayMillis = 0)
    }

    private suspend fun searchGifs(query: String) {
        if (!gifOpen) return
        gifQuery = query
        startGifSearch(delayMillis = GIF_DEBOUNCE_MILLIS)
    }

    // Asks for the first page of the current query, a moment later when the reader is still typing. A newer search overrides it.
    private suspend fun startGifSearch(delayMillis: Long) {
        gifJob?.cancel()
        gifGeneration += 1
        gifTiles = emptyList()
        gifNext = null
        gifLoadingMore = false
        gifPhase = GifPickerPhase.Loading
        publish()
        gifJob =
            viewModelScope.launch(lane) {
                // Waited out on the main dispatcher, whose clock a test can move; the lane only does the work after it.
                if (delayMillis > 0) withContext(dispatchers.main) { delay(delayMillis) }
                fetchGifs(reset = true)
            }
    }

    private suspend fun fetchGifs(reset: Boolean) {
        val token = accounts?.accessToken()
        val generation = gifGeneration
        if (token == null) {
            gifPhase = GifPickerPhase.Failed("Sign in to pick a GIF.")
            gifLoadingMore = false
            publish()
            return
        }
        val result = comments.gifs(token, gifQuery, if (reset) null else gifNext)
        // The reader typed again, or closed the picker, while this was on its way.
        if (generation != gifGeneration || !gifOpen) return
        gifLoadingMore = false
        when (result) {
            is Outcome.Failure -> {
                gifPhase = GifPickerPhase.Failed(result.error.message)
            }

            is Outcome.Success -> {
                val fresh = result.value.items.map { GifTile(it.id, it.title, it.previewUrl, it.previewWidth, it.previewHeight, it.url) }
                val known = gifTiles.mapTo(HashSet()) { it.id }
                gifTiles = if (reset) fresh else gifTiles + fresh.filter { it.id !in known }
                gifNext = result.value.next
                gifPhase = GifPickerPhase.Ready
            }
        }
        publish()
    }

    private suspend fun token(whatFor: String): String? {
        val token = accounts?.accessToken()
        if (token == null) say("Sign in to $whatFor.", isError = true)
        return token
    }

    private fun say(
        text: String,
        isError: Boolean,
    ) {
        message = UserMessage(id = ids.next(), text = text, isError = isError)
        publish()
    }

    private fun replace(
        id: String,
        change: (Comment) -> Comment,
    ) {
        thread = thread.map { if (it.id == id) change(it) else it }
    }

    private suspend fun post(event: CommentsEvent.Post) {
        val room = roomId ?: return
        val body = event.body.trim()
        val gif = attached
        if (posting || (body.isEmpty() && gif == null) || locked) return
        val token = token("post a comment") ?: return
        posting = true
        publish()
        val chapter = if (event.aboutChapter) openChapter() else null
        val about = chapter != null
        val draft =
            CommentDraft(
                threadId = room,
                parentId = event.parentId,
                // The server wants some text, so a GIF sent alone carries its own address, which the row shows as the picture only.
                body = body.ifEmpty { gif?.url.orEmpty() },
                gifUrl = gif?.url,
                isSpoiler = event.isSpoiler,
                chapterLabel = chapter?.let(ChapterNumbers::labelOf),
                chapterNumber = chapter,
                // The server only takes a rating on a new top level comment about the whole title.
                rating = event.rating?.takeIf { event.parentId == null && !about && it in 1..MAX_RATING },
            )
        when (val result = comments.post(token, draft)) {
            is Outcome.Failure -> {
                posting = false
                say(result.error.message, isError = true)
            }

            is Outcome.Success -> {
                posting = false
                attached = null
                thread = thread + result.value
                event.parentId?.let { expanded += it }
                publish()
            }
        }
    }

    private suspend fun vote(
        commentId: String,
        value: Int,
    ) {
        val before = thread.firstOrNull { it.id == commentId } ?: return
        val token = token("vote on a comment") ?: return
        val next = if (before.viewerVote == value) null else value
        replace(commentId) { it.copy(viewerVote = next, score = it.score - (it.viewerVote ?: 0) + (next ?: 0)) }
        publish()
        val result = comments.vote(token, commentId, next)
        if (result is Outcome.Failure) {
            replace(commentId) { before }
            say(result.error.message, isError = true)
        }
    }

    private suspend fun react(
        commentId: String,
        emoji: String,
    ) {
        val before = thread.firstOrNull { it.id == commentId } ?: return
        val token = token("react to a comment") ?: return
        val mine = before.reactions.firstOrNull { it.emoji == emoji }?.reacted == true
        when (val result = comments.react(token, commentId, emoji, add = !mine)) {
            is Outcome.Failure -> {
                say(result.error.message, isError = true)
            }

            is Outcome.Success -> {
                replace(commentId) { it.copy(reactions = result.value) }
                publish()
            }
        }
    }

    private suspend fun delete(commentId: String) {
        val before = thread.firstOrNull { it.id == commentId } ?: return
        val token = token("delete a comment") ?: return
        replace(commentId) { it.copy(status = "deleted", body = null) }
        publish()
        val result = comments.delete(token, commentId)
        if (result is Outcome.Failure) {
            replace(commentId) { before }
            say(result.error.message, isError = true)
        }
    }

    private suspend fun report(
        commentId: String,
        reason: String,
    ) {
        val text = reason.trim()
        if (text.isEmpty()) return
        val token = token("report a comment") ?: return
        when (val result = comments.report(token, commentId, text.take(MAX_REASON))) {
            is Outcome.Failure -> say(result.error.message, isError = true)
            is Outcome.Success -> say("Reported. Thanks for flagging it.", isError = false)
        }
    }

    private suspend fun setBlocked(
        userId: String,
        blocked: Boolean,
    ) {
        val token = token(if (blocked) "block someone" else "unblock someone") ?: return
        when (val result = comments.block(token, userId, blocked)) {
            is Outcome.Failure -> say(result.error.message, isError = true)

            // The server decides which comments a block hides, so the room is read again.
            is Outcome.Success -> load()
        }
    }

    private fun openChapter(): Double? = request.openChapterId?.let { chapterNumbers[it] }?.let(ChapterNumbers::normalize)

    // The furthest chapter read: what is marked read, where the reader last stopped, and the chapter these comments came from.
    private fun progress(): Double {
        val marked = read.readChapterIds.mapNotNull { chapterNumbers[it] }
        val stopped =
            read.anchor
                ?.chapterNumber
                ?.let(::listOf)
                .orEmpty()
        val furthest = (marked + stopped + listOfNotNull(openChapter())).mapNotNull(ChapterNumbers::normalize).maxOrNull() ?: 0.0
        return furthest
    }

    private fun publish() {
        val open = openChapter()
        val progress = progress()
        val next =
            when (val shown = phase) {
                CommentsPhase.Loading -> CommentsUiState(phase = shown, title = title, signedIn = signedIn, message = message)
                is CommentsPhase.Failed -> CommentsUiState(phase = shown, title = title, signedIn = signedIn, message = message)
                CommentsPhase.Ready -> ready(open, progress)
            }
        viewModelScope.launch { mutableState.value = next }
    }

    private fun ready(
        open: Double?,
        progress: Double,
    ): CommentsUiState {
        val result = SpoilerRules.compute(thread, filter, progress, open, protection)
        val byId = thread.associateBy { it.id }
        val rows =
            buildThreadItems(result.filter(thread), expandedParents = expanded).map { item ->
                when (item) {
                    is ThreadItem.Row -> CommentRow.Item(view(byId.getValue(item.id), item, result.of(item.id)))
                    is ThreadItem.MoreReplies -> CommentRow.MoreReplies(item.parentId, item.hidden)
                }
            }
        return CommentsUiState(
            phase = CommentsPhase.Ready,
            title = title,
            locked = locked,
            rows = rows,
            filter = result.mode.toFilter(),
            // Progress needs the series, so a thread a link named offers no filter by it.
            filters = if (request.series == null) listOf(CommentFilter.All) else SpoilerRules.availableModes(open).map { it.toFilter() },
            progress = progress.takeIf { !SpoilerRules.hasNoProgress(it) }?.let(ChapterNumbers::format),
            openChapter = open?.let(ChapterNumbers::format),
            spoilerProtection = protection,
            shownCount = result.visibleCount,
            hiddenCount = result.hiddenCount,
            isRefreshing = refreshing,
            signedIn = signedIn,
            isPosting = posting,
            canAttachGif = signedIn && canAnimate,
            attachedGif = attached,
            gifPicker =
                if (gifOpen) {
                    GifPickerState(gifQuery, gifTiles, gifPhase, hasMore = gifNext != null, isLoadingMore = gifLoadingMore)
                } else {
                    null
                },
            message = message,
        )
    }

    private fun view(
        comment: Comment,
        row: ThreadItem.Row,
        visibility: moe.boundless.data.comments.CommentVisibility,
    ): CommentView {
        val text = comment.body.takeIf { comment.redaction() == null }
        val linkedImage = text?.let(CommentBodies::standaloneImageUrl)
        return CommentView(
            id = comment.id,
            isReply = row.isReply,
            hasRepliesBelow = row.hasRepliesBelow,
            isLastVisibleReply = row.isLastVisibleReply,
            authorName = comment.author?.displayName?.takeIf { it.isNotBlank() },
            authorAvatarUrl = comment.author?.avatarUrl?.takeIf { it.isNotBlank() },
            authorVerified = comment.author?.verified == true,
            authorRole = comment.author?.roleLabel,
            body = comment.body.takeIf { comment.redaction() == null },
            redaction = comment.redaction(),
            chapterLabel = comment.chapterNumber?.let(ChapterNumbers::labelOf) ?: comment.chapterLabel,
            postedAtMillis = comment.createdAtMillis,
            score = comment.score,
            reactions = comment.reactions.filter { it.count > 0 }.map { CommentReactionView(it.emoji, it.count, it.reacted) },
            blurredFrom = visibility.blurChapterLabel.takeIf { visibility.blurred && comment.id !in revealed },
            markedSpoiler = comment.isSpoiler,
            rating = comment.rating,
            gifUrl = comment.gifUrl ?: linkedImage,
            authorId = comment.author?.id,
            viewerVote = comment.viewerVote,
            isOwn = viewerId != null && comment.author?.id == viewerId,
            jumboEmoji = text != null && CommentBodies.isJumboEmoji(text),
            bodyIsImageLink = linkedImage != null && (comment.gifUrl == null || comment.gifUrl == linkedImage),
        )
    }

    private fun Comment.redaction(): CommentRedaction? =
        when {
            blockedAuthor -> CommentRedaction.Blocked
            status == "deleted" -> CommentRedaction.Deleted
            status == "removed" -> CommentRedaction.Removed
            status == "held" -> CommentRedaction.Held
            body == null -> CommentRedaction.Removed
            else -> null
        }

    private fun CommentFilter.toMode(): VisibilityMode =
        when (this) {
            CommentFilter.ThisChapter -> VisibilityMode.ThisChapter
            CommentFilter.UpToProgress -> VisibilityMode.UpToProgress
            CommentFilter.All -> VisibilityMode.All
        }

    private fun VisibilityMode.toFilter(): CommentFilter =
        when (this) {
            VisibilityMode.ThisChapter -> CommentFilter.ThisChapter
            VisibilityMode.UpToProgress -> CommentFilter.UpToProgress
            VisibilityMode.All -> CommentFilter.All
        }
}
