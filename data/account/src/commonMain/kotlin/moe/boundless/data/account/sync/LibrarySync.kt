package moe.boundless.data.account.sync

import moe.boundless.core.common.Outcome

/** What a library sync does. Push sends this device's titles to the cloud, Pull brings the cloud's titles here. */
public enum class SyncAction {
    /** Adds or updates every title of this device in the cloud, and retires the ones the reader removed here. */
    PushMerge,

    /** Makes the cloud match this device: pushes every title, then retires the cloud titles this device does not have. */
    PushReplace,

    /** Adds the titles of the cloud that this device lacks and takes the cloud's newer rows. A title another device removed goes too. */
    PullMerge,

    /** Makes this device match the cloud: adds its titles, then removes the ones the cloud does not have. */
    PullReplace,
}

/** What a finished sync did, in titles. */
public data class SyncReport(
    val action: SyncAction,
    /** Titles written to the cloud. */
    val pushed: Int = 0,
    /** Titles added on this device. */
    val added: Int = 0,
    /** Titles already here that took a newer row from the cloud. */
    val updated: Int = 0,
    /** Titles retired from the cloud (a removal here, or a Push Replace) or removed here (a removal elsewhere, or a Pull Replace). */
    val removed: Int = 0,
    /** Shelves written to the cloud, or created on this device. */
    val shelves: Int = 0,
    /** History rows and finished chapters written to the cloud, or changed on this device. */
    val history: Int = 0,
)

/**
 * Syncs the saved titles of this device with the reader's account on boundless.moe. A call needs a signed in reader and a
 * working connection and returns the server's own words when it cannot finish. Every call is safe to repeat. A Replace never
 * takes anything away until the titles it needs from the other side have arrived, so a call that fails halfway leaves more than
 * it found, never less.
 */
public interface LibrarySync {
    public suspend fun run(action: SyncAction): Outcome<SyncReport>
}
