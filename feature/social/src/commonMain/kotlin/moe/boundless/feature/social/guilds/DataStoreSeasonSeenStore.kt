package moe.boundless.feature.social.guilds

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/** The season mark in the app's preferences, so the ended screen comes once per season and not once per launch. */
internal class DataStoreSeasonSeenStore(
    private val store: DataStore<Preferences>,
) : SeasonSeenStore {
    override suspend fun lastSeen(): String? = store.data.first()[LAST_SEASON]

    override suspend fun markSeen(season: String) {
        store.edit { it[LAST_SEASON] = season }
    }

    private companion object {
        val LAST_SEASON = stringPreferencesKey("community_last_season_seen")
    }
}
