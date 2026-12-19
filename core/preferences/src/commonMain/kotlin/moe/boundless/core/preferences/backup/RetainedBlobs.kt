package moe.boundless.core.preferences.backup

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome

/**
 * Whether this device has a PIN for the lock store under a key, which decides if a restored App Lock or Parental Controls
 * blob may keep its switches on (see [BlobSanitizer]). The lock slices bind the real answer; until they do, no device has one.
 */
public fun interface DevicePin {
    /** Whether the device has a PIN for the store under [storeKey]. */
    public suspend fun hasPin(storeKey: String): Boolean

    /** The answer of a build with no lock stores: no PIN anywhere. */
    public companion object {
        /** No device has a PIN. */
        public val None: DevicePin = DevicePin { false }
    }
}

/**
 * The part of a backup's preference blobs that this build has no field for (backup design 4.3): the unmapped fields of every
 * blob it has an adapter for, and the whole blob of a store it has none for. One small JSON object under one DataStore key, a
 * store key to its blob, so a later slice that adds an adapter reads its blob once and nothing was lost meanwhile.
 *
 * Nothing here applies a blob to anything. A blob under a device local key is ignored, a lock blob is sanitized as it goes in
 * ([BlobSanitizer]), and the size is bounded because the file is read whole at every start.
 */
public interface RetainedBlobs {
    /** The retained blob of [key], or null when there is none or the store cannot be read. */
    public suspend fun get(key: String): JsonObject?

    /** Every retained blob by store key, in key order. Empty when the store cannot be read. */
    public suspend fun all(): Map<String, JsonObject>

    /**
     * Keeps [blob] as the retained blob of [key], replacing the one there. An empty blob removes it. A blob under a device local
     * key is ignored.
     *
     * [exportedAtEpochMillis] is when the file the blob came from was written. For a store that merges by id and timestamp
     * (`StorePolicy.MergeById`) an existing blob is kept unless this one comes from a strictly newer file, so a stale file never
     * overwrites a newer one; a blob with no known time never replaces one. Other stores are replaced.
     */
    public suspend fun put(
        key: String,
        blob: JsonObject,
        exportedAtEpochMillis: Long? = null,
    ): Outcome<Unit>

    /** Forgets the retained blob of [key], once an adapter has taken it over. */
    public suspend fun remove(key: String): Outcome<Unit>

    /** The sizes a retained blob is held to. */
    public companion object {
        /** The longest encoded blob, in characters. */
        public const val MAX_BLOB_CHARS: Int = 1_048_576

        /** The longest encoded document of all blobs, in characters. */
        public const val MAX_TOTAL_CHARS: Int = 4_194_304

        /** Retained blobs held in memory, for tests of code that uses them. It follows the rules of the stored one. */
        public fun inMemory(pin: DevicePin = DevicePin.None): RetainedBlobs = StoredRetainedBlobs(MemoryRetainedStorage(), pin)
    }
}
