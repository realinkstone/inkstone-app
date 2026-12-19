package moe.boundless.core.model

/**
 * A source installed on this device: what the repository listed when it was last installed or updated, plus the
 * reader's own switches. An update replaces the listing fields and always keeps the switches. The code itself is
 * stored apart and is never part of this type, so listing sources stays cheap.
 */
public data class InstalledSource(
    val id: String,
    val name: String,
    val version: String,
    val repoUrl: String,
    val medium: SourceMedium,
    val description: String?,
    val website: String?,
    val iconUrl: String?,
    /** The rating the repository declared. Replaced on every update, so it can never be edited. */
    val rating: SourceContentRating,
    val language: String?,
    /** Digest of the installed code as the repository declared it, used to spot a republish under the same version. */
    val sha256: String?,
    val hosts: List<String>,
    val settingsSchema: List<SettingsField>,
    /** False hides the source from browse and search without uninstalling it. */
    val enabled: Boolean = true,
    val pinned: Boolean = false,
    /** Treat every chapter read from this source as incognito. */
    val alwaysIncognito: Boolean = false,
    /** The reader's override that lets this source reach any host, ignoring [hosts]. */
    val allowAllHosts: Boolean = false,
    /** The reader's correction of [rating]. It changes gating and the badge, never the install lock. */
    val ratingOverride: SourceContentRating? = null,
    /** Feed ids shown first in the source's sectioned layout, most recently pinned first. */
    val pinnedFeedIds: List<String> = emptyList(),
    /**
     * A source that is part of the app, such as Local Files, not one installed from a repository. It carries the titles it holds like any
     * other, but it is never browsed, searched, checked for updates or listed among the installed sources, unless it is [browsable].
     */
    val builtIn: Boolean = false,
) {
    /** Browsed, searched, crawled and checked for updates: a source from a repository, or a server the reader added (Komga). */
    val browsable: Boolean get() = !builtIn || ServerSourceIds.isServer(id)

    /** What to show and gate on: the reader's override, else the rating the source declared. */
    val effectiveRating: SourceContentRating get() = ratingOverride ?: rating
}
