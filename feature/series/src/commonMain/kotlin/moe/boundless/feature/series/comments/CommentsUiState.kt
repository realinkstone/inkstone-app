package moe.boundless.feature.series.comments

import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef

/**
 * What the comments of a title are asked for: the series and the chapter the reader opened them from, if any, or the thread
 * [threadId] a shared link names with no [series], since the link does not say which source the title is on.
 */
public data class CommentsRequest(
    val series: SeriesRef?,
    val openChapterId: String? = null,
    val threadId: String? = null,
)

/** Which comments show: those of the open chapter, those up to how far the reader has read, or all. */
public enum class CommentFilter {
    ThisChapter,
    UpToProgress,
    All,
}

/** Why a comment has no text. */
public enum class CommentRedaction {
    Deleted,
    Removed,
    Held,

    /** The reader blocked its author. */
    Blocked,
}

/** One emoji and how many added it. */
public data class CommentReactionView(
    val emoji: String,
    val count: Int,
    /** This reader added it, so tapping it takes it back. */
    val reacted: Boolean = false,
)

/** The emoji the server accepts as reactions, byte for byte (the heart carries U+FE0F). [quick] are the six one tap choices. */
public object CommentReactionPalette {
    public val quick: List<String> = listOf("\uD83D\uDC80", "\uD83E\uDD23", "\u2764\uFE0F", "\uD83D\uDE2D", "\uD83D\uDD25", "\uD83D\uDC40")

    public val all: List<String> =
        quick +
            listOf(
                "\uD83D\uDC4D",
                "\uD83D\uDC4E",
                "\uD83D\uDE2E",
                "\uD83D\uDE21",
                "\uD83E\uDD7A",
                "\uD83D\uDE33",
                "\uD83E\uDD2F",
                "\uD83D\uDE4F",
                "\uD83D\uDCAF",
                "\uD83D\uDC4F",
                "\uD83D\uDE0D",
                "\uD83E\uDD72",
                "\uD83E\uDD21",
                "\u2728",
                "\uD83C\uDF89",
                "\uD83D\uDE24",
                "\uD83D\uDDFF",
                "\uD83E\uDD14",
            )
}

/** One comment as a row draws it. Time is the instant it was posted, for the view to say as "2 hr ago". */
public data class CommentView(
    val id: String,
    val isReply: Boolean,
    val hasRepliesBelow: Boolean,
    val isLastVisibleReply: Boolean,
    /** The author's display name, or null for an author the server did not send. */
    val authorName: String?,
    val authorAvatarUrl: String?,
    val authorVerified: Boolean,
    /** The author's role, such as Moderator, or null. */
    val authorRole: String?,
    /** The text, or null when [redaction] says why there is none. */
    val body: String?,
    val redaction: CommentRedaction?,
    /** The chapter it was posted about, like "Ch. 12", or null for the whole title. */
    val chapterLabel: String?,
    val postedAtMillis: Long,
    val score: Int,
    val reactions: List<CommentReactionView>,
    /** Set while spoiler protection hides the text: the chapter it is from, like "Ch. 12". Tapping reveals it. */
    val blurredFrom: String?,
    val markedSpoiler: Boolean,
    /** A review rating from 1 to 5, only on a top level comment about the whole title. */
    val rating: Int?,
    val gifUrl: String?,
    /** The author's id, or null. What blocking an author names. */
    val authorId: String? = null,
    /** This reader's own vote: 1, -1 or null. */
    val viewerVote: Int? = null,
    /** The reader wrote it, so they may delete it and cannot report or block themselves. */
    val isOwn: Boolean = false,
    /** The text is one to three emoji and nothing else, so the row shows it large. */
    val jumboEmoji: Boolean = false,
    /** The text is only a link to a picture, which [gifUrl] now holds: the row shows the picture and not the link. */
    val bodyIsImageLink: Boolean = false,
)

/** One GIF of the picker's grid: a small still to show, and the animated GIF a comment would carry. */
public data class GifTile(
    val id: String,
    val title: String,
    val previewUrl: String,
    val previewWidth: Int,
    val previewHeight: Int,
    val url: String,
)

/** The GIF the reader chose for the comment they are writing, shown beside the composer with a way to take it off. */
public data class AttachedGif(
    val url: String,
    val previewUrl: String,
    val title: String,
)

/** Where the picker's list stands. */
public sealed interface GifPickerPhase {
    public data object Loading : GifPickerPhase

    public data object Ready : GifPickerPhase

    /** Nothing came, or the server said no (an account that may not animate). [message] is safe to show. */
    public data class Failed(
        val message: String,
    ) : GifPickerPhase
}

/** The GIF picker while it is open: the search, what it found, and whether there is more to load as the grid scrolls. */
public data class GifPickerState(
    val query: String = "",
    val tiles: List<GifTile> = emptyList(),
    val phase: GifPickerPhase = GifPickerPhase.Loading,
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
)

/** One row of the thread: a comment, or "show N more replies" under a root. */
public sealed interface CommentRow {
    /** The stable key of the lazy list. */
    public val key: String

    public data class Item(
        val comment: CommentView,
    ) : CommentRow {
        override val key: String get() = comment.id
    }

    public data class MoreReplies(
        val parentId: String,
        val hidden: Int,
    ) : CommentRow {
        override val key: String get() = "more-$parentId"
    }
}

/** Where the comments of a title stand. */
public sealed interface CommentsPhase {
    /** The thread is being found and its comments fetched. */
    public data object Loading : CommentsPhase

    /** Nothing came: offline or the server said no. The screen offers Retry. */
    public data class Failed(
        val error: ScreenError,
    ) : CommentsPhase

    /** The thread is here. [CommentsUiState.rows] may be empty, and the screen says why. */
    public data object Ready : CommentsPhase
}

/** Everything the comments of a title show. Signed out it only reads; signed in the reader can post, vote, react, report and block. */
public data class CommentsUiState(
    val phase: CommentsPhase = CommentsPhase.Loading,
    val title: String = "",
    /** The room is closed to new comments. Existing ones still read. */
    val locked: Boolean = false,
    val rows: List<CommentRow> = emptyList(),
    val filter: CommentFilter = CommentFilter.All,
    val filters: List<CommentFilter> = emptyList(),
    /** How far the reader has read as a chapter number such as "12" or "12.5", or null when they have read nothing. */
    val progress: String? = null,
    /** The chapter the comments were opened from as a number, or null. */
    val openChapter: String? = null,
    val spoilerProtection: Boolean = true,
    /** Comments the filter shows, replies and blurred ones included. */
    val shownCount: Int = 0,
    /** Comments the filter hides. */
    val hiddenCount: Int = 0,
    /** Asking again while the old comments stay on screen. */
    val isRefreshing: Boolean = false,
    /** A reader is signed in, so the composer, votes and reactions are on. Signed out the room only reads. */
    val signedIn: Boolean = false,
    /** True while a comment is on its way. A second send meanwhile is ignored. */
    val isPosting: Boolean = false,
    /** The account may attach an animated GIF, so the composer offers the picker. */
    val canAttachGif: Boolean = false,
    /** The GIF chosen for the comment being written, or null. It goes with the next post. */
    val attachedGif: AttachedGif? = null,
    /** The picker, or null while it is closed. */
    val gifPicker: GifPickerState? = null,
    /** A notice for the reader, such as a refused post. The view shows it once, then sends MessageShown. */
    val message: UserMessage? = null,
)

/** What the reader can do with the comments of a title. */
public sealed interface CommentsEvent {
    /** Asks again after a failure. */
    public data object Retry : CommentsEvent

    /** Pull to refresh. */
    public data object Refresh : CommentsEvent

    public data class SelectFilter(
        val filter: CommentFilter,
    ) : CommentsEvent

    public data class SetSpoilerProtection(
        val enabled: Boolean,
    ) : CommentsEvent

    /** The reader tapped a blurred comment to read it. */
    public data class Reveal(
        val commentId: String,
    ) : CommentsEvent

    /** "Show N more replies" under the root. */
    public data class ExpandReplies(
        val parentId: String,
    ) : CommentsEvent

    /**
     * Posts [body], as a reply when [parentId] is set. [aboutChapter] ties it to the chapter the room was opened from. [rating]
     * (1 to 5) only counts on a new top level comment about the whole title.
     */
    public data class Post(
        val body: String,
        val parentId: String? = null,
        val isSpoiler: Boolean = false,
        val aboutChapter: Boolean = false,
        val rating: Int? = null,
    ) : CommentsEvent

    /** Opens the GIF picker on the popular GIFs. Does nothing for an account that may not animate. */
    public data object OpenGifPicker : CommentsEvent

    public data object CloseGifPicker : CommentsEvent

    /** The reader typed [query] in the picker. It searches a moment after they stop typing; empty asks for the popular ones. */
    public data class SearchGifs(
        val query: String,
    ) : CommentsEvent

    /** The grid scrolled to its end: asks for the next page. */
    public data object LoadMoreGifs : CommentsEvent

    /** Asks again after a failure. */
    public data object RetryGifs : CommentsEvent

    /** Chooses the tile [id] of the picker for the comment being written, and closes the picker. */
    public data class AttachGif(
        val id: String,
    ) : CommentsEvent

    /** Takes the chosen GIF off the comment being written. */
    public data object RemoveGif : CommentsEvent

    /** Votes [value] (1 or -1) on a comment. The same direction again takes the vote back. */
    public data class Vote(
        val commentId: String,
        val value: Int,
    ) : CommentsEvent

    /** Adds the reader's [emoji] to a comment, or takes it back when it is already theirs. */
    public data class React(
        val commentId: String,
        val emoji: String,
    ) : CommentsEvent

    /** Deletes the reader's own comment. The view confirms first. */
    public data class Delete(
        val commentId: String,
    ) : CommentsEvent

    /** Reports a comment with the reader's [reason]. */
    public data class Report(
        val commentId: String,
        val reason: String,
    ) : CommentsEvent

    /** Blocks or unblocks an author, a personal filter. */
    public data class SetBlocked(
        val userId: String,
        val blocked: Boolean,
    ) : CommentsEvent

    public data class MessageShown(
        val id: Long,
    ) : CommentsEvent
}
