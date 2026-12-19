package moe.boundless.data.sources.backup

/** How the installs of one [SourcesBackup.install] run ended. Every id that was tried is in exactly one count. */
public data class InstallCounts(
    /** Sources installed. */
    val installed: Int = 0,
    /** Ids that no saved repository lists, so there was nothing to install. */
    val notFound: Int = 0,
    /** Sources the installer refused on purpose: a restricted source while restricted content is locked. */
    val refused: Int = 0,
    /** Sources that could not be installed: a repository that could not be read, a failed download or checksum, a storage error. */
    val failed: Int = 0,
) {
    /** The ids that were tried. */
    val attempted: Int get() = installed + notFound + refused + failed
}
