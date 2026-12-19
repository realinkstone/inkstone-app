package moe.boundless.data.social

import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.SharePage
import moe.boundless.core.model.community.ShareSendResult

/**
 * Title shares between friends, over `/social/shares`. Signed out, every call fails as [CommunityError.Unauthorized] without a
 * request. The server's rules (friends only, 30 a day, 7 days, the word filter) decide; a refusal is a [CommunityError].
 */
public interface SharesRepository {
    /** Sends [draft] (trimmed first) with [line] to the friends in [to]. Who was skipped, and why, is in the result. */
    public suspend fun send(
        draft: ShareDraft,
        line: ShareLine,
        to: List<String>,
    ): CommunityResult<ShareSendResult>

    /** One box, newest first, 20 a page from [offset]. Expired cards are not returned. */
    public suspend fun list(
        box: ShareBox,
        offset: Int,
    ): CommunityResult<SharePage>

    /** Marks a received share opened. The server sets it once. */
    public suspend fun open(id: String): CommunityResult<Unit>

    /** The receiver dismisses a share, or the sender takes it back. */
    public suspend fun remove(id: String): CommunityResult<Unit>
}
