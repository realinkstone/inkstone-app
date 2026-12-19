package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.reminders.ReminderPlanner
import moe.boundless.core.model.reminders.ReminderSettings

internal class DataStoreReminderPreferences(
    private val store: DataStore<Preferences>,
) : ReminderPreferences {
    override val settings: Flow<ReminderSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (ReminderSettings) -> ReminderSettings) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[STREAK] = next.streakEnabled
            prefs[WEEKLY] = next.weeklyGoalEnabled
            prefs[TARGET] = ReminderPlanner.clampTarget(next.chaptersPerWeek)
        }
    }

    override suspend fun current(): ReminderSettings = settings.first()

    private fun read(prefs: Preferences): ReminderSettings =
        ReminderSettings(
            streakEnabled = prefs[STREAK] ?: false,
            weeklyGoalEnabled = prefs[WEEKLY] ?: false,
            chaptersPerWeek = ReminderPlanner.clampTarget(prefs[TARGET] ?: ReminderPlanner.DEFAULT_TARGET),
        )

    private companion object {
        val STREAK = booleanPreferencesKey("reminder_streak")
        val WEEKLY = booleanPreferencesKey("reminder_weekly_goal")
        val TARGET = intPreferencesKey("reminder_chapters_per_week")
    }
}
