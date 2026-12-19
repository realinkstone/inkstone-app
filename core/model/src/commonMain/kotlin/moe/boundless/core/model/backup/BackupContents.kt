package moe.boundless.core.model.backup

/**
 * What a backup file holds, as the inventory pass of the open step finds it. The pass keeps a payload key out of
 * [payloadSizes] when its value is not an array or an object, and reports no [storeKeys] when `stores` is not an object or
 * when a store's value is not an object. That is how a malformed value reads as absent.
 */
public data class BackupContents(
    /** Payload key to the number of elements of its array or entries of its object. */
    val payloadSizes: Map<String, Int> = emptyMap(),
    /** The keys of the `stores` entries whose value is an object. */
    val storeKeys: Set<String> = emptySet(),
) {
    /** Whether [payloadKey] holds a non empty array or object. */
    public fun hasContent(payloadKey: String): Boolean = (payloadSizes[payloadKey] ?: 0) > 0
}
