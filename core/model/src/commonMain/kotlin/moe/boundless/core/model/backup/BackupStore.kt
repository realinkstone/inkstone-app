package moe.boundless.core.model.backup

/** How a Flutter preference store travels in a backup file. */
public enum class StorePolicy {
    /** The blob is written and replaces the store on restore. */
    Included,

    /** The store merges the blob in by id and timestamp, so a stale file never overwrites what the reader wrote. */
    MergeById,

    /** Never in a file. A blob that arrives under such a key is ignored. */
    DeviceLocal,
}

/** One store of the Flutter app that travels: its persistence [key], the [section] it is filed under and its [policy]. */
public data class BackupStore(
    val key: String,
    val section: BackupSectionId,
    val policy: StorePolicy = StorePolicy.Included,
)
