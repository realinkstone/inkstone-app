package moe.boundless.data.social

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.model.community.BarCheck
import moe.boundless.core.model.community.BarKind

private const val STATUS_UNAUTHORIZED = 401
private const val STATUS_FORBIDDEN = 403
private const val STATUS_NOT_FOUND = 404
private const val STATUS_RATE_LIMITED = 429

/**
 * Reads a refusal. The server's `error` word decides; a refusal that names no known word falls back on its status, so a 401 is
 * still unauthorized when the body is odd.
 */
internal fun communityError(
    status: Int,
    body: JsonObject,
): CommunityError {
    val code = body.text("error")
    val message = body.text("message").orEmpty()
    return when (code) {
        "unauthorized" -> CommunityError.Unauthorized(message)
        "forbidden" -> CommunityError.Forbidden(message)
        "not_found" -> CommunityError.NotFound(message)
        "cooldown" -> CommunityError.Cooldown(body.moment("cooldownUntil"), message)
        "banned" -> CommunityError.Banned(message)
        "bars_not_met" -> CommunityError.BarsNotMet(barChecks(body), message)
        "full" -> CommunityError.Full(message)
        "pending" -> CommunityError.Pending(message)
        "leader" -> CommunityError.Leader(message)
        "limit", "rate_limited" -> CommunityError.Limit(body.small("retryAfter"), message)
        "restricted" -> CommunityError.Restricted(message)
        "filtered" -> CommunityError.Filtered(body.text("field"), message)
        "invalid" -> CommunityError.Invalid(message, body.text("field"))
        "rank_limit" -> CommunityError.RankLimit(message)
        "not_accepting" -> CommunityError.NotAccepting(message)
        "nudge_today" -> CommunityError.NudgeToday(message)
        else -> byStatus(status, code, message)
    }
}

private fun byStatus(
    status: Int,
    code: String?,
    message: String,
): CommunityError =
    when {
        status == STATUS_UNAUTHORIZED -> CommunityError.Unauthorized(message)
        status == STATUS_FORBIDDEN -> CommunityError.Forbidden(message)
        status == STATUS_NOT_FOUND -> CommunityError.NotFound(message)
        code != null -> CommunityError.Other(code, status, message)
        status == STATUS_RATE_LIMITED -> CommunityError.Limit(null, message)
        else -> CommunityError.Failed(AppError.Http(status, message.ifBlank { "The server returned HTTP $status." }))
    }

internal fun barChecks(root: JsonObject): List<BarCheck> =
    root.items("barChecks").mapNotNull { row ->
        val kind = BarKind.of(row.text("kind")) ?: return@mapNotNull null
        val need = row.small("need") ?: return@mapNotNull null
        val have = row.small("have") ?: 0
        BarCheck(kind, need, have, row.flag("met") ?: (have >= need))
    }
