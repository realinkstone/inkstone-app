package moe.boundless.data.comments

/** One comment's author, a small slice of the profile the server embeds in every comment. */
public data class CommentAuthor(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String,
    val verified: Boolean,
    /** The label of the author's role, such as Admin or Moderator, or null for none. */
    val roleLabel: String?,
)

/** One emoji's aggregate on a comment. [reacted] is this viewer's own. */
public data class CommentReaction(
    val emoji: String,
    val count: Int,
    val reacted: Boolean,
)

/** One comment as the server renders it (`shapeComment()` in boundless-web). */
public data class Comment(
    val id: String,
    val parentId: String?,
    val depth: Int,
    /** Null when the server has redacted it: [status] is deleted or removed, or [blockedAuthor] is true. */
    val body: String?,
    val isSpoiler: Boolean,
    val chapterLabel: String?,
    /** The chapter as a number: the server's, else read from [chapterLabel]. */
    val chapterNumber: Double?,
    /** 1 to 5, only on a top level comment about the whole title. */
    val rating: Int?,
    val gifUrl: String?,
    /** `visible`, `deleted`, `removed` or `held`. */
    val status: String,
    val createdAtMillis: Long,
    val blockedAuthor: Boolean,
    val author: CommentAuthor?,
    /** The sum of every up and down vote. */
    val score: Int,
    val reactions: List<CommentReaction>,
    /** This viewer's own vote: 1, -1, or null for none (and for a read made signed out). */
    val viewerVote: Int? = null,
)

/** A title's comment room (`shapeThread()`). */
public data class CommentThread(
    val id: String,
    val displayTitle: String,
    val coverUrl: String?,
    val medium: String,
    val locked: Boolean,
)

/** What the server needs to find or make the room of a title. */
public data class CommentTarget(
    val sourceId: String,
    val mangaId: String,
    val title: String,
    /** `manga` or `novel`. */
    val medium: String,
    val coverUrl: String?,
)

/** What a reader writes: a comment on a thread, or a reply to [parentId]. */
public data class CommentDraft(
    val threadId: String,
    val parentId: String?,
    val body: String,
    val isSpoiler: Boolean = false,
    val chapterLabel: String? = null,
    val chapterNumber: Double? = null,
    /** 1 to 5. The server only takes it on a new top level comment with no chapter. */
    val rating: Int? = null,
    /** A GIF. The server only takes it from an account that may animate. */
    val gifUrl: String? = null,
)

/**
 * One GIF of the picker. [previewUrl] is a small still for the grid, [url] the animated GIF a comment carries. The size of the still
 * lets the grid keep each tile's shape while it loads.
 */
public data class GifItem(
    val id: String,
    val title: String,
    val previewUrl: String,
    val previewWidth: Int,
    val previewHeight: Int,
    val url: String,
)

/** One page of GIFs. [next] is what to ask for the page after it, or null on the last page. */
public data class GifPage(
    val items: List<GifItem>,
    val next: String?,
)
