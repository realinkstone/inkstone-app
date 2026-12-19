package moe.boundless.data.sources.webview.challenge

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Decides when a failed security check is worth a popup that offers to finish it by hand in a browser: only while the app
 * is on screen, and not again for the same site within three minutes, so a screen full of failing sources shows one
 * dialog and not a stack.
 *
 * The origin it is given must come from an `AppError.Challenge`, which the source engine has already checked against the
 * source's allowed hosts, and never from text a script chose. An address from anywhere else would let a source pick which
 * site the reader is invited to open.
 *
 * Not thread safe: use it from the one thread that shows the popup, normally the main thread.
 */
public class RetryOfferPolicy internal constructor(
    private val cooldown: Duration,
    private val clock: Clock,
) {
    /** A policy with the three minute cooldown the app uses. */
    public constructor() : this(DEFAULT_COOLDOWN, Clock.System)

    private val lastOffered = mutableMapOf<String, Instant>()

    /**
     * True the first time for [origin] and again once the cooldown has passed, and notes that the offer was made. False
     * while the app is not visible ([appVisible] false) without noting anything, so an offer skipped in the background is
     * still made the next time the app is on screen.
     */
    public fun shouldOffer(
        origin: String,
        appVisible: Boolean,
    ): Boolean {
        if (!appVisible) return false
        val now = clock.now()
        val last = lastOffered[origin]
        if (last != null && now - last < cooldown) return false
        lastOffered[origin] = now
        return true
    }

    private companion object {
        val DEFAULT_COOLDOWN: Duration = 3.minutes
    }
}
