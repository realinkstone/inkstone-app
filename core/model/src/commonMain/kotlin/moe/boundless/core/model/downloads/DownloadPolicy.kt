package moe.boundless.core.model.downloads

import moe.boundless.core.model.reader.NetworkClass
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Whether a queued chapter may start now, and why not when it may not. */
public enum class DownloadGate {
    Allow,
    AskCellular,
    BlockedCellular,
    BlockedWifiOnly,
}

/** The pure rules of the download queue (the Flutter `download_policy.dart`): the network gate, the retry waits, the hold order. */
public object DownloadPolicy {
    /** The longest wait a server's Retry-After may impose on a download. */
    public val MAX_RETRY_AFTER: Duration = 120.seconds

    /** The longest wait the doubling back off reaches without a Retry-After. */
    public val MAX_RETRY_BACKOFF: Duration = 60.seconds

    /** How long a source whose security check needs a person is set aside before its queued chapters try again. */
    public val CHALLENGE_HOLD: Duration = 5.minutes

    /** The ceiling on simultaneous page requests to one source. */
    public const val MAX_IN_FLIGHT_PER_SOURCE: Int = 12

    /** Consecutive chapters failing on the network before the queue pauses itself. */
    public const val TRANSPORT_FAILURE_PAUSE_THRESHOLD: Int = 3

    // The wait before each automatic retry of a failed chapter; the last one is every later retry's wait too.
    private val autoRetryDelays: List<Duration> = listOf(1.minutes, 5.minutes, 15.minutes, 1.hours, 3.hours, 6.hours)

    /** The longest wait before an automatic retry of a failed chapter. */
    public val MAX_AUTO_RETRY_DELAY: Duration = autoRetryDelays.last()

    /**
     * The gate for one queued chapter. [sessionOverride] (Download on Cellular This Session) only answers an Ask; Never and
     * Wi-Fi Only still hold. An unknown or offline link is not cellular, so only Wi-Fi Only for automatic downloads blocks it.
     */
    public fun gate(
        policy: MeteredPolicy,
        trigger: DownloadTrigger,
        network: NetworkClass,
        wifiOnlyAutomatic: Boolean = false,
        sessionOverride: Boolean = false,
    ): DownloadGate {
        if (trigger == DownloadTrigger.Automatic && wifiOnlyAutomatic &&
            (network == NetworkClass.Cellular || network == NetworkClass.None)
        ) {
            return DownloadGate.BlockedWifiOnly
        }
        if (network != NetworkClass.Cellular) return DownloadGate.Allow
        return when (policy) {
            MeteredPolicy.Allow -> DownloadGate.Allow
            MeteredPolicy.Ask -> if (sessionOverride) DownloadGate.Allow else DownloadGate.AskCellular
            MeteredPolicy.Never -> DownloadGate.BlockedCellular
        }
    }

    /** The hold to show when several differ: the one the reader can answer first. */
    public fun strongestHold(holds: Collection<DownloadGate>): DownloadGate =
        listOf(DownloadGate.AskCellular, DownloadGate.BlockedCellular, DownloadGate.BlockedWifiOnly).firstOrNull { it in holds }
            ?: DownloadGate.Allow

    /**
     * The wait before retry [attempt] (1 is the first). A server's Retry-After wins over the doubling back off, capped at
     * [MAX_RETRY_AFTER]; the doubling starts at [base] and stops at [MAX_RETRY_BACKOFF].
     */
    public fun retryDelay(
        attempt: Int,
        base: Duration,
        serverRetryAfter: Duration? = null,
    ): Duration {
        if (serverRetryAfter != null) return minOf(serverRetryAfter, MAX_RETRY_AFTER)
        val steps = (attempt - 1).coerceIn(0, MAX_DOUBLINGS)
        return minOf(base * (1 shl steps), MAX_RETRY_BACKOFF)
    }

    /**
     * A network drop, a timeout, a 408, a 429 or a 5xx is worth another attempt, and a chapter that failed this way is worth trying again
     * later. [statusCode] is null for a failure with no response.
     */
    public fun isRetryable(statusCode: Int?): Boolean =
        statusCode == null || statusCode == REQUEST_TIMEOUT || statusCode == TOO_MANY_REQUESTS || statusCode >= SERVER_ERROR

    /**
     * The wait before automatic retry [attempt] (1 is the first) of a failed chapter: 1 minute, 5 minutes, 15 minutes, 1 hour, 3 hours,
     * then 6 hours for that retry and every later one.
     */
    public fun autoRetryDelay(attempt: Int): Duration = autoRetryDelays[(attempt - 1).coerceIn(0, autoRetryDelays.lastIndex)]

    /**
     * What to do with a chapter that just failed in a way trying again can fix. [attemptsSoFar] is the automatic retries already made or
     * waiting; once [attemptLimit] of them are spent the chapter gives up. A failure with no link to the network ([offline]) spends
     * nothing: the same retry waits for the link and runs as soon as it is back.
     */
    public fun autoRetryPlan(
        attemptsSoFar: Int,
        attemptLimit: Int,
        nowEpochMillis: Long,
        offline: Boolean = false,
    ): AutoRetryPlan {
        val spent = attemptsSoFar.coerceAtLeast(0)
        if (offline) return AutoRetryPlan.Wait(spent.coerceAtLeast(1), nowEpochMillis)
        if (spent >= attemptLimit) return AutoRetryPlan.GiveUp(spent)
        val attempt = spent + 1
        return AutoRetryPlan.Wait(attempt, nowEpochMillis + autoRetryDelay(attempt).inWholeMilliseconds)
    }

    /**
     * Retry-After as a delay: whole seconds, or an HTTP date measured against [nowEpochMillis]. Capped at [MAX_RETRY_AFTER], zero for a
     * date already past, null when the header is missing or unreadable.
     */
    public fun parseRetryAfter(
        value: String?,
        nowEpochMillis: Long,
    ): Duration? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val delay =
            raw.toLongOrNull()?.seconds
                ?: HttpDate.parse(raw)?.let { (it - nowEpochMillis).milliseconds }
                ?: return null
        if (delay.isNegative()) return Duration.ZERO
        return minOf(delay, MAX_RETRY_AFTER)
    }

    private const val MAX_DOUBLINGS = 16
    private const val REQUEST_TIMEOUT = 408
    private const val TOO_MANY_REQUESTS = 429
    private const val SERVER_ERROR = 500
}

/** Reads the fixed format of an HTTP date, `Sun, 06 Nov 1994 08:49:37 GMT`, the one a Retry-After uses. */
internal object HttpDate {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** The epoch milliseconds of [text], or null when it is not in that format. */
    fun parse(text: String): Long? {
        val parts =
            text
                .substringAfter(',')
                .trim()
                .split(' ')
                .filter { it.isNotEmpty() }
        if (parts.size < DATE_PARTS) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = months.indexOf(parts[1]).takeIf { it >= 0 } ?: return null
        val year = parts[2].toIntOrNull() ?: return null
        val clock = parts[3].split(':').map { it.toIntOrNull() ?: return null }
        if (clock.size != CLOCK_PARTS) return null
        val days = daysFromCivil(year, month + 1, day)
        return ((days * HOURS + clock[0]) * MINUTES + clock[1]) * SECONDS * MILLIS + clock[2] * MILLIS
    }

    // Days since 1970-01-01 of a civil date (Howard Hinnant's algorithm).
    private fun daysFromCivil(
        year: Int,
        month: Int,
        day: Int,
    ): Long {
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - ERA_YEARS + 1) / ERA_YEARS
        val yearOfEra = y - era * ERA_YEARS
        val shifted = if (month > 2) month - 3 else month + 9
        val dayOfYear = (153 * shifted + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era.toLong() * DAYS_PER_ERA + dayOfEra - EPOCH_SHIFT
    }

    private const val DATE_PARTS = 4
    private const val CLOCK_PARTS = 3
    private const val ERA_YEARS = 400
    private const val DAYS_PER_ERA = 146_097
    private const val EPOCH_SHIFT = 719_468
    private const val HOURS = 24L
    private const val MINUTES = 60L
    private const val SECONDS = 60L
    private const val MILLIS = 1000L
}
