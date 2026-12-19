package moe.boundless.data.social

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.GuildInviteOffer
import moe.boundless.core.model.community.GuildPage
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.core.model.community.GuildSettingsDraft
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.InviteLink
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.RankDraft

internal class DefaultGuildsRepository(
    private val http: CommunityHttp,
) : GuildsRepository {
    override suspend fun discover(
        query: String?,
        mode: JoinMode?,
        roleplayOnly: Boolean,
        language: String?,
        offset: Int,
    ): CommunityResult<GuildPage> =
        http
            .get(
                "/guilds",
                listOf(
                    "query" to query?.trim()?.takeIf(String::isNotEmpty),
                    "mode" to mode?.takeIf { it.canBeListed }?.key,
                    "roleplay" to if (roleplayOnly) "1" else null,
                    "language" to language?.takeIf(String::isNotBlank),
                    "offset" to offset.coerceAtLeast(0).toString(),
                ),
            ).read("The guilds could not be read.") { root ->
                val items = root.items("items").mapNotNull { parseCard(it) }
                GuildPage(items, root.small("total") ?: items.size, root.flag("more") ?: false)
            }

    override suspend fun mine(): CommunityResult<Guild?> =
        when (val got = http.get("/guilds/mine")) {
            is CommunityResult.Failure -> {
                got
            }

            is CommunityResult.Success -> {
                val root = got.value
                if (root is JsonNull) {
                    CommunityResult.Success(null)
                } else {
                    // A guild may sit under `guild` or be the whole answer; null means the reader has none.
                    val row = root.asObject()
                    val inner = row?.get("guild")
                    when {
                        inner is JsonNull -> {
                            CommunityResult.Success(null)
                        }

                        else -> {
                            parseGuild(inner.asObject() ?: row)?.let { CommunityResult.Success(it) }
                                ?: unreadable("The guild could not be read.")
                        }
                    }
                }
            }
        }

    override suspend fun guild(slug: String): CommunityResult<Guild> =
        http.get("/guilds/${encode(slug)}").read("The guild could not be read.") { parseGuild(it) }.let { result ->
            when (result) {
                is CommunityResult.Failure -> {
                    result
                }

                is CommunityResult.Success -> {
                    result.value?.let { CommunityResult.Success(it) }
                        ?: unreadable("The guild could not be read.")
                }
            }
        }

    override suspend fun join(slug: String) = http.post("/guilds/${encode(slug)}/join").unit()

    override suspend fun apply(
        slug: String,
        answer: String?,
    ) = http
        .post(
            "/guilds/${encode(slug)}/apply",
            buildJsonObject { if (answer != null) put("answer", answer) },
        ).unit()

    override suspend fun withdraw(slug: String) = http.post("/guilds/${encode(slug)}/apply/withdraw").unit()

    override suspend fun leave(slug: String) = http.post("/guilds/${encode(slug)}/leave").unit()

    override suspend fun invites(): CommunityResult<List<GuildInviteOffer>> =
        http.get("/guild-invites").read("The invites could not be read.") { root ->
            root.items("items").mapNotNull { row ->
                val token = row.say("token") ?: return@mapNotNull null
                GuildInviteOffer(token, parseCard(row["guild"].asObject()))
            }
        }

    override suspend fun acceptInvite(token: String) = http.post("/guild-invites/${encode(token)}/accept").unit()

    override suspend fun createInvite(
        slug: String,
        expires: InviteExpiry,
        uses: Int,
    ): CommunityResult<InviteLink> =
        http
            .post(
                "/guilds/${encode(slug)}/invites",
                buildJsonObject {
                    put("expires", expires.key)
                    put("uses", uses)
                },
            ).read("The invite could not be read.") { root ->
                InviteLink(root.say("token").orEmpty(), root.say("url"))
            }

    override suspend fun revokeInvites(slug: String) = http.delete("/guilds/${encode(slug)}/invites").unit()

    override suspend fun requests(
        slug: String,
        status: RequestStatus,
    ): CommunityResult<List<GuildRequest>> =
        http.get("/guilds/${encode(slug)}/requests", listOf("status" to status.key)).read("The requests could not be read.") { root ->
            root.items("items").mapNotNull { parseRequest(it) }
        }

    override suspend fun approve(
        slug: String,
        requestId: String,
    ) = http.post("/guilds/${encode(slug)}/requests/${encode(requestId)}/approve").unit()

    override suspend fun decline(
        slug: String,
        requestId: String,
        reason: String?,
    ) = http
        .post(
            "/guilds/${encode(slug)}/requests/${encode(requestId)}/decline",
            buildJsonObject { if (!reason.isNullOrBlank()) put("reason", reason) },
        ).unit()

    override suspend fun banRequester(
        slug: String,
        requestId: String,
    ) = http.post("/guilds/${encode(slug)}/requests/${encode(requestId)}/ban").unit()

    override suspend fun members(
        slug: String,
        query: String?,
        offset: Int,
    ): CommunityResult<MemberPage> =
        http
            .get(
                "/guilds/${encode(slug)}/members",
                listOf("query" to query?.trim()?.takeIf(String::isNotEmpty), "offset" to offset.coerceAtLeast(0).toString()),
            ).read("The members could not be read.") { root ->
                MemberPage(root.items("items").mapNotNull { parseMember(it) }, root.flag("more") ?: false)
            }

    override suspend fun setMemberRank(
        slug: String,
        username: String,
        rankId: String,
    ) = http
        .post(
            "/guilds/${encode(slug)}/members/${encode(username)}/rank",
            buildJsonObject { put("rankId", rankId) },
        ).unit()

    override suspend fun removeMember(
        slug: String,
        username: String,
    ) = http.post("/guilds/${encode(slug)}/members/${encode(username)}/remove").unit()

    override suspend fun banMember(
        slug: String,
        username: String,
    ) = http.post("/guilds/${encode(slug)}/members/${encode(username)}/ban").unit()

    override suspend fun ranks(slug: String): CommunityResult<List<Rank>> =
        http.get("/guilds/${encode(slug)}/ranks").read("The ranks could not be read.") { root ->
            root.items("ranks").ifEmpty { root.items("items") }.mapNotNull { parseRank(it) }
        }

    override suspend fun saveRanks(
        slug: String,
        ranks: List<RankDraft>,
    ): CommunityResult<List<Rank>> =
        http
            .put(
                "/guilds/${encode(slug)}/ranks",
                buildJsonObject {
                    put(
                        "ranks",
                        buildJsonArray {
                            ranks.forEach { draft ->
                                add(
                                    buildJsonObject {
                                        draft.id?.let { put("id", it) }
                                        put("name", draft.name)
                                        put("position", draft.position)
                                        put("color", draft.color?.let { JsonPrimitive(it) } ?: JsonNull)
                                        put("perms", JsonArray(draft.perms.map { JsonPrimitive(it.key) }))
                                    },
                                )
                            }
                        },
                    )
                },
            ).read("The ranks could not be read.") { root ->
                root.items("ranks").ifEmpty { root.items("items") }.mapNotNull { parseRank(it) }
            }

    override suspend fun saveSettings(
        slug: String,
        settings: GuildSettingsDraft,
    ) = http
        .put(
            "/guilds/${encode(slug)}/settings",
            buildJsonObject {
                put("mode", settings.mode.key)
                put("question", settings.question?.let { JsonPrimitive(it) } ?: JsonNull)
                put(
                    "bars",
                    buildJsonObject {
                        put("accountDays", settings.bars.accountDays?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("chapters", settings.bars.chapters?.let { JsonPrimitive(it) } ?: JsonNull)
                        put("streakDays", settings.bars.streakDays?.let { JsonPrimitive(it) } ?: JsonNull)
                    },
                )
                put("roleplay", settings.roleplay)
                put("listed", settings.listed)
                put("language", settings.language?.let { JsonPrimitive(it) } ?: JsonNull)
                put("description", settings.description)
            },
        ).unit()

    override suspend fun saveLook(
        slug: String,
        look: Look,
    ) = http
        .put(
            "/guilds/${encode(slug)}/look",
            buildJsonObject {
                put("pattern", look.pattern.key)
                put("c0", look.c0)
                put("c1", look.c1)
                put("frame", look.frame.key)
                put("tagStyle", look.tagStyle.key)
            },
        ).unit()

    override suspend fun setGoal(
        slug: String,
        target: Int,
    ) = http.put("/guilds/${encode(slug)}/goal", buildJsonObject { put("target", target) }).unit()

    override suspend fun transfer(
        slug: String,
        username: String,
    ) = http.post("/guilds/${encode(slug)}/transfer", buildJsonObject { put("username", username) }).unit()

    private fun <T> unreadable(words: String): CommunityResult<T> = CommunityResult.Failure(CommunityError.Failed(AppError.Parse(words)))
}
