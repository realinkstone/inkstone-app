package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.navigation.NavLayout

internal class DataStoreNavLayoutPreferences(
    private val store: DataStore<Preferences>,
) : NavLayoutPreferences {
    // Other keys share this file, so without this an unrelated write would wake the shell.
    override val layout: Flow<NavLayout> = store.data.map { it.toNavLayout() }.distinctUntilChanged()

    override suspend fun update(change: (NavLayout) -> NavLayout) {
        store.edit { preferences ->
            val current = preferences.toNavLayout()
            val next = change(current)
            if (next != current) preferences.write(next)
        }
    }

    private fun Preferences.toNavLayout(): NavLayout =
        NavLayout.ofStored(
            order = this[TAB_ORDER]?.let(::namesOf),
            hidden = this[HIDDEN_TABS]?.let(::namesOf),
            hideBarOnScroll = this[HIDE_BAR_ON_SCROLL] ?: false,
            continueButton = this[CONTINUE_BUTTON] ?: false,
            confirmExit = this[CONFIRM_EXIT] ?: false,
            pairs = this[TAB_PAIRS]?.let(::namesOf),
        )

    // A change is stored repaired, so a copy that held a bad list reads back as the layout it means.
    private fun MutablePreferences.write(layout: NavLayout) {
        this[TAB_ORDER] = layout.storedOrder.joinToString(SEPARATOR)
        this[HIDDEN_TABS] = layout.storedHidden.joinToString(SEPARATOR)
        this[HIDE_BAR_ON_SCROLL] = layout.hideBarOnScroll
        this[CONTINUE_BUTTON] = layout.continueButton
        this[CONFIRM_EXIT] = layout.confirmExit
        this[TAB_PAIRS] = layout.storedPairs.joinToString(SEPARATOR)
    }

    private fun namesOf(text: String): List<String> = text.split(SEPARATOR).filter { it.isNotEmpty() }

    private companion object {
        const val SEPARATOR = ","
        val TAB_ORDER = stringPreferencesKey("nav_tab_order")
        val HIDDEN_TABS = stringPreferencesKey("nav_hidden_tabs")
        val HIDE_BAR_ON_SCROLL = booleanPreferencesKey("nav_hide_bar_on_scroll")
        val CONTINUE_BUTTON = booleanPreferencesKey("nav_continue_button")
        val CONFIRM_EXIT = booleanPreferencesKey("nav_confirm_exit")
        val TAB_PAIRS = stringPreferencesKey("nav_tab_pairs")
    }
}
