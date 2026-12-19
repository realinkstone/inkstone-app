package moe.boundless.data.comments

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/**
 * The comment room of a title: the thread behind a series and the comments in it, which anyone can read, and what a signed in
 * reader can do there (post, vote, react, delete their own, report, block). Failing to get a response is a failure with a message
 * safe to show. A write carries the reader's access token, which the caller gets per call and never holds.
 */
public interface CommentsRepository {
    /** The thread of [target], made on the server when the title has none yet. */
    public suspend fun thread(target: CommentTarget): Outcome<CommentThread>

    /**
     * The thread [threadId] a shared link names: its title, cover and medium, and the id it goes by now, which differs when it was
     * merged into another. A thread that does not exist is a failure.
     */
    public suspend fun preview(threadId: String): Outcome<CommentThread>

    /**
     * Every comment of the thread [threadId], in the server's order. A row the server sends that cannot be read is left out. With an
     * [accessToken] the server also says how this reader voted and hides the authors they blocked.
     */
    public suspend fun comments(
        threadId: String,
        accessToken: String? = null,
    ): Outcome<List<Comment>>

    /** Posts [draft] and returns the comment as the server stored it. */
    public suspend fun post(
        accessToken: String,
        draft: CommentDraft,
    ): Outcome<Comment>

    /** Removes the reader's own comment. */
    public suspend fun delete(
        accessToken: String,
        commentId: String,
    ): Outcome<Unit>

    /** Votes on a comment: [value] is 1 or -1, or null to take the reader's vote back. */
    public suspend fun vote(
        accessToken: String,
        commentId: String,
        value: Int?,
    ): Outcome<Unit>

    /** Adds ([add] true) or removes the reader's [emoji] on a comment, and returns the comment's reactions as they now stand. */
    public suspend fun react(
        accessToken: String,
        commentId: String,
        emoji: String,
        add: Boolean,
    ): Outcome<List<CommentReaction>>

    /** Reports a comment to the moderators with a [reason]. */
    public suspend fun report(
        accessToken: String,
        commentId: String,
        reason: String,
    ): Outcome<Unit>

    /**
     * GIFs for the composer's picker: the site's own library first, then its search provider. An empty [query] asks for the popular
     * ones, [cursor] is the [GifPage.next] of the page before. The server only answers an account that may animate.
     */
    public suspend fun gifs(
        accessToken: String,
        query: String,
        cursor: String? = null,
    ): Outcome<GifPage> = Outcome.Failure(AppError.Network("GIF search is not available."))

    /** Blocks ([blocked] true) or unblocks an author: a personal filter, never a moderation action. */
    public suspend fun block(
        accessToken: String,
        userId: String,
        blocked: Boolean,
    ): Outcome<Unit>
}
