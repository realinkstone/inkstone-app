package moe.boundless.feature.sources.home.support

import moe.boundless.data.sources.install.UpdateCheckOutcome
import moe.boundless.data.sources.install.UpdateSweepResult
import moe.boundless.data.sources.install.WidenedHosts

/** What checking one source found, as the Dart snackbar worded it. English and not localized (design section 4). */
internal fun singleUpdateMessage(
    sourceName: String,
    outcome: UpdateCheckOutcome,
): String =
    when (outcome) {
        UpdateCheckOutcome.Updated -> "Updated $sourceName to the latest version."
        UpdateCheckOutcome.UpToDate -> "$sourceName is already up to date."
    }

/**
 * The summary of a sweep over every installed source, built like the Dart `_checkForUpdatesMessage`: nothing to do, or what
 * was updated and what could not be checked, then the sources whose update widened the hosts they may reach.
 */
internal fun updateSweepMessage(result: UpdateSweepResult): String {
    val parts = mutableListOf<String>()
    if (result.updated == 0 && result.failed == 0) {
        parts += "Everything is up to date."
    } else {
        if (result.updated > 0) {
            parts += if (result.updated == 1) "1 source updated." else "${result.updated} sources updated."
        }
        if (result.failed > 0) {
            parts += if (result.failed == 1) "1 source couldn't be checked." else "${result.failed} sources couldn't be checked."
        }
    }
    if (result.widenedHostsBySource.isNotEmpty()) {
        val named = result.widenedHostsBySource.inNameOrder().map { (_, widened) -> widened.named() }
        parts += "New host access granted: ${named.joinToString(", ")}."
    }
    return parts.joinToString(" ")
}

/**
 * The entries of a map keyed by source id in name order and then id order, so a report reads the same every time and two
 * sources that share a name stay two entries in a fixed order. Names compare ignoring case, then as written.
 */
internal fun Map<String, WidenedHosts>.inNameOrder(): List<Pair<String, WidenedHosts>> =
    entries
        .map { it.key to it.value }
        .sortedWith(
            compareBy<Pair<String, WidenedHosts>> { it.second.sourceName.lowercase() }
                .thenBy { it.second.sourceName }
                .thenBy { it.first },
        )

private fun WidenedHosts.named(): String = "$sourceName (${hosts.joinToString(", ")})"
