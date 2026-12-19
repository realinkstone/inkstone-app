package moe.boundless.data.social

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.model.community.FriendCounts
import moe.boundless.core.model.community.FriendPage
import moe.boundless.core.model.community.FriendReading
import moe.boundless.core.model.community.FriendSettings
import moe.boundless.core.model.community.FriendsState
import moe.boundless.core.model.community.NudgesFrom
import moe.boundless.core.model.community.OtherFriends
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.SharesFrom
import moe.boundless.core.model.community.TitleReaders

internal class DefaultFriendsRepository(
    private val http: CommunityHttp,
) : FriendsRepository {
    override suspend fun state(): CommunityResult<FriendsState> =
        http.get("/social/state").read("The friends state could not be read.") { root ->
            val counts = root["counts"].asObject()
            FriendsState(
                incoming = root.items("incoming").mapNotNull { parsePersonAt(it) },
                outgoing = root.items("outgoing").mapNotNull { parsePersonAt(it) },
                counts =
                    FriendCounts(
                        counts?.small("likes") ?: 0,
                        counts?.small("friends") ?: 0,
                        counts?.small("viewsTotal") ?: 0,
                        counts?.small("shares") ?: 0,
                    ),
                nudges =
                    root["nudges"]
                        .asObject()
                        ?.items("incoming")
                        .orEmpty()
                        .mapNotNull { parsePersonAt(it) },
            )
        }

    override suspend fun friends(offset: Int): CommunityResult<FriendPage> =
        http.get("/social/friends", listOf("offset" to offset.coerceAtLeast(0).toString())).read("The friends could not be read.") { root ->
            val items = root.items("items").mapNotNull { parseFriendRow(it) }
            FriendPage(items, root.small("total") ?: items.size, root.flag("more") ?: false)
        }

    override suspend fun friendsOf(
        username: String,
        offset: Int,
    ): CommunityResult<OtherFriends> =
        http
            .get("/social/friends/${encode(username)}", listOf("offset" to offset.coerceAtLeast(0).toString()))
            .read("The friends could not be read.") { root ->
                val items = root.items("items").mapNotNull { parsePerson(it) }
                OtherFriends(items, root.small("total") ?: items.size, root.flag("more") ?: false, root.flag("hidden") ?: false)
            }

    override suspend fun sendRequest(username: String) = http.post("/social/requests", named(username)).unit()

    override suspend fun cancelRequest(username: String) = http.post("/social/requests/cancel", named(username)).unit()

    override suspend fun respond(
        username: String,
        accept: Boolean,
    ) = http
        .post(
            "/social/requests/respond",
            buildJsonObject {
                put("username", username)
                put("accept", accept)
            },
        ).unit()

    override suspend fun declineAll() = http.post("/social/requests/decline-all").unit()

    override suspend fun removeFriend(username: String) = http.post("/social/friends/remove", named(username)).unit()

    override suspend fun blocks(): CommunityResult<List<Person>> =
        http.get("/social/blocks").read("The blocked list could not be read.") { root ->
            root.items("items").ifEmpty { root.items("blocks") }.mapNotNull { parsePerson(it) }
        }

    override suspend fun block(username: String) = http.post("/social/blocks", named(username)).unit()

    override suspend fun unblock(username: String) = http.post("/social/blocks/remove", named(username)).unit()

    override suspend fun settings(): CommunityResult<FriendSettings> =
        http.get("/social/settings").read("The privacy settings could not be read.") { parseSettings(it) }

    override suspend fun saveSettings(settings: FriendSettings): CommunityResult<FriendSettings> =
        http
            .put(
                "/social/settings",
                buildJsonObject {
                    settings.requestsFrom?.let { put("requestsFrom", it) }
                    put("shareReading", settings.shareReading)
                    put("shareStreak", settings.shareStreak)
                    put("shareLastActive", settings.shareLastActive)
                    put("showInFriendsReading", settings.showInFriendsReading)
                    put("nudgesFrom", settings.nudgesFrom.key)
                    put("sharesFrom", settings.sharesFrom.key)
                },
            ).read("The privacy settings could not be read.") { root ->
                // A save may answer with the settings or with an empty object; either way the reader's choice stands.
                if (root.containsKey("shareReading")) parseSettings(root) else settings
            }

    override suspend fun nudge(username: String) = http.post("/social/nudge", named(username)).unit()

    override suspend fun reading(titleKey: String): CommunityResult<TitleReaders> =
        http.get("/social/reading", listOf("title" to titleKey)).read("The friends reading could not be read.") { root ->
            val friends =
                root.items("friends").mapNotNull { row ->
                    parsePerson(row)?.let { FriendReading(it, row.chapterText()) }
                }
            TitleReaders(friends, root.small("total") ?: friends.size)
        }

    override suspend fun report(
        username: String,
        reason: String,
    ) = http
        .post(
            "/social/report",
            buildJsonObject {
                put("username", username)
                put("reason", reason)
            },
        ).unit()

    private fun named(username: String): JsonObject = buildJsonObject { put("username", username) }
}

private fun parseSettings(root: JsonObject): FriendSettings =
    FriendSettings(
        requestsFrom = root.say("requestsFrom"),
        shareReading = root.flag("shareReading") ?: true,
        shareStreak = root.flag("shareStreak") ?: true,
        shareLastActive = root.flag("shareLastActive") ?: true,
        showInFriendsReading = root.flag("showInFriendsReading") ?: true,
        nudgesFrom = NudgesFrom.of(root.text("nudgesFrom")),
        sharesFrom = SharesFrom.of(root.text("sharesFrom")),
    )

/** Reads a success answer with [parse]; an answer that is not an object is a parse failure with [words]. */
internal inline fun <T> CommunityResult<JsonElement>.read(
    words: String,
    parse: (JsonObject) -> T,
): CommunityResult<T> =
    when (this) {
        is CommunityResult.Failure -> {
            this
        }

        is CommunityResult.Success -> {
            (value as? JsonObject)?.let { CommunityResult.Success(parse(it)) }
                ?: CommunityResult.Failure(CommunityError.Failed(AppError.Parse(words)))
        }
    }

/** A call whose answer is not needed: any success is done. */
internal fun CommunityResult<JsonElement>.unit(): CommunityResult<Unit> =
    when (this) {
        is CommunityResult.Failure -> this
        is CommunityResult.Success -> CommunityResult.Success(Unit)
    }
