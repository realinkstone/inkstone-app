package moe.boundless.data.social

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.model.community.BoardPage
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardPeriod

private const val MAX_LIMIT = 100

internal class DefaultCommunityBoardsRepository(
    private val http: CommunityHttp,
) : CommunityBoardsRepository {
    override suspend fun readers(
        scope: BoardScope,
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): CommunityResult<BoardPage> {
        if (scope == BoardScope.Guilds) return guilds(periodKey)
        val query =
            listOf(
                "category" to category.key,
                "scope" to scope.key,
                "period" to periodKey?.takeIf { category.hasPeriods && it.isNotBlank() },
                "limit" to limit.coerceIn(1, MAX_LIMIT).toString(),
                "offset" to offset.coerceAtLeast(0).toString(),
            )
        val mode = if (scope.needsAccount) Auth.Required else Auth.Optional
        return http.get("/leaderboard", query, mode).read("The board could not be read.") { root ->
            parseBoard(root, scope, category)
        }
    }

    override suspend fun guilds(season: String?): CommunityResult<BoardPage> =
        http.get("/guilds/board", listOf("season" to season?.takeIf(String::isNotBlank))).read("The board could not be read.") { root ->
            parseBoard(root, BoardScope.Guilds, null)
        }

    override suspend fun lastSeason(): CommunityResult<SeasonResult?> =
        when (val got = http.get("/guilds/season/last")) {
            is CommunityResult.Failure -> {
                got
            }

            is CommunityResult.Success -> {
                val root = got.value
                if (root is JsonNull) {
                    CommunityResult.Success(null)
                } else {
                    val parsed = (root as? JsonObject)?.let { parseSeason(it) }
                    if (parsed != null || (root as? JsonObject)?.containsKey("season") == false) {
                        CommunityResult.Success(parsed)
                    } else {
                        CommunityResult.Failure(CommunityError.Failed(AppError.Parse("The season could not be read.")))
                    }
                }
            }
        }
}

/** Reads a board. A row with no position or no name is dropped; the periods only matter where the category has windows. */
internal fun parseBoard(
    root: JsonObject,
    scope: BoardScope,
    asked: LeaderboardCategory?,
): BoardPage {
    val entries = root.items("entries").mapNotNull { parseBoardEntry(it) }
    val category = LeaderboardCategory.entries.firstOrNull { it.key == root.text("category") } ?: asked
    val period = root["period"].asObject()
    val periods =
        root.items("periods").mapNotNull { item ->
            val key = item.text("key") ?: return@mapNotNull null
            LeaderboardPeriod(key, item.text("label") ?: key)
        }
    return BoardPage(
        scope = scope,
        category = category,
        periodKey = period?.text("key") ?: root.say("period") ?: root.say("season"),
        periods = if (category?.hasPeriods == false) emptyList() else periods,
        total = root.small("total") ?: entries.size,
        entries = entries,
        me = parseBoardEntry(root["me"].asObject()),
        season = root.say("season"),
        startsAtMillis = root.moment("startsAt"),
        endsAtMillis = root.moment("endsAt"),
    )
}
