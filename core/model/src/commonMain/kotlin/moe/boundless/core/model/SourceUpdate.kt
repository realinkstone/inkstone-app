package moe.boundless.core.model

/**
 * Whether [listing] is worth installing over this source. A different version is always an update. A repository can also
 * republish the same version with different code, which a version check alone would never pick up, so a listing digest that
 * differs from the installed one counts too. An installed source with no digest (it predates the field) paired with a
 * listing that has one is a single reinstall that heals the missing digest: afterwards both sides carry the same one.
 *
 * A listing from another repository than the installed one ([listingRepoUrl] given and different) is never an update: it is a
 * different publisher's code under the same id, and installing it would hand over the source's saved logins and settings.
 *
 * The installer decides to update with this, and the catalog screen shows "Update" with it, so they cannot disagree.
 */
public fun InstalledSource.hasUpdateFrom(
    listing: SourceListing,
    listingRepoUrl: String? = null,
): Boolean {
    if (listingRepoUrl != null && !isFromRepo(listingRepoUrl)) return false
    return listing.version != version || (listing.sha256 != null && listing.sha256 != sha256)
}

/** Whether this source was installed from [repoUrl], ignoring case, surrounding whitespace and trailing slashes. */
public fun InstalledSource.isFromRepo(repoUrl: String): Boolean = sameRepoUrl(this.repoUrl, repoUrl)

private fun sameRepoUrl(
    a: String,
    b: String,
): Boolean = a.trim().trimEnd('/').equals(b.trim().trimEnd('/'), ignoreCase = true)
