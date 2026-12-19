package moe.boundless.data.account.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.library.AccountStreak
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.JsonHttp
import moe.boundless.data.account.SUPABASE_URL
import moe.boundless.data.account.text
import moe.boundless.data.account.whole
import moe.boundless.data.library.AccountStreakSource

private const val STREAKS = "$SUPABASE_URL/rest/v1/reading_streaks"
private const val SET_ZONE = "$SUPABASE_URL/rest/v1/rpc/set_streak_timezone"

/**
 * The streak row of a reader as the server keeps it: a trigger on `reading_progress` counts it over every device, in the time zone
 * the reader's app saved, and a sweep ends it when the reader's day it lapsed on ends.
 */
internal fun parseStreakRow(row: JsonObject): AccountStreak =
    AccountStreak(
        current = row.whole("current_streak")?.toInt() ?: 0,
        longest = row.whole("longest_streak")?.toInt() ?: 0,
        lastReadEpochDay =
            row.text("last_read_date")?.let {
                runCatching { LocalDate.parse(it.take(DATE_LENGTH)).toEpochDays().toInt() }.getOrNull()
            },
    )

private const val DATE_LENGTH = 10

internal class DefaultAccountStreakSource(
    private val accounts: AccountRepository,
    transport: HttpTransport,
    private val userAgent: String,
    scope: CoroutineScope,
    /** The zone of this device, which the server counts the reader's days in. */
    private val zoneId: () -> String = { TimeZone.currentSystemDefault().id },
) : AccountStreakSource {
    private class Read(
        val userId: String,
        val streak: AccountStreak?,
    )

    private val http = JsonHttp(transport)
    private val read = MutableStateFlow<Read?>(null)

    // The reader and zone the server last took or refused this session, so a zone it will not take is not sent again at every read.
    private var sent: Pair<String, String>? = null

    // A streak read for one reader is never shown for another: it waits for its own read.
    override val streak: Flow<AccountStreak?> =
        combine(accounts.state, read) { state, last ->
            val reader = (state as? AccountState.SignedIn)?.session?.userId
            last?.takeIf { it.userId == reader }?.streak
        }.distinctUntilChanged()

    init {
        scope.launch {
            // The account can be signed in after the app started, and the streak is wanted the moment it is.
            runDetached(onFailure = {}) {
                accounts.state
                    .map { (it as? AccountState.SignedIn)?.session?.userId }
                    .distinctUntilChanged()
                    .filter { it != null }
                    .collect { refresh() }
            }
        }
    }

    override suspend fun refresh() {
        val userId = (accounts.state.value as? AccountState.SignedIn)?.session?.userId ?: return
        val token = accounts.accessToken() ?: return
        val url = "$STREAKS?select=current_streak,longest_streak,last_read_date,timezone&user_id=eq.${percentEncode(userId)}&limit=1"
        when (val answer = http.sendArray(TransportRequest("GET", url, postgrestHeaders(token, userAgent)))) {
            // Offline or refused: the last streak read stays, which is nearer the truth than a count made on one device.
            is Outcome.Failure -> {}

            is Outcome.Success -> {
                val row = answer.value.firstOrNull() as? JsonObject
                read.value = Read(userId, row?.let(::parseStreakRow))
                saveZone(token, userId, row?.text("timezone"))
            }
        }
    }

    // The server counts the reader's days in the zone it was told, so a new device, or a reader who moved, tells it. Best effort: the
    // streak shown does not wait on it, and a failure to reach the server is tried again at the next read.
    private suspend fun saveZone(
        token: String,
        userId: String,
        saved: String?,
    ) {
        val zone = zoneId()
        val key = userId to zone
        if (zone == saved || sent == key) return
        // Marked before it is sent, so two reads that overlap send it once.
        sent = key
        val request =
            TransportRequest(
                method = "POST",
                url = SET_ZONE,
                headers = postgrestHeaders(token, userAgent) + ("Content-Type" to "application/json"),
                body = buildJsonObject { put("p_timezone", zone) }.toString(),
            )
        val answer = http.send(request, bodyExpected = false)
        // A void function can answer with a bare null, which is no object but is a yes; only an unreachable server is worth retrying.
        val unreachable = answer is Outcome.Failure && (answer.error is AppError.Network || answer.error is AppError.Blocked)
        if (unreachable && sent == key) sent = null
    }
}
