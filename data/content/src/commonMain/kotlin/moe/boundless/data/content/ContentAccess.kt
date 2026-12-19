package moe.boundless.data.content

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.preferences.ContentPreferences
import kotlin.time.Clock

/**
 * The rules a screen resolves titles through, now and after every change to the settings, to being signed in, to Parental Controls
 * or to the clock crossing an edge of the reading window. A screen collects [rules] for as long as it is open, so a rule changed
 * in Settings applies to the grid underneath at once.
 */
public interface ContentAccess {
    /** The content rules now and after every change of a setting, of the sign in, of Parental Controls or of the reading window. */
    public val rules: Flow<ContentRules>
}

/** The rules as they are right now. For a one off decision, such as whether to start loading at all. */
public suspend fun ContentAccess.current(): ContentRules = rules.first()

internal class DefaultContentAccess(
    preferences: ContentPreferences,
    account: AccountGate,
    private val parental: Flow<ParentalSettings> = flowOf(ParentalSettings()),
    safety: Flow<SourceSafetySettings> = flowOf(SourceSafetySettings()),
    titleRatings: Flow<Map<String, ContentRating>> = flowOf(emptyMap()),
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ContentAccess {
    override val rules: Flow<ContentRules> =
        combine(
            preferences.settings,
            account.signedIn,
            limitsAndWindow(),
            safety,
            titleRatings,
        ) { settings, signedIn, (limits, open), hiding, raised ->
            ContentRules(settings, signedIn, limits, open, hiding, raised)
        }

    // The Parental Controls settings with whether the reading window is open, as one value, so a change to the hours never reaches a
    // screen with the old window. The window is re-read at each edge of it, so Browse closes at the minute the window does and not at
    // the next unrelated change. A window that never changes (hours off, or an empty window) is read once.
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun limitsAndWindow(): Flow<Pair<ParentalSettings, Boolean>> =
        parental.flatMapLatest { limits ->
            flow {
                var lastOpen: Boolean? = null
                while (true) {
                    val now = clock.now().toLocalDateTime(zone())
                    val minute = now.hour * MINUTES_PER_HOUR + now.minute
                    val open = limits.isWithinReadingHours(minute)
                    if (open != lastOpen) emit(limits to open)
                    lastOpen = open
                    val wait = limits.minutesToNextChange(minute) ?: return@flow
                    val intoMinute = now.second * MILLIS_PER_SECOND + now.nanosecond / NANOS_PER_MILLI
                    // A little past the edge, so the next read lands on the other side of it. The wait is cut to a minute and the
                    // clock read again: a delay does not count the time a device sleeps, and the zone may change meanwhile.
                    delay(minOf(wait * MILLIS_PER_MINUTE - intoMinute + EDGE_SLACK_MILLIS, MILLIS_PER_MINUTE))
                }
            }
        }

    private companion object {
        const val MINUTES_PER_HOUR = 60
        const val MILLIS_PER_SECOND = 1_000L
        const val MILLIS_PER_MINUTE = 60_000L
        const val NANOS_PER_MILLI = 1_000_000
        const val EDGE_SLACK_MILLIS = 50L
    }
}
