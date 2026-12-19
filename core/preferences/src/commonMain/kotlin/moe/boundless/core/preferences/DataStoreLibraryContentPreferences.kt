package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.LibraryContentSettings

internal class DataStoreLibraryContentPreferences(
    private val store: DataStore<Preferences>,
) : LibraryContentPreferences {
    // Other keys share this file, so without this an unrelated write would wake every screen that watches the rules.
    override val actions: Flow<LibraryContentSettings> = store.data.map { it.toLibraryContent() }.distinctUntilChanged()

    override suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    ) {
        store.edit { it[actionKey(rating)] = action.name }
    }

    private fun Preferences.toLibraryContent(): LibraryContentSettings {
        val defaults = LibraryContentSettings()
        val stored = StoredValues(this)
        return LibraryContentSettings(
            unknownAction = stored.enum(UNKNOWN_ACTION, ContentAction.entries, defaults.unknownAction),
            matureAction = stored.enum(MATURE_ACTION, ContentAction.entries, defaults.matureAction),
            restrictedAction = stored.enum(RESTRICTED_ACTION, ContentAction.entries, defaults.restrictedAction),
        )
    }

    private companion object {
        // The library surface keeps its own set beside the browse_* keys of DataStoreContentPreferences; the two never share a key.
        val UNKNOWN_ACTION = stringPreferencesKey("library_unknown_action")
        val MATURE_ACTION = stringPreferencesKey("library_mature_action")
        val RESTRICTED_ACTION = stringPreferencesKey("library_restricted_action")

        fun actionKey(rating: ContentRating): Preferences.Key<String> =
            when (rating) {
                ContentRating.Unknown -> UNKNOWN_ACTION
                ContentRating.Mature -> MATURE_ACTION
                ContentRating.Restricted -> RESTRICTED_ACTION
            }
    }
}
