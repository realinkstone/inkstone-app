package moe.boundless.data.moderation

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.time.Instant

// A tolerant reader: an unknown field is ignored and a missing one takes its default, so a server newer than the app still reads. Only
// a field a row cannot make sense without (an id) makes the row unreadable, and an unreadable row is left out of its list.
internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

internal fun JsonObject.millis(key: String): Long? = text(key)?.let(::parseMillis)

internal fun parseMillis(iso: String): Long? = runCatching { Instant.parse(iso).toEpochMilliseconds() }.getOrNull()

internal fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

internal fun parsePerson(json: JsonObject?): ModerationPerson? {
    json ?: return null
    val id = json.text("id") ?: return null
    val username = json.text("username").orEmpty()
    return ModerationPerson(id, username, json.text("displayName") ?: username, json.text("avatarUrl"))
}

// The role of a moderation author is the badge resolver's own: an object with a key and a label, or a plain word.
private fun roleOf(element: JsonElement?): String? =
    when (element) {
        is JsonObject -> element.text("key") ?: element.text("label")
        is JsonPrimitive -> element.contentOrNull
        else -> null
    }

internal fun parseStanding(json: JsonObject?): CommentStanding? {
    val person = parsePerson(json) ?: return null
    return CommentStanding(
        person = person,
        role = roleOf(json?.get("role")),
        verified = json?.flag("verified") ?: false,
        banned = json?.flag("commentBanned") ?: false,
        mutedUntilMillis = json?.millis("commentMutedUntil"),
    )
}

private fun parseThread(json: JsonObject?): ThreadSummary? {
    json ?: return null
    val id = json.text("id") ?: return null
    return ThreadSummary(id, json.text("displayTitle").orEmpty(), json.text("medium"))
}

internal fun parseComment(json: JsonObject): ModeratedComment? {
    val id = json.text("id") ?: return null
    return ModeratedComment(
        id = id,
        body = json.text("body"),
        status = json.text("status") ?: "visible",
        createdAtMillis = json.millis("createdAt") ?: 0L,
        threadId = json.text("threadId"),
        thread = parseThread(json.obj("thread")),
        score = json.int("score") ?: 0,
        rating = json.int("rating"),
        gifUrl = json.text("gifUrl"),
        isSpoiler = json.flag("isSpoiler") ?: false,
        chapterLabel = json.text("chapterLabel"),
        openReportCount = json.int("openReportCount") ?: 0,
        author = parseStanding(json.obj("author")),
    )
}

private fun parseReport(json: JsonObject): ReportEntry? {
    val id = json.text("id") ?: return null
    val comment =
        json.obj("comment")?.let { subject ->
            ReportedComment(
                id = subject.text("id") ?: return@let null,
                body = subject.text("body"),
                status = subject.text("status") ?: "visible",
                author = parsePerson(subject.obj("author")),
            )
        }
    return ReportEntry(
        id = id,
        reason = json.text("reason").orEmpty(),
        createdAtMillis = json.millis("createdAt") ?: 0L,
        resolvedAtMillis = json.millis("resolvedAt"),
        reportedBy = parsePerson(json.obj("reportedBy")),
        comment = comment,
    )
}

internal fun parseReportGroup(json: JsonObject): ReportGroup =
    ReportGroup(
        comment = json.obj("comment")?.let(::parseComment),
        thread = parseThread(json.obj("thread")),
        reportCount = json.int("reportCount") ?: 0,
        openCount = json.int("openCount") ?: 0,
        firstReportedMillis = json.millis("firstReportedAt"),
        lastReportedMillis = json.millis("lastReportedAt"),
        reports = json.list("reports").mapNotNull(::parseReport),
    )

internal fun <T> parsePage(
    json: JsonObject,
    rowsKey: String,
    row: (JsonObject) -> T?,
): ModerationPage<T> =
    ModerationPage(
        rows = json.list(rowsKey).mapNotNull(row),
        total = json.int("total") ?: 0,
        page = json.int("page") ?: 1,
        pageCount = json.int("pageCount") ?: 1,
    )

internal fun parseHeld(json: JsonObject): HeldComment? =
    json.obj("comment")?.let(::parseComment)?.let { comment ->
        HeldComment(comment.copy(thread = parseThread(json.obj("thread")) ?: comment.thread), json.int("heldDays") ?: 0)
    }

internal fun parseStatusCounts(json: JsonObject?): StatusCounts? =
    json?.let {
        StatusCounts(
            all = it.int("all") ?: 0,
            visible = it.int("visible") ?: 0,
            held = it.int("held") ?: 0,
            removed = it.int("removed") ?: 0,
            deleted = it.int("deleted") ?: 0,
        )
    }

internal fun parseStandingEntry(json: JsonObject): StandingEntry? {
    val account = parseStanding(json.obj("profile")) ?: return null
    return StandingEntry(
        account = account,
        reason = json.text("reason"),
        moderator = parsePerson(json.obj("moderator")),
        sinceMillis = json.millis("since"),
        untilMillis = json.millis("until"),
    )
}

internal fun parseLogEntry(json: JsonObject): LogEntry? {
    val id = json.text("id") ?: return null
    val action = json.text("action") ?: return null
    return LogEntry(
        id = id,
        action = action,
        label = json.text("actionLabel") ?: action,
        createdAtMillis = json.millis("createdAt") ?: 0L,
        reason = json.text("reason"),
        moderator = parsePerson(json.obj("moderator")),
        target = parsePerson(json.obj("target")),
        comment =
            json.obj("comment")?.let {
                LogComment(it.text("id") ?: return@let null, it.text("body"), it.text("status") ?: "visible", it.text("threadTitle"))
            },
        report =
            json.obj("report")?.let {
                LogReport(it.text("id") ?: return@let null, it.text("reason").orEmpty(), it.text("threadTitle"))
            },
    )
}

internal fun parseAccountRow(json: JsonObject): AccountRow? {
    val person = parsePerson(json) ?: return null
    return AccountRow(
        person = person,
        role = json.text("role"),
        verified = json.flag("verified") ?: false,
        isPrivate = json.flag("isPrivate") ?: false,
        banned = json.flag("banned") ?: false,
        mutedUntilMillis = json.millis("mutedUntil"),
        createdAtMillis = json.millis("createdAt"),
    )
}

private fun parseStandingEvent(json: JsonObject): StandingEvent? {
    val id = json.text("id") ?: return null
    val action = json.text("action") ?: return null
    return StandingEvent(
        id = id,
        action = action,
        label = json.text("actionLabel") ?: action,
        createdAtMillis = json.millis("createdAt") ?: 0L,
        reason = json.text("reason"),
        moderator = parsePerson(json.obj("moderator")),
    )
}

private fun parseAccountStanding(json: JsonObject?): AccountStanding? {
    json ?: return null
    val counts = json.obj("counts")
    return AccountStanding(
        banned = json.flag("banned") ?: false,
        mutedNow = json.flag("mutedNow") ?: false,
        mutedUntilMillis = json.millis("mutedUntil"),
        bannedSinceMillis = json.millis("bannedSince"),
        banReason = json.text("banReason"),
        lastActions = json.list("lastActions").mapNotNull(::parseStandingEvent),
        removed = counts?.int("removed") ?: 0,
        released = counts?.int("released") ?: 0,
        cleared = counts?.int("cleared") ?: 0,
        muted = counts?.int("muted") ?: 0,
        bannedCount = counts?.int("banned") ?: 0,
    )
}

private fun parseReportSummary(json: JsonObject?): ReportSummary =
    ReportSummary(
        total = json?.int("total") ?: 0,
        open = json?.int("open") ?: 0,
        rows = json?.list("rows").orEmpty().mapNotNull(::parseReport),
    )

internal fun parseAccountDetail(json: JsonObject): AccountDetail? {
    val person = parsePerson(json) ?: return null
    return AccountDetail(
        person = person,
        bio = json.text("bio").orEmpty(),
        role = json.text("role"),
        roleLabel = json.text("roleLabel"),
        verified = json.flag("verified") ?: false,
        canAnimate = json.flag("canAnimate") ?: false,
        isPrivate = json.flag("isPrivate") ?: false,
        bannerUrl = json.text("bannerUrl"),
        createdAtMillis = json.millis("createdAt"),
        isSelf = json.flag("isSelf") ?: false,
        email = json.text("email"),
        emailConfirmed = json.flag("emailConfirmed"),
        lastSignInMillis = json.millis("lastSignInAt"),
        level = json.obj("rank")?.int("level"),
        standing = parseAccountStanding(json.obj("standing")),
        reportsAbout = parseReportSummary(json.obj("reportsAbout")),
        reportsBy = parseReportSummary(json.obj("reportsBy")),
        recentComments =
            json
                .obj("recentComments")
                ?.list("rows")
                .orEmpty()
                .mapNotNull(::parseComment),
        commentCounts = parseStatusCounts(json.obj("commentCounts")),
    )
}

internal fun parseOverview(json: JsonObject): PanelOverview {
    val last = json.obj("lastThirtyDays")
    return PanelOverview(
        openReports = json.int("openReports"),
        openReportedComments = json.int("openReportedComments") ?: 0,
        held = json.int("held"),
        banned = json.int("banned") ?: 0,
        muted = json.int("muted") ?: 0,
        removed = last?.int("removed") ?: 0,
        released = last?.int("released") ?: 0,
        cleared = last?.int("cleared") ?: 0,
        mutes = last?.int("muted") ?: 0,
        bans = last?.int("banned") ?: 0,
        lifted = last?.int("lifted") ?: 0,
    )
}
