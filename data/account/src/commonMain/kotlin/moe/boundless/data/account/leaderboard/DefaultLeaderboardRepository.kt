package moe.boundless.data.account.leaderboard

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardEntry
import moe.boundless.core.model.leaderboard.LeaderboardPage
import moe.boundless.core.model.leaderboard.LeaderboardPeriod
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.ACCOUNT_API
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.asObject
import moe.boundless.data.account.small
import moe.boundless.data.account.text
import moe.boundless.data.account.whole

private const val MAX_LIMIT = 100

internal class DefaultLeaderboardRepository(
    private val accounts: AccountRepository,
    transport: HttpTransport,
    private val userAgent: String,
    private val base: String = ACCOUNT_API,
) : LeaderboardRepository {
    private val http = JsonHttp(transport)

    override suspend fun page(
        category: LeaderboardCategory,
        periodKey: String?,
        offset: Int,
        limit: Int,
    ): Outcome<LeaderboardPage> {
        val query =
            buildList {
                add("category=${category.key}")
                if (category.hasPeriods && !periodKey.isNullOrBlank()) add("period=$periodKey")
                add("limit=${limit.coerceIn(1, MAX_LIMIT)}")
                add("offset=${offset.coerceAtLeast(0)}")
            }.joinToString("&")
        val headers = mutableMapOf("User-Agent" to userAgent, "Accept" to "application/json")
        accounts.accessToken()?.let { headers["Authorization"] = "Bearer $it" }
        return when (val sent = http.send(TransportRequest("GET", "$base/leaderboard?$query", headers))) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                parseLeaderboard(sent.value, category)?.let { Outcome.Success(it) }
                    ?: Outcome.Failure(AppError.Parse("boundless.moe sent a leaderboard that could not be read."))
            }
        }
    }
}

/** Reads the site's answer. A row with no position or no name is dropped, and an answer with no entries list is no answer. */
internal fun parseLeaderboard(
    root: JsonObject,
    asked: LeaderboardCategory,
): LeaderboardPage? {
    val entries = root["entries"] as? JsonArray ?: return null
    val category = LeaderboardCategory.entries.firstOrNull { it.key == root.text("category") } ?: asked
    val period = root["period"].asObject()
    val periods =
        (root["periods"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element.asObject() ?: return@mapNotNull null
            val key = item.text("key") ?: return@mapNotNull null
            LeaderboardPeriod(key, item.text("label") ?: key)
        }
    return LeaderboardPage(
        category = category,
        periodKey = period?.text("key") ?: "all",
        periods = if (category.hasPeriods) periods else emptyList(),
        total = root.small("total") ?: entries.size,
        entries = entries.mapNotNull { parseEntry(it.asObject()) },
        me = parseEntry(root["me"].asObject()),
    )
}

private fun parseEntry(row: JsonObject?): LeaderboardEntry? {
    row ?: return null
    val position = row.small("position")?.takeIf { it > 0 } ?: return null
    val name = row.text("name")?.takeIf(String::isNotBlank) ?: return null
    val value = row.whole("value") ?: return null
    val badge = row["badge"].asObject()
    return LeaderboardEntry(
        position = position,
        name = name,
        username = row.text("username")?.takeIf(String::isNotBlank),
        avatarUrl = row.text("avatarUrl")?.takeIf(String::isNotBlank),
        accentHex = row.text("accent")?.takeIf(String::isNotBlank),
        value = value,
        valueLabel = row.text("valueLabel") ?: value.toString(),
        secondary = row.text("secondary")?.takeIf(String::isNotBlank),
        badgeName = badge?.text("name"),
        badgeColorHex = badge?.text("color"),
    )
}
