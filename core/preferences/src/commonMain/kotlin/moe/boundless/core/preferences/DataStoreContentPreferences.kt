package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings

internal class DataStoreContentPreferences(
    private val store: DataStore<Preferences>,
) : ContentPreferences {
    // Other keys share this file, so without this an unrelated write would wake every screen that watches the rules.
    override val settings: Flow<ContentSettings> = store.data.map { it.toContentSettings() }.distinctUntilChanged()

    override suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    ) {
        store.edit { it[actionKey(rating)] = action.name }
    }

    override suspend fun setShowAdultSources(enabled: Boolean) {
        store.edit { it[SHOW_ADULT_SOURCES] = enabled }
    }

    override suspend fun setUnrestrictedUnlocked(unlocked: Boolean) {
        store.edit { it[UNRESTRICTED_UNLOCKED] = unlocked }
    }

    private fun Preferences.toContentSettings(): ContentSettings {
        val defaults = ContentSettings()
        return ContentSettings(
            unknownAction = actionOf(ContentRating.Unknown, defaults.unknownAction),
            matureAction = actionOf(ContentRating.Mature, defaults.matureAction),
            restrictedAction = actionOf(ContentRating.Restricted, defaults.restrictedAction),
            showAdultSources = this[SHOW_ADULT_SOURCES] ?: defaults.showAdultSources,
            // Inkstone has no unlock: every rating is the reader's own choice.
            unrestrictedUnlocked = true,
        )
    }

    /** A value this build does not know, such as one a later build wrote, reads as the default instead of failing. */
    private fun Preferences.actionOf(
        rating: ContentRating,
        default: ContentAction,
    ): ContentAction {
        val stored = this[actionKey(rating)]
        return ContentAction.entries.firstOrNull { it.name == stored } ?: default
    }

    private companion object {
        // The names say which surface they are for: the library slice keeps its own set as library_*_action beside these.
        val UNKNOWN_ACTION = stringPreferencesKey("browse_unknown_action")
        val MATURE_ACTION = stringPreferencesKey("browse_mature_action")
        val RESTRICTED_ACTION = stringPreferencesKey("browse_restricted_action")

        // Not per surface, so they keep the content_ prefix.
        val SHOW_ADULT_SOURCES = booleanPreferencesKey("content_show_adult_sources")
        val UNRESTRICTED_UNLOCKED = booleanPreferencesKey("content_unrestricted_unlocked")

        fun actionKey(rating: ContentRating): Preferences.Key<String> =
            when (rating) {
                ContentRating.Unknown -> UNKNOWN_ACTION
                ContentRating.Mature -> MATURE_ACTION
                ContentRating.Restricted -> RESTRICTED_ACTION
            }
    }
}
