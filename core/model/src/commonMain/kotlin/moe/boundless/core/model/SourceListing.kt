package moe.boundless.core.model

/** One source as a repository lists it, before it is installed. */
public data class SourceListing(
    val id: String,
    val name: String,
    val version: String,
    val medium: SourceMedium,
    val description: String?,
    val capabilities: List<String>,
    val website: String?,
    val iconUrl: String?,
    val contentRating: SourceContentRating,
    val language: String?,
    /** Lowercase hex SHA-256 of the source's code as the repository declares it, or null when unverified. */
    val sha256: String?,
    /** Hosts the source may reach: an exact hostname, or a leading `*.` for a host's subdomains. */
    val hosts: List<String>,
    val settingsSchema: List<SettingsField>,
)

/** Drops restricted listings unless [showAdultSources], so a browser only offers what the reader enabled. */
public fun List<SourceListing>.visible(showAdultSources: Boolean): List<SourceListing> =
    if (showAdultSources) {
        this
    } else {
        filter {
            it.contentRating !=
                SourceContentRating.Restricted
        }
    }

/** Orders listings safe first, then mature, then restricted, alphabetically by name within each group. */
public fun List<SourceListing>.sortedForBrowsing(): List<SourceListing> =
    sortedWith(
        compareBy<SourceListing> {
            it.contentRating
        }.thenBy { it.name.lowercase() },
    )
