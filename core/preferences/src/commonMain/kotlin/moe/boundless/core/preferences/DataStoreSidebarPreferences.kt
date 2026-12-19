package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.navigation.SidebarPreference

internal class DataStoreSidebarPreferences(
    private val store: DataStore<Preferences>,
) : SidebarPreferences {
    // Other keys share this file, so without this an unrelated write would wake the shell.
    override val preference: Flow<SidebarPreference> =
        store.data.map { SidebarPreference.ofStoredName(it[PREFERENCE]) }.distinctUntilChanged()

    override val summonLearned: Flow<Boolean> = store.data.map { it[SUMMON_LEARNED] ?: false }.distinctUntilChanged()

    override suspend fun setPreference(preference: SidebarPreference) {
        store.edit { it[PREFERENCE] = preference.storedName }
    }

    override suspend fun markSummonLearned() {
        store.edit { it[SUMMON_LEARNED] = true }
    }

    override val cinematic: Flow<Boolean> = store.data.map { it[CINEMATIC] ?: false }.distinctUntilChanged()

    override suspend fun setCinematic(on: Boolean) {
        store.edit { it[CINEMATIC] = on }
    }

    private companion object {
        val PREFERENCE = stringPreferencesKey("nav_sidebar_preference")
        val SUMMON_LEARNED = booleanPreferencesKey("nav_sidebar_summon_learned")
        val CINEMATIC = booleanPreferencesKey("nav_sidebar_cinematic")
    }
}
