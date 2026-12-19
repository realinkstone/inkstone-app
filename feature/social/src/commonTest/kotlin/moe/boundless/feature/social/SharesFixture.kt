package moe.boundless.feature.social

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.community.ShareBox
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.SharePage
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.community.TitleShare
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.SharesRepository

internal const val NOW = 1_000_000_000L
internal const val DAY = 86_400_000L

internal fun titleShare(
    id: String = "s1",
    rating: ContentRating? = null,
    expires: Long = NOW + 7 * DAY,
    opened: Long? = null,
    sourceId: String = "ext",
) = TitleShare(
    id,
    person("bo"),
    person("ann"),
    SeriesRef(sourceId, "m-$id"),
    "Ext",
    "Title $id",
    "https://c.example/$id.jpg",
    "A synopsis.",
    false,
    rating,
    20,
    ShareLine.Cozy,
    NOW,
    expires,
    opened,
)

internal fun draftOf(rating: ContentRating? = null) = ShareDraft(SeriesRef("ext", "m1"), "Ext", "Solo", null, "A hunter.", false, rating, 5)

private fun <T> CommunityError?.orOk(ok: T): CommunityResult<T> = this?.let { CommunityResult.Failure(it) } ?: CommunityResult.Success(ok)

internal class FakeShares : SharesRepository {
    var inbox = emptyList<TitleShare>()
    var outbox = emptyList<TitleShare>()
    var unopened = 0
    var sendResult = ShareSendResult(emptyList(), emptyList())
    var sendFail: CommunityError? = null
    var removeFail: CommunityError? = null
    var listFail: CommunityError? = null
    var pageSize = 20
    val calls = mutableListOf<String>()
    var sentTo = emptyList<String>()
    var sentLine: ShareLine? = null
    val sentSynopses = mutableListOf<String>()
    val sentRatings = mutableListOf<ContentRating?>()
    var filterSynopsis = false

    override suspend fun send(
        draft: ShareDraft,
        line: ShareLine,
        to: List<String>,
    ): CommunityResult<ShareSendResult> {
        calls += "send:${to.joinToString("+")}"
        sentTo = to
        sentLine = line
        sentSynopses += draft.synopsis
        sentRatings += draft.rating
        if (filterSynopsis && draft.synopsis.isNotEmpty()) return CommunityResult.Failure(CommunityError.Filtered("synopsis"))
        return sendFail.orOk(
            if (sendResult.sent.isEmpty() &&
                sendResult.skipped.isEmpty()
            ) {
                ShareSendResult(to, emptyList())
            } else {
                sendResult
            },
        )
    }

    override suspend fun list(
        box: ShareBox,
        offset: Int,
    ): CommunityResult<SharePage> {
        calls += "list:${box.key}:$offset"
        val all = if (box == ShareBox.In) inbox else outbox
        val page = all.drop(offset).take(pageSize)
        return listFail.orOk(SharePage(page, all.size, offset + page.size < all.size, unopened))
    }

    override suspend fun open(id: String): CommunityResult<Unit> {
        calls += "open:$id"
        return CommunityResult.Success(Unit)
    }

    override suspend fun remove(id: String): CommunityResult<Unit> {
        calls += "remove:$id"
        return removeFail.orOk(Unit)
    }
}
