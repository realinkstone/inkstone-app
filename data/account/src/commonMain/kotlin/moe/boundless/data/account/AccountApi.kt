package moe.boundless.data.account

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest

/** The account routes of boundless.moe's app API: who a username is, and who the signed in reader is. */
internal class AccountApi(
    transport: HttpTransport,
    private val userAgent: String,
    private val base: String = ACCOUNT_API,
) {
    private val http = JsonHttp(transport)

    /** The email behind a username, the way the site's own sign in resolves it. */
    suspend fun resolveIdentifier(identifier: String): Outcome<String> {
        val request =
            TransportRequest(
                method = "POST",
                url = "$base/resolve-identifier",
                headers = baseHeaders() + ("Content-Type" to "application/json"),
                body = buildJsonObject { put("identifier", identifier) }.toString(),
            )
        return when (val sent = http.send(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                sent.value
                    .text("email")
                    ?.takeIf(String::isNotBlank)
                    ?.let { Outcome.Success(it) }
                    ?: Outcome.Failure(AppError.Parse("Unexpected response from boundless.moe."))
            }
        }
    }

    /** The profile of the reader [accessToken] belongs to. */
    suspend fun me(accessToken: String): Outcome<AccountProfile> {
        val request = TransportRequest("GET", "$base/me", baseHeaders() + ("Authorization" to "Bearer $accessToken"))
        return when (val sent = http.send(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                parseProfile(sent.value)?.let { Outcome.Success(it) }
                    ?: Outcome.Failure(AppError.Parse("boundless.moe sent a profile that could not be read."))
            }
        }
    }

    /** Redeems the code the Discord bot's `/unrestricted-content` command gave, which unlocks restricted content for this account. */
    suspend fun redeemUnrestrictedCode(
        accessToken: String,
        code: String,
    ): Outcome<Unit> = post("$base/advanced-content/redeem", accessToken, buildJsonObject { put("token", code) }.toString()).toUnit()

    /** A fresh code to link this account to Discord. */
    suspend fun discordLinkCode(accessToken: String): Outcome<DiscordLinkCode> =
        when (val sent = post("$base/discord/link-code", accessToken, "{}")) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val code = sent.value.text("code")?.takeIf(String::isNotBlank)
                val expires = sent.value.text("expiresAt").orEmpty()
                if (code == null) {
                    Outcome.Failure(AppError.Parse("boundless.moe sent a link code that could not be read."))
                } else {
                    Outcome.Success(DiscordLinkCode(code, expires))
                }
            }
        }

    /** What the site's own sign up does: validates, creates the account and its profile. */
    suspend fun register(input: RegisterInput): Outcome<RegisterAnswer> {
        val body =
            buildJsonObject {
                put("email", input.email)
                put("username", input.username)
                put("password", input.password)
                put("passwordConfirm", input.passwordConfirm)
                put("captchaToken", input.captchaToken)
                put("notifyReleases", input.notifyReleases)
                put("notifyMarketing", input.notifyMarketing)
            }
        val request =
            TransportRequest("POST", "$base/register", baseHeaders() + ("Content-Type" to "application/json"), body.toString())
        return when (val sent = http.sendKeepingRefusal(request)) {
            is Outcome.Failure -> {
                sent
            }

            is Outcome.Success -> {
                val answer = sent.value
                val errors = answer.body["errors"].asObject()
                val session = answer.body["session"].asObject()
                val access = session?.text("access_token")
                val refresh = session?.text("refresh_token")
                val pending = answer.body.text("pendingEmail")
                when {
                    (answer.status == REFUSED_INVALID || answer.status == REFUSED_TAKEN) && errors != null -> {
                        Outcome.Success(RegisterAnswer.Invalid(parseRegisterErrors(errors)))
                    }

                    !answer.ok -> {
                        Outcome.Failure(
                            AppError.Http(
                                answer.status,
                                MESSAGE_KEYS.firstNotNullOfOrNull { answer.body.text(it)?.takeIf(String::isNotBlank) }
                                    ?: "The server returned HTTP ${answer.status}.",
                            ),
                        )
                    }

                    !access.isNullOrBlank() && !refresh.isNullOrBlank() -> {
                        Outcome.Success(RegisterAnswer.Session(access, refresh))
                    }

                    pending != null -> {
                        Outcome.Success(RegisterAnswer.Pending(pending))
                    }

                    else -> {
                        Outcome.Failure(AppError.Parse("Unexpected response from boundless.moe."))
                    }
                }
            }
        }
    }

    /** Deletes the account for good, after the password is checked again. The server removes the profile, comments and progress too. */
    suspend fun deleteAccount(
        accessToken: String,
        password: String,
    ): Outcome<Unit> {
        val request =
            TransportRequest(
                "DELETE",
                "$base/me",
                baseHeaders() + ("Authorization" to "Bearer $accessToken") + ("Content-Type" to "application/json"),
                buildJsonObject { put("password", password) }.toString(),
            )
        return http.send(request, bodyExpected = false).toUnit()
    }

    /** Saves the display name, bio and accent. A field left null is not touched on the server. */
    suspend fun updateProfile(
        accessToken: String,
        changes: ProfileChanges,
    ): Outcome<Unit> {
        val body =
            buildJsonObject {
                changes.displayName?.let { put("displayName", it) }
                changes.bio?.let { put("bio", it) }
                changes.accent?.let { put("accent", it) }
            }
        return post("$base/me/profile", accessToken, body.toString()).toUnit()
    }

    /** Puts [bytes], a finished WebP, JPEG, PNG or GIF, up as the profile picture or background. */
    suspend fun uploadImage(
        accessToken: String,
        kind: ProfileImageKind,
        bytes: ByteArray,
        mime: String,
    ): Outcome<Unit> =
        http
            .send(
                TransportRequest(
                    method = "POST",
                    url = "$base/me/${kind.route}",
                    headers = baseHeaders() + ("Authorization" to "Bearer $accessToken") + ("Content-Type" to mime),
                    bodyBytes = bytes,
                    timeoutMillis = UPLOAD_TIMEOUT_MILLIS,
                ),
                bodyExpected = false,
            ).toUnit()

    /** Takes the profile picture or background down. */
    suspend fun removeImage(
        accessToken: String,
        kind: ProfileImageKind,
    ): Outcome<Unit> =
        http
            .send(
                TransportRequest("DELETE", "$base/me/${kind.route}", baseHeaders() + ("Authorization" to "Bearer $accessToken")),
                bodyExpected = false,
            ).toUnit()

    /** Unlinks the Discord account. */
    suspend fun discordUnlink(accessToken: String): Outcome<Unit> = post("$base/discord/unlink", accessToken, "{}").toUnit()

    private suspend fun post(
        url: String,
        accessToken: String,
        body: String,
    ): Outcome<JsonObject> =
        http.send(
            TransportRequest(
                "POST",
                url,
                baseHeaders() + ("Authorization" to "Bearer $accessToken") + ("Content-Type" to "application/json"),
                body,
            ),
            bodyExpected = false,
        )

    private fun Outcome<JsonObject>.toUnit(): Outcome<Unit> =
        when (this) {
            is Outcome.Failure -> this
            is Outcome.Success -> Outcome.Success(Unit)
        }

    private fun baseHeaders(): Map<String, String> = mapOf("User-Agent" to userAgent, "Accept" to "application/json")
}

internal fun parseProfile(root: JsonObject): AccountProfile? {
    val user = root["user"].asObject() ?: return null
    val id = user.text("id")?.takeIf(String::isNotBlank) ?: return null
    val username = user.text("username") ?: return null
    return AccountProfile(
        id = id,
        email = user.text("email").orEmpty(),
        username = username,
        displayName = user.text("displayName")?.takeIf(String::isNotBlank) ?: username,
        bio = user.text("bio").orEmpty(),
        role = user["role"].asObject()?.let(::parseRole),
        tags = (user["tags"] as? JsonArray).orEmpty().mapNotNull { parseTag(it.asObject()) },
        verified = user.flag("verified") ?: false,
        accent = user.text("accent").orEmpty(),
        avatarUrl = user.text("avatarUrl").orEmpty(),
        bannerUrl = user.text("bannerUrl")?.takeIf(String::isNotBlank),
        patreonLabel = user["patreon"].asObject()?.text("label"),
        advancedContentUnlocked = user.flag("advancedContentUnlocked") ?: false,
        discordLinked = root.flag("discordLinked") ?: false,
        rank = root["rank"].asObject()?.let(::parseRank),
        canAnimate = user.flag("canAnimate") ?: false,
    )
}

private fun parseRole(role: JsonObject): AccountRole? {
    val key = role.text("key") ?: return null
    return AccountRole(key, role.text("label") ?: key, role.text("description").orEmpty())
}

private fun parseTag(tag: JsonObject?): AccountTag? {
    val key = tag?.text("key") ?: return null
    return AccountTag(key, tag.text("label") ?: key, tag.text("description").orEmpty())
}

private fun parseRank(rank: JsonObject): AccountRank? {
    val level = rank.small("level") ?: return null
    val progress = rank["progress"].asObject()
    return AccountRank(
        level = level,
        xp = rank.small("xp") ?: 0,
        percent = progress?.decimal("percent") ?: 0.0,
        milestoneName = rank["milestone"].asObject()?.text("name"),
    )
}

/** What the register call answered, before a session is made from it. */
internal sealed interface RegisterAnswer {
    data class Session(
        val accessToken: String,
        val refreshToken: String,
    ) : RegisterAnswer

    data class Pending(
        val email: String,
    ) : RegisterAnswer

    data class Invalid(
        val errors: RegisterFieldErrors,
    ) : RegisterAnswer
}

private const val UPLOAD_TIMEOUT_MILLIS = 120_000L
private const val REFUSED_INVALID = 400
private const val REFUSED_TAKEN = 409

/** The keys the site writes a refusal in. */
private val MESSAGE_KEYS = listOf("error", "message", "msg")

private fun parseRegisterErrors(errors: JsonObject): RegisterFieldErrors =
    RegisterFieldErrors(
        email = errors.text("email"),
        username = errors.text("username"),
        password = errors.text("password"),
        passwordConfirm = errors.text("passwordConfirm"),
        form = errors.text("form"),
    )
