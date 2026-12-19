package moe.boundless.data.sources.install

import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.hasUpdateFrom
import moe.boundless.core.model.hostMatchesPattern

/** What an update that dropped the whole allowlist is reported as: there is no finite list to name. */
internal const val ANY_HOST: String = "any host"

/** Whether [listing] is worth installing over [installed]. The rule is shared with the catalog screen: see [hasUpdateFrom]. */
internal fun hasUpdate(
    installed: InstalledSource,
    listing: SourceListing,
): Boolean = installed.hasUpdateFrom(listing)

/**
 * The host patterns [next] can reach that [previous] could not, by [hostMatchesPattern], so a reordered or already
 * covered pattern is never mistaken for a widening. A [previous] list that was empty is unrestricted already, so nothing
 * can widen. A non empty [previous] with an empty [next] dropped the allowlist, which is more access than any finite
 * list, and is reported as [ANY_HOST].
 */
internal fun newlyAllowedHosts(
    previous: List<String>,
    next: List<String>,
): List<String> {
    if (previous.isEmpty()) return emptyList()
    if (next.isEmpty()) return listOf(ANY_HOST)
    return next.filter { host -> previous.none { pattern -> hostMatchesPattern(pattern, host) } }
}
