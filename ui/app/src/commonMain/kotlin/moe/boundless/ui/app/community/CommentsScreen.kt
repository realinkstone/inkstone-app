package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.series.comments.AttachedGif
import moe.boundless.feature.series.comments.CommentFilter
import moe.boundless.feature.series.comments.CommentReactionPalette
import moe.boundless.feature.series.comments.CommentRedaction
import moe.boundless.feature.series.comments.CommentRow
import moe.boundless.feature.series.comments.CommentView
import moe.boundless.feature.series.comments.CommentsEvent
import moe.boundless.feature.series.comments.CommentsPhase
import moe.boundless.feature.series.comments.CommentsUiState
import moe.boundless.feature.series.comments.GifPickerPhase
import moe.boundless.feature.series.comments.GifPickerState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.cm_cm_about
import moe.boundless.ui.app.resources.cm_cm_block
import moe.boundless.ui.app.resources.cm_cm_blocked
import moe.boundless.ui.app.resources.cm_cm_cancel
import moe.boundless.ui.app.resources.cm_cm_comment
import moe.boundless.ui.app.resources.cm_cm_copy
import moe.boundless.ui.app.resources.cm_cm_count
import moe.boundless.ui.app.resources.cm_cm_delete
import moe.boundless.ui.app.resources.cm_cm_delete_body
import moe.boundless.ui.app.resources.cm_cm_delete_title
import moe.boundless.ui.app.resources.cm_cm_deleted
import moe.boundless.ui.app.resources.cm_cm_deleted_user
import moe.boundless.ui.app.resources.cm_cm_empty_all
import moe.boundless.ui.app.resources.cm_cm_empty_safe
import moe.boundless.ui.app.resources.cm_cm_empty_this
import moe.boundless.ui.app.resources.cm_cm_empty_upto
import moe.boundless.ui.app.resources.cm_cm_filter_all
import moe.boundless.ui.app.resources.cm_cm_filter_safe
import moe.boundless.ui.app.resources.cm_cm_filter_this
import moe.boundless.ui.app.resources.cm_cm_filter_upto
import moe.boundless.ui.app.resources.cm_cm_gif
import moe.boundless.ui.app.resources.cm_cm_gif_attached
import moe.boundless.ui.app.resources.cm_cm_gif_empty
import moe.boundless.ui.app.resources.cm_cm_gif_remove
import moe.boundless.ui.app.resources.cm_cm_gif_search
import moe.boundless.ui.app.resources.cm_cm_gif_title
import moe.boundless.ui.app.resources.cm_cm_held
import moe.boundless.ui.app.resources.cm_cm_hidden
import moe.boundless.ui.app.resources.cm_cm_locked
import moe.boundless.ui.app.resources.cm_cm_more
import moe.boundless.ui.app.resources.cm_cm_more_replies
import moe.boundless.ui.app.resources.cm_cm_nothing
import moe.boundless.ui.app.resources.cm_cm_rate
import moe.boundless.ui.app.resources.cm_cm_react
import moe.boundless.ui.app.resources.cm_cm_removed
import moe.boundless.ui.app.resources.cm_cm_reply
import moe.boundless.ui.app.resources.cm_cm_reply_hint
import moe.boundless.ui.app.resources.cm_cm_replying
import moe.boundless.ui.app.resources.cm_cm_report
import moe.boundless.ui.app.resources.cm_cm_report_hint
import moe.boundless.ui.app.resources.cm_cm_report_title
import moe.boundless.ui.app.resources.cm_cm_retry
import moe.boundless.ui.app.resources.cm_cm_reveal
import moe.boundless.ui.app.resources.cm_cm_send
import moe.boundless.ui.app.resources.cm_cm_sending
import moe.boundless.ui.app.resources.cm_cm_show_all
import moe.boundless.ui.app.resources.cm_cm_sign_in
import moe.boundless.ui.app.resources.cm_cm_sign_in_action
import moe.boundless.ui.app.resources.cm_cm_spoiler
import moe.boundless.ui.app.resources.cm_cm_spoiler_off
import moe.boundless.ui.app.resources.cm_cm_spoiler_on
import moe.boundless.ui.app.resources.cm_cm_spoiler_protection
import moe.boundless.ui.app.resources.cm_cm_start
import moe.boundless.ui.app.resources.cm_cm_start_body
import moe.boundless.ui.app.resources.cm_cm_title
import moe.boundless.ui.app.resources.cm_cm_verified
import moe.boundless.ui.app.resources.cm_cm_write_hint
import moe.boundless.ui.app.resources.library_pull_refresh
import moe.boundless.ui.app.resources.library_release_refresh
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.PullToRefresh
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What the platform words and does for the comments page. */
public class CommentsOptions(
    /** How long ago a comment was posted, as a short phrase. */
    public val ago: (epochMillis: Long) -> String,
    /** Copies a comment to the clipboard. */
    public val onCopy: (String) -> Unit,
    /** Opens where the reader signs in; null hides the shortcut. */
    public val onSignIn: (() -> Unit)? = null,
)

private val ColumnWidth = 720.dp
private const val REPLY_INDENT = 28
private const val MAX_STARS = 5
private const val GIF_COLUMNS = 2

/** Test tags of the comments page, shared by every platform's tests. */
public object CommentsTags {
    public const val SCREEN: String = "comments_screen"
    public const val LIST: String = "comments_list"
    public const val LOADING: String = "comments_loading"
    public const val EMPTY: String = "comments_empty"
    public const val FILTERS: String = "comments_filters"
    public const val SPOILER_SWITCH: String = "comments_spoiler_switch"
    public const val COMPOSER: String = "comments_composer"
    public const val COMPOSER_FIELD: String = "comments_composer_field"
    public const val SEND: String = "comments_send"
    public const val CANCEL_REPLY: String = "comments_cancel_reply"
    public const val GIF_BUTTON: String = "comments_gif_button"
    public const val GIF_SHEET: String = "comments_gif_sheet"
    public const val GIF_SEARCH: String = "comments_gif_search"
    public const val GIF_RETRY: String = "comments_gif_retry"
    public const val SIGN_IN_NOTE: String = "comments_sign_in_note"
    public const val SIGN_IN: String = "comments_sign_in"
    public const val SHOW_ALL: String = "comments_show_all"

    public fun comment(id: String): String = "comment_$id"

    public fun moreReplies(parentId: String): String = "comments_more_$parentId"

    public fun reply(id: String): String = "comments_reply_$id"

    public fun upvote(id: String): String = "comments_up_$id"

    public fun downvote(id: String): String = "comments_down_$id"

    public fun menu(id: String): String = "comments_menu_$id"

    public fun reaction(
        id: String,
        emoji: String,
    ): String = "comments_react_${id}_$emoji"

    public fun gifTile(id: String): String = "comments_gif_tile_$id"
}

/**
 * The comments of a title in Mint: the filters, spoiler protection, the count, a composer for a signed in reader and the thread with
 * its replies, votes and reactions. [contentPadding] carries the insets of the host. A pull from the top asks again.
 */
@Composable
public fun CommentsScreen(
    state: CommentsUiState,
    onEvent: (CommentsEvent) -> Unit,
    onBack: () -> Unit,
    options: CommentsOptions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var replyingTo by remember { mutableStateOf<CommentView?>(null) }
    val direction = LocalLayoutDirection.current
    val title = stringResource(Res.string.cm_cm_title)
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(CommentsTags.SCREEN)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back))
            when (val phase = state.phase) {
                CommentsPhase.Loading -> {
                    Box(Modifier.fillMaxSize().testTag(CommentsTags.LOADING), contentAlignment = Alignment.Center) {
                        MintSpinner(size = 28.dp)
                    }
                }

                is CommentsPhase.Failed -> {
                    Column(Modifier.column().padding(top = 24.dp)) {
                        QuietNote(phase.error.message, null)
                        MintButton(stringResource(Res.string.cm_cm_retry), { onEvent(CommentsEvent.Retry) })
                    }
                }

                CommentsPhase.Ready -> {
                    PullToRefresh(
                        refreshing = state.isRefreshing,
                        onRefresh = { onEvent(CommentsEvent.Refresh) },
                        enabled = true,
                        animate = animate,
                        pullWords = stringResource(Res.string.library_pull_refresh),
                        releaseWords = stringResource(Res.string.library_release_refresh),
                    ) {
                        CommentThread(state, onEvent, options, title, replyingTo, { replyingTo = it }, contentPadding, animate)
                    }
                }
            }
        }
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(CommentsEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = message?.isError == true,
        )
    }
    state.gifPicker?.let { GifPicker(it, onEvent, animate) }
}

private fun Modifier.column(): Modifier = widthIn(max = ColumnWidth).fillMaxWidth().padding(horizontal = MintMetrics.Gutter)

@Composable
private fun CommentThread(
    state: CommentsUiState,
    onEvent: (CommentsEvent) -> Unit,
    options: CommentsOptions,
    title: String,
    replyingTo: CommentView?,
    onReply: (CommentView?) -> Unit,
    contentPadding: PaddingValues,
    animate: Boolean,
) {
    LazyColumn(Modifier.fillMaxSize().testTag(CommentsTags.LIST), horizontalAlignment = Alignment.CenterHorizontally) {
        item(key = "head") {
            Column(Modifier.column()) {
                FittedHeadline(title, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), largest = 56.sp, animate = animate)
                if (state.title.isNotBlank()) {
                    BasicText(
                        state.title,
                        Modifier.padding(bottom = 8.dp),
                        style = mintNote(LocalMintFonts.current),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Filters(state, onEvent)
                MintToggleRow(
                    stringResource(Res.string.cm_cm_spoiler_protection),
                    state.spoilerProtection,
                    { onEvent(CommentsEvent.SetSpoilerProtection(it)) },
                    Modifier.testTag(CommentsTags.SPOILER_SWITCH),
                    note =
                        stringResource(
                            if (state.spoilerProtection) Res.string.cm_cm_spoiler_on else Res.string.cm_cm_spoiler_off,
                        ),
                )
                MonoLabel(pluralStringResource(Res.plurals.cm_cm_count, state.shownCount, state.shownCount))
                if (state.hiddenCount > 0) MonoLabel(stringResource(Res.string.cm_cm_hidden, state.hiddenCount))
                if (state.locked) MonoLabel(stringResource(Res.string.cm_cm_locked), color = LocalMintAccent.current)
            }
        }
        item(key = "composer") {
            Column(Modifier.column().padding(top = 12.dp)) {
                if (!state.signedIn) {
                    BasicText(
                        stringResource(Res.string.cm_cm_sign_in),
                        Modifier.testTag(CommentsTags.SIGN_IN_NOTE),
                        style = mintNote(LocalMintFonts.current),
                    )
                    options.onSignIn?.let { signIn ->
                        MintTextAction(
                            stringResource(Res.string.cm_cm_sign_in_action),
                            signIn,
                            Modifier.testTag(CommentsTags.SIGN_IN),
                        )
                    }
                } else if (!state.locked) {
                    Composer(state, onEvent, replyingTo, { onReply(null) })
                }
            }
        }
        if (state.rows.isEmpty()) item(key = "empty") { Empty(state, onEvent, Modifier.column()) }
        threadRows(state, onEvent, options) { onReply(it) }
        item(key = "foot") { Box(Modifier.padding(bottom = contentPadding.calculateBottomPadding() + 64.dp)) }
    }
}

@Composable
private fun Filters(
    state: CommentsUiState,
    onEvent: (CommentsEvent) -> Unit,
) {
    if (state.filters.size < 2) return
    val labels = state.filters.associateWith { filterLabel(it, state.progress) }
    MonoTabs(
        state.filters,
        state.filter,
        { labels.getValue(it) },
        { onEvent(CommentsEvent.SelectFilter(it)) },
        Modifier.testTag(CommentsTags.FILTERS),
        scrollable = true,
    )
}

@Composable
private fun filterLabel(
    filter: CommentFilter,
    progress: String?,
): String =
    when (filter) {
        CommentFilter.ThisChapter -> {
            stringResource(Res.string.cm_cm_filter_this)
        }

        CommentFilter.UpToProgress -> {
            if (progress != null) {
                stringResource(Res.string.cm_cm_filter_upto, progress)
            } else {
                stringResource(Res.string.cm_cm_filter_safe)
            }
        }

        CommentFilter.All -> {
            stringResource(Res.string.cm_cm_filter_all)
        }
    }

@Composable
private fun Empty(
    state: CommentsUiState,
    onEvent: (CommentsEvent) -> Unit,
    modifier: Modifier,
) {
    val filtered = state.hiddenCount > 0
    Column(modifier.testTag(CommentsTags.EMPTY)) {
        if (filtered) {
            val body =
                when (state.filter) {
                    CommentFilter.ThisChapter -> {
                        stringResource(Res.string.cm_cm_empty_this)
                    }

                    CommentFilter.UpToProgress -> {
                        state.progress?.let { stringResource(Res.string.cm_cm_empty_upto, it) }
                            ?: stringResource(Res.string.cm_cm_empty_safe)
                    }

                    CommentFilter.All -> {
                        stringResource(Res.string.cm_cm_empty_all)
                    }
                }
            QuietNote(stringResource(Res.string.cm_cm_nothing), body)
            MintTextAction(
                stringResource(Res.string.cm_cm_show_all),
                { onEvent(CommentsEvent.SelectFilter(CommentFilter.All)) },
                Modifier.testTag(CommentsTags.SHOW_ALL),
            )
        } else {
            QuietNote(stringResource(Res.string.cm_cm_start), stringResource(Res.string.cm_cm_start_body, state.title))
        }
    }
}

private fun LazyListScope.threadRows(
    state: CommentsUiState,
    onEvent: (CommentsEvent) -> Unit,
    options: CommentsOptions,
    onReply: (CommentView) -> Unit,
) {
    items(state.rows.size, key = { state.rows[it].key }) { index ->
        when (val row = state.rows[index]) {
            is CommentRow.Item -> {
                CommentItem(row.comment, state.signedIn, onEvent, options, onReply)
            }

            is CommentRow.MoreReplies -> {
                MintTextAction(
                    pluralStringResource(Res.plurals.cm_cm_more_replies, row.hidden, row.hidden),
                    { onEvent(CommentsEvent.ExpandReplies(row.parentId)) },
                    Modifier.column().padding(start = REPLY_INDENT.dp).testTag(CommentsTags.moreReplies(row.parentId)),
                )
            }
        }
    }
}

@Composable
private fun CommentItem(
    comment: CommentView,
    signedIn: Boolean,
    onEvent: (CommentsEvent) -> Unit,
    options: CommentsOptions,
    onReply: (CommentView) -> Unit,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.column().testTag(CommentsTags.comment(comment.id))) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().padding(start = if (comment.isReply) REPLY_INDENT.dp else 0.dp, top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundAvatar(comment.authorAvatarUrl, comment.authorName.orEmpty(), 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        comment.authorName ?: stringResource(Res.string.cm_cm_deleted_user),
                        Modifier.weight(1f, fill = false),
                        style = MintType.title(fonts).copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (comment.authorVerified) MonoLabel(stringResource(Res.string.cm_cm_verified), color = LocalMintAccent.current)
                    comment.authorRole?.let { MonoLabel(it, color = LocalMintAccent.current) }
                    comment.chapterLabel?.let { MonoLabel(it, color = LocalMintAccent.current) }
                }
                MonoLabel(options.ago(comment.postedAtMillis))
                Body(comment) { onEvent(CommentsEvent.Reveal(comment.id)) }
                if (comment.rating != null || comment.markedSpoiler) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        comment.rating?.let { MonoLabel("★".repeat(it.coerceIn(0, MAX_STARS)), color = LocalMintAccent.current) }
                        if (comment.markedSpoiler) MonoLabel(stringResource(Res.string.cm_cm_spoiler), color = LocalMintAccent.current)
                    }
                }
                if (comment.redaction == null) Actions(comment, signedIn, onEvent, options, onReply)
            }
        }
    }
}

@Composable
private fun Body(
    comment: CommentView,
    onReveal: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val redaction = comment.redaction
    val from = comment.blurredFrom
    val text = comment.body.orEmpty()
    when {
        redaction != null -> {
            BasicText(
                stringResource(
                    when (redaction) {
                        CommentRedaction.Deleted -> Res.string.cm_cm_deleted
                        CommentRedaction.Removed -> Res.string.cm_cm_removed
                        CommentRedaction.Held -> Res.string.cm_cm_held
                        CommentRedaction.Blocked -> Res.string.cm_cm_blocked
                    },
                ),
                style = mintNote(fonts),
            )
        }

        from != null -> {
            val reveal = stringResource(Res.string.cm_cm_reveal, from)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = onReveal)) {
                BasicText(text, Modifier.blur(10.dp).padding(vertical = 4.dp), style = MintType.body(fonts))
                BasicText(
                    reveal,
                    Modifier.align(Alignment.Center).padding(8.dp),
                    style = MintType.label(fonts).copy(color = MintColors.Bone),
                )
            }
        }

        comment.jumboEmoji -> {
            BasicText(text.trim(), style = MintType.body(fonts).copy(fontSize = 44.sp, lineHeight = 52.sp))
        }

        else -> {
            val picture = comment.gifUrl
            if (!(picture != null && comment.bodyIsImageLink)) BasicText(text, style = MintType.body(fonts))
            if (picture != null) Picture(picture)
        }
    }
}

@Composable
private fun Picture(url: String) {
    val cover = LocalCover.current
    Box(
        Modifier
            .widthIn(max = 320.dp)
            .heightIn(max = 260.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MintColors.Surface),
    ) {
        cover(ImageRef(url), false, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
    }
}

/** Votes, the reactions with their counts, a way to add more, Reply and the menu. */
@Composable
private fun Actions(
    comment: CommentView,
    signedIn: Boolean,
    onEvent: (CommentsEvent) -> Unit,
    options: CommentsOptions,
    onReply: (CommentView) -> Unit,
) {
    val accent = LocalMintAccent.current
    var picking by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf<String?>(null) }
    val vote = comment.viewerVote ?: 0
    Column {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MintTextAction(
                "↑",
                { onEvent(CommentsEvent.Vote(comment.id, 1)) },
                Modifier.testTag(CommentsTags.upvote(comment.id)),
                tone = if (vote == 1) MintTone.Accent else MintTone.Dim,
                enabled = signedIn,
            )
            MonoLabel("${comment.score}", color = if (vote != 0) accent else MintColors.Dim)
            MintTextAction(
                "↓",
                { onEvent(CommentsEvent.Vote(comment.id, -1)) },
                Modifier.testTag(CommentsTags.downvote(comment.id)),
                tone = if (vote == -1) MintTone.Accent else MintTone.Dim,
                enabled = signedIn,
            )
            comment.reactions.forEach { reaction ->
                val shape = RoundedCornerShape(50)
                BasicText(
                    "${reaction.emoji} ${reaction.count}",
                    Modifier
                        .padding(horizontal = 3.dp)
                        .clip(shape)
                        .border(MintMetrics.Hairline, if (reaction.reacted) accent else MintColors.Line, shape)
                        .testTag(CommentsTags.reaction(comment.id, reaction.emoji))
                        .clickable(enabled = signedIn, role = Role.Button) { onEvent(CommentsEvent.React(comment.id, reaction.emoji)) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MintType.label(LocalMintFonts.current).copy(color = MintColors.Bone),
                )
            }
            if (signedIn) {
                MintTextAction(stringResource(Res.string.cm_cm_react), { picking = !picking }, tone = MintTone.Dim)
                MintTextAction(
                    stringResource(Res.string.cm_cm_reply),
                    { onReply(comment) },
                    Modifier.testTag(CommentsTags.reply(comment.id)),
                )
                MintTextAction(
                    stringResource(Res.string.cm_cm_more),
                    { menu = true },
                    Modifier.testTag(CommentsTags.menu(comment.id)),
                    tone = MintTone.Dim,
                )
            }
        }
        if (picking) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                CommentReactionPalette.all.forEach { emoji ->
                    BasicText(
                        emoji,
                        Modifier
                            .size(40.dp)
                            .clickable(role = Role.Button) {
                                picking = false
                                onEvent(CommentsEvent.React(comment.id, emoji))
                            }.padding(6.dp),
                        style = MintType.body(LocalMintFonts.current).copy(fontSize = 22.sp),
                    )
                }
            }
        }
    }
    if (menu) {
        MintSheet({ menu = false }, title = stringResource(Res.string.cm_cm_comment)) {
            comment.body?.let { body ->
                MintActionRow(
                    stringResource(Res.string.cm_cm_copy),
                    {
                        menu = false
                        options.onCopy(body)
                    },
                )
            }
            if (comment.isOwn) {
                MintActionRow(
                    stringResource(Res.string.cm_cm_delete),
                    {
                        menu = false
                        deleting = true
                    },
                )
            } else {
                MintActionRow(
                    stringResource(Res.string.cm_cm_report),
                    {
                        menu = false
                        reporting = ""
                    },
                )
                comment.authorId?.let { author ->
                    MintActionRow(
                        stringResource(Res.string.cm_cm_block, comment.authorName.orEmpty()),
                        {
                            menu = false
                            onEvent(CommentsEvent.SetBlocked(author, true))
                        },
                    )
                }
            }
        }
    }
    if (deleting) {
        MintDialog(
            stringResource(Res.string.cm_cm_delete_title),
            { deleting = false },
            message = stringResource(Res.string.cm_cm_delete_body),
        ) {
            MintTextAction(stringResource(Res.string.cm_cm_cancel), { deleting = false }, tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.cm_cm_delete),
                {
                    deleting = false
                    onEvent(CommentsEvent.Delete(comment.id))
                },
                tone = MintTone.Error,
            )
        }
    }
    reporting?.let { reason ->
        MintDialog(
            stringResource(Res.string.cm_cm_report_title),
            { reporting = null },
            content = { MintTextField(reason, { reporting = it }, placeholder = stringResource(Res.string.cm_cm_report_hint)) },
        ) {
            MintTextAction(stringResource(Res.string.cm_cm_cancel), { reporting = null }, tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.cm_cm_report),
                {
                    onEvent(CommentsEvent.Report(comment.id, reason))
                    reporting = null
                },
            )
        }
    }
}

/** Where a signed in reader writes: a field, a spoiler mark, a GIF, the chapter and, on a new top level comment, a rating. */
@Composable
private fun Composer(
    state: CommentsUiState,
    onEvent: (CommentsEvent) -> Unit,
    replyingTo: CommentView?,
    onCancelReply: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var spoiler by remember { mutableStateOf(false) }
    var aboutChapter by remember { mutableStateOf(false) }
    var rating by remember { mutableStateOf(0) }
    val reply = replyingTo != null
    Column(Modifier.testTag(CommentsTags.COMPOSER), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (replyingTo != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel(
                    stringResource(Res.string.cm_cm_replying, replyingTo.authorName ?: stringResource(Res.string.cm_cm_deleted_user)),
                    Modifier.weight(1f),
                    color = LocalMintAccent.current,
                )
                MintTextAction(
                    stringResource(Res.string.cm_cm_cancel),
                    onCancelReply,
                    Modifier.testTag(CommentsTags.CANCEL_REPLY),
                    tone = MintTone.Dim,
                )
            }
        }
        MintTextField(
            text,
            { text = it },
            placeholder = stringResource(if (reply) Res.string.cm_cm_reply_hint else Res.string.cm_cm_write_hint),
            singleLine = false,
            fieldModifier = Modifier.testTag(CommentsTags.COMPOSER_FIELD),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MintTextAction(
                stringResource(Res.string.cm_cm_spoiler),
                { spoiler = !spoiler },
                tone = if (spoiler) MintTone.Accent else MintTone.Dim,
                dot = spoiler,
            )
            if (state.canAttachGif) {
                MintTextAction(
                    stringResource(Res.string.cm_cm_gif),
                    { onEvent(CommentsEvent.OpenGifPicker) },
                    Modifier.testTag(CommentsTags.GIF_BUTTON),
                    tone = if (state.attachedGif != null) MintTone.Accent else MintTone.Dim,
                    dot = state.attachedGif != null,
                )
            }
            state.openChapter?.let { chapter ->
                MintTextAction(
                    stringResource(Res.string.cm_cm_about, chapter),
                    { aboutChapter = !aboutChapter },
                    tone = if (aboutChapter) MintTone.Accent else MintTone.Dim,
                    dot = aboutChapter,
                )
            }
        }
        state.attachedGif?.let { AttachedGifRow(it) { onEvent(CommentsEvent.RemoveGif) } }
        if (!reply && !aboutChapter) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel(stringResource(Res.string.cm_cm_rate), Modifier.padding(end = 8.dp))
                for (star in 1..MAX_STARS) {
                    MintTextAction(
                        if (star <= rating) "★" else "☆",
                        { rating = if (rating == star) 0 else star },
                        tone = if (star <= rating) MintTone.Accent else MintTone.Dim,
                    )
                }
            }
        }
        val canSend = !(text.isBlank() && state.attachedGif == null) && !state.isPosting
        MintButton(
            stringResource(if (state.isPosting) Res.string.cm_cm_sending else Res.string.cm_cm_send),
            {
                if (canSend) {
                    onEvent(
                        CommentsEvent.Post(
                            body = text,
                            parentId = replyingTo?.id,
                            isSpoiler = spoiler,
                            aboutChapter = aboutChapter,
                            rating = if (rating > 0 && !reply && !aboutChapter) rating else null,
                        ),
                    )
                }
                text = ""
                spoiler = false
                rating = 0
                if (reply) onCancelReply()
            },
            Modifier.testTag(CommentsTags.SEND).alpha(if (canSend) 1f else 0.4f),
        )
    }
}

@Composable
private fun AttachedGifRow(
    gif: AttachedGif,
    onRemove: () -> Unit,
) {
    val cover = LocalCover.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(4.dp))) { cover(ImageRef(gif.previewUrl), false, Modifier.fillMaxSize()) }
        MonoLabel(stringResource(Res.string.cm_cm_gif_attached), Modifier.weight(1f))
        MintTextAction(stringResource(Res.string.cm_cm_gif_remove), onRemove, tone = MintTone.Dim)
    }
}

/** The GIF picker: a search field and a grid of stills; a tap chooses one and the sheet closes. */
@Composable
private fun GifPicker(
    picker: GifPickerState,
    onEvent: (CommentsEvent) -> Unit,
    animate: Boolean,
) {
    val cover = LocalCover.current
    var query by remember { mutableStateOf(picker.query) }
    MintSheet({ onEvent(CommentsEvent.CloseGifPicker) }, title = stringResource(Res.string.cm_cm_gif_title), animate = animate) {
        Column(Modifier.testTag(CommentsTags.GIF_SHEET)) {
            MintTextField(
                query,
                {
                    query = it
                    onEvent(CommentsEvent.SearchGifs(it))
                },
                Modifier.padding(top = 6.dp),
                placeholder = stringResource(Res.string.cm_cm_gif_search),
                fieldModifier = Modifier.testTag(CommentsTags.GIF_SEARCH),
            )
            when (val phase = picker.phase) {
                GifPickerPhase.Loading -> {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
                }

                is GifPickerPhase.Failed -> {
                    QuietNote(phase.message, null)
                    MintTextAction(
                        stringResource(Res.string.cm_cm_retry),
                        { onEvent(CommentsEvent.RetryGifs) },
                        Modifier.testTag(CommentsTags.GIF_RETRY),
                    )
                }

                GifPickerPhase.Ready -> {
                    if (picker.tiles.isEmpty()) {
                        QuietNote(stringResource(Res.string.cm_cm_gif_empty), null)
                    } else {
                        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            picker.tiles.chunked(GIF_COLUMNS).forEach { line ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    line.forEach { tile ->
                                        val ratio = if (tile.previewHeight > 0) tile.previewWidth.toFloat() / tile.previewHeight else 1f
                                        Box(
                                            Modifier
                                                .weight(1f)
                                                .aspectRatio(ratio.coerceIn(0.5f, 2f))
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MintColors.Raised)
                                                .clickable(role = Role.Button) { onEvent(CommentsEvent.AttachGif(tile.id)) }
                                                .testTag(CommentsTags.gifTile(tile.id)),
                                        ) {
                                            cover(ImageRef(tile.previewUrl), false, Modifier.fillMaxSize())
                                        }
                                    }
                                    repeat(GIF_COLUMNS - line.size) { Box(Modifier.weight(1f)) }
                                }
                            }
                            if (picker.hasMore) {
                                LaunchedEffect(picker.tiles.size) { if (!picker.isLoadingMore) onEvent(CommentsEvent.LoadMoreGifs) }
                                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                            }
                        }
                    }
                }
            }
        }
    }
}
