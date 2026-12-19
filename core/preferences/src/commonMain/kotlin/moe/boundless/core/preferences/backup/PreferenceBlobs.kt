package moe.boundless.core.preferences.backup

/**
 * The preference stores of this build that have an adapter. A key with no adapter (a store of the Flutter app Kotlin does not
 * have yet) travels through [RetainedBlobs] alone.
 *
 * An export writes [PreferenceBlob.read] of every adapter in the selected sections, then `RetainedBlobs.all()` for the keys
 * [blobFor] has no adapter for. A restore calls [PreferenceBlob.write] where [blobFor] has one and `RetainedBlobs.put` where
 * it has not. The novel marks (`novel_marks_store_v1`) are not here: they belong to `NovelMarksBackup` in `data/reader`.
 */
public interface PreferenceBlobs {
    /** Every adapter, in registry order. */
    public fun all(): List<PreferenceBlob>

    /** The adapter of the store under [key], or null when this build has none. */
    public fun blobFor(key: String): PreferenceBlob?
}

internal class DefaultPreferenceBlobs(
    private val blobs: List<PreferenceBlob>,
) : PreferenceBlobs {
    private val byKey: Map<String, PreferenceBlob> = blobs.associateBy { it.key }

    override fun all(): List<PreferenceBlob> = blobs

    override fun blobFor(key: String): PreferenceBlob? = byKey[key]
}
