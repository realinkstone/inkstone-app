package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId

internal class DataStoreTrackAutomationPreferences(
    private val store: DataStore<Preferences>,
) : TrackAutomationPreferences {
    // Other keys share this file, so without this an unrelated write would wake the sweep.
    override val settings: Flow<TrackAutomationSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (TrackAutomationSettings) -> TrackAutomationSettings) {
        store.edit { preferences ->
            val current = preferences.toSettings()
            val next = change(current)
            if (next.autoLink != current.autoLink) preferences[AUTO_LINK] = next.autoLink.map { it.storedName }.toSet()
            if (next.autoStatus != current.autoStatus) preferences[AUTO_STATUS] = next.autoStatus.map { it.storedName }.toSet()
            if (next.autoStatusSince != current.autoStatusSince) {
                preferences[STATUS_SINCE] = next.autoStatusSince.map { (tracker, at) -> "${tracker.storedName}=$at" }.toSet()
            }
            if (next.dropAfterDays != current.dropAfterDays) {
                preferences[DROP_DAYS] = TrackAutomationSettings.clampDrop(next.dropAfterDays)
            }
        }
    }

    private fun Preferences.toSettings(): TrackAutomationSettings =
        TrackAutomationSettings(
            autoLink = trackers(this[AUTO_LINK]),
            autoStatus = trackers(this[AUTO_STATUS]),
            dropAfterDays = this[DROP_DAYS]?.let(TrackAutomationSettings::clampDrop) ?: TrackAutomationSettings.DEFAULT_DROP_DAYS,
            autoStatusSince = since(this[STATUS_SINCE]),
        )

    /** "mal=1730000000000" entries as tracker to time; an entry that is not one is left out. */
    private fun since(entries: Set<String>?): Map<TrackerId, Long> =
        entries
            .orEmpty()
            .mapNotNull { entry ->
                val tracker = TrackerId.of(entry.substringBefore('='))
                val at = entry.substringAfter('=', "").toLongOrNull()
                if (tracker == null || at == null) null else tracker to at
            }.toMap()

    private fun trackers(names: Set<String>?): Set<TrackerId> = names.orEmpty().mapNotNull(TrackerId::of).toSet()

    private companion object {
        val AUTO_LINK = stringSetPreferencesKey("track_auto_link")
        val AUTO_STATUS = stringSetPreferencesKey("track_auto_status")
        val DROP_DAYS = intPreferencesKey("track_drop_after_days")
        val STATUS_SINCE = stringSetPreferencesKey("track_auto_status_since")
    }
}
