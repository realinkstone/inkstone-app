package moe.boundless.data.account.tracking

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.tracking.TrackerAccount
import moe.boundless.core.model.tracking.TrackerId

/** The reader's tracker accounts and title links, as the Boundless Server holds them, so a connection made on one device is on every device. */
public data class TrackingSnapshot(
    val accounts: List<TrackerAccount>,
    val links: List<TrackingLink>,
)

/**
 * The server side of tracking: the `tracking_accounts` and `tracking_links` tables of the reader's own rows, and the edge functions
 * that exchange an OAuth code for the trackers that keep a secret (AniList, Shikimori, Bangumi). Every call needs a signed in
 * account and answers [moe.boundless.core.common.AppError.InvalidInput] with a sentence when there is none.
 */
public interface TrackingCloud {
    /** Whether an account is signed in now, so tracking is possible at all. */
    public fun isSignedIn(): Boolean

    public suspend fun load(): Outcome<TrackingSnapshot>

    /** The row of one tracker, read again from the server (another device may have rotated its token), or null when there is none. */
    public suspend fun account(tracker: TrackerId): Outcome<TrackerAccount?>

    public suspend fun saveAccount(account: TrackerAccount): Outcome<Unit>

    /** Marks the tracker's token as refused, so every device asks the reader to connect again. */
    public suspend fun markNeedsReauth(tracker: TrackerId): Outcome<Unit>

    /** Removes the account and every link of that tracker. */
    public suspend fun removeTracker(tracker: TrackerId): Outcome<Unit>

    public suspend fun saveLink(link: TrackingLink): Outcome<Unit>

    public suspend fun removeLink(
        series: SeriesRef,
        tracker: TrackerId,
    ): Outcome<Unit>

    /**
     * Has the server exchange the redirect's [code] for [tracker] (AniList, Shikimori or Bangumi) and answers the account row it
     * wrote. The server holds the client secret, so the device never sees it.
     */
    public suspend fun exchangeCode(
        tracker: TrackerId,
        code: String,
    ): Outcome<TrackerAccount>
}
