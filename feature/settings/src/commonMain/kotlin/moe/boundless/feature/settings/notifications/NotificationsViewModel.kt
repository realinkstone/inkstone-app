package moe.boundless.feature.settings.notifications

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.reminders.ReminderPlanner
import moe.boundless.core.model.reminders.ReminderSettings
import moe.boundless.core.preferences.ReminderPreferences
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * State holder of the Notifications page: the status of push notifications, the system's permission, and the two local reminders
 * (a streak reminder and a weekly goal reminder). Turning a reminder on asks for the permission first and says so when it is
 * refused, rather than switching on a reminder that could never show. The platform schedules the reminders, and checks their
 * condition when the evening comes.
 */
public class NotificationsViewModel internal constructor(
    private val preferences: ReminderPreferences,
    private val historyRecords: Flow<List<HistoryRecord>>,
    private val platform: NotificationsPlatform,
    private val push: PushRegistration,
    private val clock: Clock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ScreenViewModel<NotificationsUiState, NotificationsEvent>() {
    private val mutableState = MutableStateFlow(NotificationsUiState(hasBackgroundGuide = platform.hasBackgroundGuide))
    override val state: StateFlow<NotificationsUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()

    init {
        viewModelScope.launch { preferences.settings.collect { settings -> mutableState.update { it.withSettings(settings) } } }
        viewModelScope.launch { push.enabled.collect { on -> mutableState.update { it.copy(pushEnabled = on) } } }
        viewModelScope.launch {
            historyRecords.collect { records ->
                mutableState.update { it.copy(completedThisWeek = completedThisWeek(records)) }
            }
        }
        refreshPermission()
    }

    override fun onEvent(event: NotificationsEvent) {
        when (event) {
            is NotificationsEvent.SetPush -> {
                setPush(event.on)
            }

            is NotificationsEvent.SetStreak -> {
                turn(event.on) { settings -> settings.copy(streakEnabled = event.on) }
            }

            is NotificationsEvent.SetWeeklyGoal -> {
                turn(event.on) { settings -> settings.copy(weeklyGoalEnabled = event.on) }
            }

            is NotificationsEvent.SetChaptersPerWeek -> {
                viewModelScope.launch {
                    preferences.update { it.copy(chaptersPerWeek = ReminderPlanner.clampTarget(event.chapters)) }
                    platform.refreshReminders()
                }
            }

            NotificationsEvent.OpenSystemSettings -> {
                platform.openSystemSettings()
            }

            NotificationsEvent.OpenBackgroundGuide -> {
                platform.openBackgroundGuide()
            }

            NotificationsEvent.Resumed -> {
                refreshPermission()
                viewModelScope.launch { platform.refreshReminders() }
            }

            is NotificationsEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun turn(
        on: Boolean,
        change: (ReminderSettings) -> ReminderSettings,
    ) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            if (on) {
                mutableState.update { it.copy(busy = true) }
                val allowed = platform.permission() == NotificationPermissionState.Allowed || platform.requestPermission()
                mutableState.update { it.copy(busy = false) }
                refreshPermission()
                if (!allowed) {
                    mutableState.update { it.copy(message = UserMessage(ids.next(), DENIED, isError = true)) }
                    return@launch
                }
            }
            preferences.update(change)
            platform.refreshReminders()
        }
    }

    private fun refreshPermission() {
        viewModelScope.launch {
            val permission = platform.permission()
            val available = push.isAvailable()
            mutableState.update { it.copy(isLoaded = true, permission = permission, pushAvailable = available) }
        }
    }

    private fun setPush(on: Boolean) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            if (!on) {
                push.disable()
                return@launch
            }
            mutableState.update { it.copy(busy = true) }
            val answer = push.enable()
            mutableState.update { it.copy(busy = false) }
            refreshPermission()
            val words =
                when (answer) {
                    PushEnable.Enabled -> return@launch
                    PushEnable.Denied -> DENIED
                    PushEnable.Unavailable -> NOT_SET_UP
                    is PushEnable.Failed -> answer.message
                }
            mutableState.update { it.copy(message = UserMessage(ids.next(), words, isError = true)) }
        }
    }

    private fun NotificationsUiState.withSettings(settings: ReminderSettings): NotificationsUiState =
        copy(
            isLoaded = true,
            streakEnabled = settings.streakEnabled,
            weeklyGoalEnabled = settings.weeklyGoalEnabled,
            chaptersPerWeek = settings.chaptersPerWeek,
        )

    // A chapter counts as completed when the reader got far enough into it; the day is the day it was last read.
    private fun completedThisWeek(records: List<HistoryRecord>): Int {
        val now = clock.now().toLocalDateTime(zone())
        val today = now.date.toEpochDays().toInt()
        val days =
            records
                .filter { it.progressFraction >= ReminderPlanner.COMPLETED_FRACTION }
                .map {
                    Instant
                        .fromEpochMilliseconds(it.timestampEpochMillis)
                        .toLocalDateTime(zone())
                        .date
                        .toEpochDays()
                        .toInt()
                }
        return ReminderPlanner.completedThisWeek(days, today, now.date.dayOfWeek.isoDayNumber)
    }

    private companion object {
        const val DENIED = "Notifications are turned off for Inkstone in system settings."
    }
}
