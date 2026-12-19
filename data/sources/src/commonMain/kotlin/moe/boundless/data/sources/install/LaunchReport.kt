package moe.boundless.data.sources.install

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the silent update at launch changed, for the reader to see on the Sources screen. Only changes are reported: a
 * sweep that found everything current, or could not reach a repository, leaves nothing to say.
 */
public data class LaunchReport(
    /** Sources reinstalled at launch, summed over the launches the reader has not dismissed. */
    val updated: Int,
    /** Source id to the host patterns an update newly allowed, as in [UpdateSweepResult.widenedHostsBySource]. */
    val widenedHostsBySource: Map<String, WidenedHosts>,
)

/**
 * The launch update's report, kept until dismissed. The Sources screen shows it, so an update that widened a source's host
 * access during the silent sweep is never lost behind a later "up to date".
 */
public interface LaunchReports {
    /** The report the reader has not dismissed, or null. */
    public val report: Flow<LaunchReport?>

    /** Forgets the report. */
    public suspend fun dismiss()
}

/** The report of one sweep, or null when it changed nothing worth telling. */
internal fun UpdateSweepResult.toLaunchReport(): LaunchReport? =
    if (updated == 0 &&
        widenedHostsBySource.isEmpty()
    ) {
        null
    } else {
        LaunchReport(updated, widenedHostsBySource)
    }

/**
 * Two reports in one: counts add up, and a source that widened twice lists every host once, in the order it was seen, under
 * the later name. The match is by id, so two sources with one name stay two entries.
 */
internal operator fun LaunchReport.plus(other: LaunchReport): LaunchReport {
    val merged = widenedHostsBySource.toMutableMap()
    for ((id, later) in other.widenedHostsBySource) {
        val earlier = merged[id]?.hosts.orEmpty()
        merged[id] = WidenedHosts(later.sourceName, (earlier + later.hosts).distinct())
    }
    return LaunchReport(updated + other.updated, merged)
}

@Serializable
private class StoredWidenedHosts(
    val name: String,
    val hosts: List<String>,
)

@Serializable
private class StoredLaunchReport(
    val updated: Int,
    val widened: Map<String, StoredWidenedHosts>,
)

private val reportJson = Json { ignoreUnknownKeys = true }

internal fun LaunchReport.encode(): String =
    reportJson.encodeToString(
        StoredLaunchReport(updated, widenedHostsBySource.mapValues { StoredWidenedHosts(it.value.sourceName, it.value.hosts) }),
    )

/** The report a text holds, or null for text that is not one: a damaged preference never throws. */
internal fun decodeLaunchReport(text: String): LaunchReport? =
    try {
        reportJson.decodeFromString<StoredLaunchReport>(text).let { stored ->
            LaunchReport(stored.updated, stored.widened.mapValues { WidenedHosts(it.value.name, it.value.hosts) })
        }
    } catch (ignored: IllegalArgumentException) {
        // SerializationException is an IllegalArgumentException: any text that is not a stored report ends up here.
        null
    }
