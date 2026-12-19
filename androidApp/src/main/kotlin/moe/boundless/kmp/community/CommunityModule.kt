package moe.boundless.kmp.community

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import moe.boundless.feature.social.guilds.SeasonSeenStore
import org.koin.dsl.module

/**
 * Remembers the last season the ended screen was shown for in the app's preferences, so it comes once per season and not once per
 * launch. The key only ever grows a new value; an older app that does not know it leaves it alone.
 */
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

/** The Android side of Community: the durable season mark, which replaces the memory one the feature module binds. */
internal val androidCommunityModule =
    module {
        single<SeasonSeenStore> { DataStoreSeasonSeenStore(get()) }
        factory { ViewerCommunityViewModel(get()) }
    }
