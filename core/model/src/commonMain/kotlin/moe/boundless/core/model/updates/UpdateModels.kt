package moe.boundless.core.model.updates

/** A file attached to a release: its [name], the [url] it downloads from and its [size] in bytes. */
public data class UpdateAsset(
    val name: String,
    val url: String,
    val size: Long,
)

/** A newer release of the app: its [version], the page where it can be had and the files attached to it. */
public data class UpdateInfo(
    val version: String,
    val releaseUrl: String,
    val assets: List<UpdateAsset> = emptyList(),
)

/** How a check for a newer release ended. */
public enum class AppUpdateStatus {
    Available,
    UpToDate,
    Failed,
}

/** The answer of a check: [update] is set exactly when [status] is [AppUpdateStatus.Available]. */
public data class UpdateCheckResult(
    val status: AppUpdateStatus,
    val update: UpdateInfo? = null,
) {
    public companion object {
        /** The release could not be read. */
        public val Failed: UpdateCheckResult = UpdateCheckResult(AppUpdateStatus.Failed)

        /** The running version is the newest. */
        public val UpToDate: UpdateCheckResult = UpdateCheckResult(AppUpdateStatus.UpToDate)
    }
}

/** Reading release tags and comparing versions (the Flutter `releaseVersionFromTag` and `GithubUpdateChecker.isNewer`). */
public object ReleaseVersions {
    private val tagPrefix = Regex("^(release-)?v")
    private const val PARTS = 3

    /** A release tag such as `release-v3.0.2` or `v3.0.2` as the bare version. */
    public fun fromTag(tag: String): String = tag.replaceFirst(tagPrefix, "")

    /** Whether [candidate] is newer than [current], comparing major, minor and patch. A part that is not a number reads as 0. */
    public fun isNewer(
        candidate: String,
        current: String,
    ): Boolean {
        val newer = parts(candidate)
        val running = parts(current)
        for (index in 0 until PARTS) {
            if (newer[index] > running[index]) return true
            if (newer[index] < running[index]) return false
        }
        return false
    }

    // The leading digits of each of the first three dot separated parts, so "3.4.0+155" and "3.4.0-beta" both read 3, 4, 0.
    private fun parts(version: String): IntArray {
        val split = version.split('.')
        return IntArray(PARTS) { index -> split.getOrNull(index)?.takeWhile { it in '0'..'9' }?.toIntOrNull() ?: 0 }
    }
}
