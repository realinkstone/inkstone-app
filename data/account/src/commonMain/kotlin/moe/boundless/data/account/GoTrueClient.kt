package moe.boundless.data.account

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import kotlin.time.Clock

/** The four auth calls of the Boundless Server (Supabase GoTrue): password grant, refresh grant, logout. Plain JSON over HTTP. */
internal class GoTrueClient(
    transport: HttpTransport,
    private val userAgent: String,
    private val clock: Clock,
    private val baseUrl: String = SUPABASE_URL,
    private val key: String = SUPABASE_PUBLISHABLE_KEY,
) {
    private val http = JsonHttp(transport)

    /** Signs in with [email] and [password]. [captchaToken] is the hCaptcha answer a person gave, or blank when none is asked for. */
    suspend fun passwordGrant(
        email: String,
        password: String,
        captchaToken: String,
    ): Outcome<AccountSession> {
        val body =
            buildJsonObject {
                put("email", email)
                put("password", password)
                if (captchaToken.isNotBlank()) {
                    put("gotrue_meta_security", buildJsonObject { put("captcha_token", captchaToken) })
                }
            }
        return grant("password", body, fallbackEmail = email)
    }

    /** Trades a refresh token for a new session. A refused token is [AppError.Http] with a 4xx status. */
    suspend fun refresh(
        refreshToken: String,
        fallbackEmail: String,
    ): Outcome<AccountSession> = grant("refresh_token", buildJsonObject { put("refresh_token", refreshToken) }, fallbackEmail)

    /** Ends this device's session on the server. Callers treat a failure as nothing to act on. */
    suspend fun logout(accessToken: String): Outcome<Unit> {
        val request =
            TransportRequest(
                method = "POST",
                url = "$baseUrl/auth/v1/logout?scope=local",
                headers = headers(json = true) + ("Authorization" to "Bearer $accessToken"),
                body = "{}",
            )
        return when (val sent = http.send(request, bodyExpected = false)) {
            is Outcome.Failure -> sent
            is Outcome.Success -> Outcome.Success(Unit)
        }
    }

    private suspend fun grant(
        type: String,
        body: JsonObject,
        fallbackEmail: String,
    ): Outcome<AccountSession> {
        val request = TransportRequest("POST", "$baseUrl/auth/v1/token?grant_type=$type", headers(json = true), body.toString())
        return when (val sent = http.send(request)) {
            is Outcome.Failure -> sent
            is Outcome.Success -> readSession(sent.value, fallbackEmail)
        }
    }

    private fun readSession(
        root: JsonObject,
        fallbackEmail: String,
    ): Outcome<AccountSession> {
        val access = root.text("access_token")
        val refresh = root.text("refresh_token")
        val user = root["user"].asObject()
        val userId = user?.text("id")
        if (user == null || access.isNullOrBlank() || refresh.isNullOrBlank() || userId.isNullOrBlank()) {
            return Outcome.Failure(AppError.Parse("The sign in answer could not be read."))
        }
        val now = clock.now().epochSeconds
        val expiresAt = root.whole("expires_at") ?: (now + (root.whole("expires_in") ?: DEFAULT_LIFETIME_SECONDS))
        return Outcome.Success(
            AccountSession(
                accessToken = access,
                refreshToken = refresh,
                expiresAtEpochSeconds = expiresAt,
                userId = userId,
                email = user.text("email")?.takeIf(String::isNotBlank) ?: fallbackEmail,
                isAnonymous = user.flag("is_anonymous") ?: false,
            ),
        )
    }

    private fun headers(json: Boolean): Map<String, String> =
        buildMap {
            put("apikey", key)
            put("User-Agent", userAgent)
            put("Accept", "application/json")
            if (json) put("Content-Type", "application/json")
        }
}
