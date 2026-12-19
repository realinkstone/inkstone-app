package moe.boundless.data.sources.fakes

import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium

/** A repository listing with sensible defaults, so a test names only what it cares about. */
internal fun sourceListing(
    id: String = "ext",
    name: String = id,
    version: String = "1.0.0",
    sha256: String? = null,
    hosts: List<String> = emptyList(),
    contentRating: SourceContentRating = SourceContentRating.Safe,
) = SourceListing(
    id = id,
    name = name,
    version = version,
    medium = SourceMedium.Comics,
    description = null,
    capabilities = emptyList(),
    website = null,
    iconUrl = null,
    contentRating = contentRating,
    language = null,
    sha256 = sha256,
    hosts = hosts,
    settingsSchema = emptyList(),
)

/** An installed source with sensible defaults. */
internal fun installedSource(
    id: String = "ext",
    name: String = id,
    version: String = "1.0.0",
    hosts: List<String> = emptyList(),
    allowAllHosts: Boolean = false,
) = InstalledSource(
    id = id,
    name = name,
    version = version,
    repoUrl = "https://example.com/repo",
    medium = SourceMedium.Comics,
    description = null,
    website = null,
    iconUrl = null,
    rating = SourceContentRating.Safe,
    language = null,
    sha256 = null,
    hosts = hosts,
    settingsSchema = emptyList(),
    allowAllHosts = allowAllHosts,
)
