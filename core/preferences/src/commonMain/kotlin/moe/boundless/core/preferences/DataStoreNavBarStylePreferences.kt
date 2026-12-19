package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.navigation.NavBarStyle

internal class DataStoreNavBarStylePreferences(
    private val store: DataStore<Preferences>,
) : NavBarStylePreferences {
    override val style: Flow<NavBarStyle> = store.data.map { NavBarStyle.ofStored(it[KEY]) }.distinctUntilChanged()

    override suspend fun setStyle(style: NavBarStyle) {
        store.edit { it[KEY] = style.name }
    }

    private companion object {
        val KEY = stringPreferencesKey("nav_bar_style")
    }
}
