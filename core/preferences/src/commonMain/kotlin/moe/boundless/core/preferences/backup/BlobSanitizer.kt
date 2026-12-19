package moe.boundless.core.preferences.backup

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * The safety steps a blob goes through before it is stored (backup design 4.3 and 12), the Flutter `sanitizeRestore` of the
 * registry. A file can never lock the reader out of the app or leave a lockout timer behind:
 *
 * - The App Lock and Parental Controls blobs have their switches (`isEnabled`, `isReadingHoursEnabled`) forced off unless the
 *   device already has a PIN or the blob asks for a new one (`needsNewPin`).
 * - `failedAttempts` and `lockedUntilMillis` of those blobs are zeroed in every case.
 *
 * Every other blob passes through as it is.
 */
public object BlobSanitizer {
    private val lockKeys: Set<String> = setOf(StoreKeys.APP_LOCK, StoreKeys.PARENTAL_CONTROLS)
    private val switches: Set<String> = setOf("isEnabled", "isReadingHoursEnabled")
    private val lockout: Set<String> = setOf("failedAttempts", "lockedUntilMillis")

    /** Whether the blob under [key] is one whose sanitizing depends on the device having a PIN. */
    public fun dependsOnPin(key: String): Boolean = key in lockKeys

    /**
     * [blob] as it may be stored. [hasPin] says whether this device has a PIN for the store under [key]. A field the blob does
     * not have is not added, because a missing field already reads as off and zero.
     */
    public fun sanitized(
        key: String,
        blob: JsonObject,
        hasPin: Boolean,
    ): JsonObject {
        if (key !in lockKeys) return blob
        val switchesStay = hasPin || asksForNewPin(blob)
        return JsonObject(
            blob.mapValues { (name, value) ->
                when {
                    name in lockout -> JsonPrimitive(0)
                    name in switches && !switchesStay -> JsonPrimitive(false)
                    else -> value
                }
            },
        )
    }

    private fun asksForNewPin(blob: JsonObject): Boolean =
        (blob["needsNewPin"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
}
