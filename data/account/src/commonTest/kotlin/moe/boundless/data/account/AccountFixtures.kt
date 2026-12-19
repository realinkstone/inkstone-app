package moe.boundless.data.account

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.security.SecretStore
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.time.Instant

internal const val NOW_SECONDS = 1_000_000L

internal const val TOKEN_URL = "$SUPABASE_URL/auth/v1/token"
internal const val LOGOUT_URL = "$SUPABASE_URL/auth/v1/logout?scope=local"
internal const val ME_URL = "$ACCOUNT_API/me"
internal const val RESOLVE_URL = "$ACCOUNT_API/resolve-identifier"
internal const val REDEEM_URL = "$ACCOUNT_API/advanced-content/redeem"
internal const val LINK_CODE_URL = "$ACCOUNT_API/discord/link-code"
internal const val UNLINK_URL = "$ACCOUNT_API/discord/unlink"

internal fun grantJson(
    access: String = "access-1",
    refresh: String = "refresh-1",
    expiresAt: Long = NOW_SECONDS + 3_600,
    email: String? = "ann@example.com",
    anonymous: Boolean = false,
): String =
    """{"access_token":"$access","token_type":"bearer","expires_in":3600,"expires_at":$expiresAt,"refresh_token":"$refresh",""" +
        """"user":{"id":"u1","is_anonymous":$anonymous${email?.let { ""","email":"$it"""" } ?: ""}}}"""

internal const val ME_JSON = """{"user":{"id":"u1","email":"ann@example.com","username":"ann","displayName":"Ann","bio":"hi",
  "role":{"key":"creator","label":"Creator","description":"Makes things","glyph":"x","toneKey":"gold","className":"c"},
  "tags":[{"key":"early","label":"Early","description":"Joined early","glyph":"g","toneHex":"#fff","treatment":"t","className":"c"},{"nokey":1}],
  "verified":true,"accent":"#7c5cff","avatarUrl":"https://x/a.png","bannerUrl":null,"canAnimate":true,
  "patreon":{"tier":"2","label":"Supporter"},"advancedContentUnlocked":true,"unknown":[1]},
  "rank":{"discordId":"d","username":"ann","xp":420,"level":7,"messages":9,"progress":{"level":7,"xp":420,"into":20,"span":80,"remaining":60,"percent":25.5,"capped":false},
  "milestone":{"level":5,"name":"Regular","color":1}},"discordLinked":true}"""

internal fun session(
    expiresAt: Long = NOW_SECONDS + 3_600,
    refresh: String = "refresh-1",
    anonymous: Boolean = false,
    email: String = "ann@example.com",
): AccountSession = AccountSession("access-1", refresh, expiresAt, "u1", email, anonymous)

internal fun clock(): FakeClock = FakeClock(Instant.fromEpochSeconds(NOW_SECONDS))

internal fun response(
    body: String,
    status: Int = 200,
    headers: Map<String, String> = emptyMap(),
): Outcome<TransportResponse> = FakeHttpTransport.ok(body, status, headers)

internal val TransportRequest.path: String get() = url.substringBefore('?')

internal val TransportRequest.grant: String? get() = url.substringAfter("grant_type=", "").ifEmpty { null }

/** A [SecretStore] in memory. [failWrites] makes every write refuse, as a locked keychain does. */
internal class MemorySecretStore(
    var failWrites: Boolean = false,
) : SecretStore {
    val values: MutableMap<String, String> = mutableMapOf()

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> =
        if (failWrites) {
            Outcome.Failure(AppError.Storage("The keychain is locked."))
        } else {
            values[key] = value
            Outcome.Success(Unit)
        }

    override suspend fun get(key: String): Outcome<String?> = Outcome.Success(values[key])

    override suspend fun remove(key: String): Outcome<Unit> {
        values.remove(key)
        return Outcome.Success(Unit)
    }

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> {
        values.keys.removeAll { it.startsWith(prefix) }
        return Outcome.Success(Unit)
    }
}

/** An [AdvancedContentSink] that remembers every value it was given. */
internal class RecordingSink : AdvancedContentSink {
    val values: MutableList<Boolean> = mutableListOf()

    override suspend fun set(unlocked: Boolean) {
        values += unlocked
    }
}

/** The repository over a fake transport that [handler] answers, a memory store and a clock the test can move. */
internal class AccountRig(
    handler: suspend (TransportRequest) -> Outcome<TransportResponse>,
) {
    val transport = FakeHttpTransport(handler)
    val secrets = MemorySecretStore()
    val clock = clock()
    val sink = RecordingSink()
    val repository: AccountRepository =
        DefaultAccountRepository(
            auth = GoTrueClient(transport, "Test/1.0", clock),
            api = AccountApi(transport, "Test/1.0"),
            store = SessionStore(secrets),
            clock = clock,
            advancedContent = sink,
        )
}
