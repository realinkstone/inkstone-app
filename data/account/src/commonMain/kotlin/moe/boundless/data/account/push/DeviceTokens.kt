package moe.boundless.data.account.push

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.push.DevicePlatform
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.SUPABASE_URL
import moe.boundless.data.account.sync.percentEncode
import moe.boundless.data.account.sync.postgrestHeaders
import kotlin.time.Clock

private const val DEVICE_TOKENS = "$SUPABASE_URL/rest/v1/device_tokens"

/**
 * The push tokens of this reader's devices, kept in the `device_tokens` table the site's `send-push` function reads (the Flutter
 * `PushNotificationService`). A token is only worth keeping for a signed in account: every message is aimed at one.
 */
public interface DeviceTokens {
    /** Saves [token] for the signed in account, replacing a row with the same token. Does nothing, and succeeds, when nobody is signed in. */
    public suspend fun register(
        token: String,
        platform: DevicePlatform,
    ): Outcome<Unit>

    /** Removes [token], so the server stops sending to this device. Does nothing, and succeeds, when nobody is signed in. */
    public suspend fun remove(token: String): Outcome<Unit>
}

internal class DefaultDeviceTokens(
    private val accounts: AccountRepository,
    transport: HttpTransport,
    private val userAgent: String,
    private val clock: Clock,
) : DeviceTokens {
    private val http = JsonHttp(transport)

    override suspend fun register(
        token: String,
        platform: DevicePlatform,
    ): Outcome<Unit> {
        val who = signedIn() ?: return Outcome.Success(Unit)
        val row =
            buildJsonObject {
                put("token", token)
                put("user_id", who.userId)
                put("platform", platform.storedName)
                put("updated_at", clock.now().toString())
            }
        val request =
            TransportRequest(
                "POST",
                "$DEVICE_TOKENS?on_conflict=token",
                postgrestHeaders(who.token, userAgent) + ("Content-Type" to "application/json") +
                    ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                row.toString(),
            )
        return unit(http.send(request, bodyExpected = false))
    }

    override suspend fun remove(token: String): Outcome<Unit> {
        val who = signedIn() ?: return Outcome.Success(Unit)
        val request =
            TransportRequest(
                "DELETE",
                "$DEVICE_TOKENS?token=eq.${percentEncode(token)}",
                postgrestHeaders(who.token, userAgent) + ("Prefer" to "return=minimal"),
            )
        return unit(http.send(request, bodyExpected = false))
    }

    private class Who(
        val token: String,
        val userId: String,
    )

    private suspend fun signedIn(): Who? {
        val session = (accounts.state.value as? AccountState.SignedIn)?.session
        if (session == null || !session.isSignedIn) return null
        return Who(accounts.accessToken() ?: return null, session.userId)
    }

    private fun unit(outcome: Outcome<kotlinx.serialization.json.JsonObject>): Outcome<Unit> =
        when (outcome) {
            is Outcome.Failure -> outcome
            is Outcome.Success -> Outcome.Success(Unit)
        }
}
