package moe.boundless.feature.settings.notifications

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.push.DevicePlatform
import moe.boundless.core.model.reminders.ReminderSettings
import moe.boundless.core.preferences.PushPreferences
import moe.boundless.core.preferences.ReminderPreferences
import moe.boundless.data.account.push.DeviceTokens
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class FakeReminders(
    initial: ReminderSettings = ReminderSettings(),
) : ReminderPreferences {
    val value = MutableStateFlow(initial)
    override val settings: Flow<ReminderSettings> = value

    override suspend fun update(change: (ReminderSettings) -> ReminderSettings) {
        value.value = change(value.value)
    }

    override suspend fun current(): ReminderSettings = value.first()
}

private class FakePlatform(
    var permission: NotificationPermissionState = NotificationPermissionState.Allowed,
    var grants: Boolean = true,
) : NotificationsPlatform {
    var requests = 0
    var refreshes = 0
    var openedSettings = 0
    var openedGuide = 0

    override suspend fun permission(): NotificationPermissionState = permission

    override suspend fun requestPermission(): Boolean {
        requests++
        if (grants) permission = NotificationPermissionState.Allowed else permission = NotificationPermissionState.Denied
        return grants
    }

    override fun openSystemSettings() {
        openedSettings++
    }

    override val hasBackgroundGuide: Boolean = true

    override fun openBackgroundGuide() {
        openedGuide++
    }

    override suspend fun refreshReminders() {
        refreshes++
    }
}

class FakePushPreferences(
    initial: Boolean = false,
) : PushPreferences {
    val value = MutableStateFlow(initial)
    override val enabled: Flow<Boolean> = value

    override suspend fun setEnabled(on: Boolean) {
        value.value = on
    }

    override suspend fun isEnabled(): Boolean = value.value
}

class FakeDeviceTokens : DeviceTokens {
    val registered = mutableListOf<Pair<String, DevicePlatform>>()
    val removed = mutableListOf<String>()

    override suspend fun register(
        token: String,
        platform: DevicePlatform,
    ): Outcome<Unit> {
        registered += token to platform
        return Outcome.Success(Unit)
    }

    override suspend fun remove(token: String): Outcome<Unit> {
        removed += token
        return Outcome.Success(Unit)
    }
}

class FakePushClient(
    var available: Boolean = true,
    var start: PushStart = PushStart.Token("tok-1"),
    var current: String? = "tok-1",
) : PushClient {
    var stops = 0
    var starts = 0
    override val platform: DevicePlatform = DevicePlatform.Ios

    override suspend fun isAvailable(): Boolean = available

    override suspend fun start(): PushStart {
        starts++
        return start
    }

    override suspend fun token(): String? = current

    override suspend fun stop() {
        stops++
    }
}

private fun record(
    id: String,
    day: LocalDate,
    progress: Double,
) = HistoryRecord(
    series = SeriesRef("s", id),
    chapterId = id,
    sourceLabel = "S",
    title = id,
    chapterLabel = id,
    chapterIndex = 0,
    chapterNumber = 1.0,
    progressFraction = progress,
    timeReadMs = 1_000,
    isNovel = false,
    timestampEpochMillis = day.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() + 3_600_000,
    updatedAtEpochMillis = 1L,
    coverUrl = null,
)

class NotificationsViewModelTest {
    // Wednesday 2026-10-21, noon UTC: the week began on Sunday the 18th.
    private val now = Instant.parse("2026-10-21T12:00:00Z")
    private val clock =
        object : Clock {
            override fun now(): Instant = now
        }

    private fun make(
        store: ViewModelStore,
        prefs: FakeReminders = FakeReminders(),
        platform: FakePlatform = FakePlatform(),
        history: List<HistoryRecord> = emptyList(),
        push: PushRegistration = PushRegistration(FakePushPreferences(), FakeDeviceTokens(), NoPushClient, MutableStateFlow(false)),
    ): NotificationsViewModel {
        val factory =
            viewModelFactory {
                addInitializer(NotificationsViewModel::class) {
                    NotificationsViewModel(prefs, MutableStateFlow(history), platform, push, clock) { TimeZone.UTC }
                }
            }
        return ViewModelProvider.create(store, factory)[NotificationsViewModel::class]
    }

    @Test
    fun `the page shows the permission the reminders and the guide offer`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm =
                make(
                    store,
                    FakeReminders(ReminderSettings(streakEnabled = true, chaptersPerWeek = 12)),
                    FakePlatform(NotificationPermissionState.Denied),
                )
            dispatcher.scheduler.advanceUntilIdle()
            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertFalse(state.pushAvailable)
            assertEquals(NotificationPermissionState.Denied, state.permission)
            assertTrue(state.streakEnabled)
            assertFalse(state.weeklyGoalEnabled)
            assertEquals(12, state.chaptersPerWeek)
            assertTrue(state.hasBackgroundGuide)
            store.clear()
        }

    @Test
    fun `turning a reminder on asks for the permission and schedules it`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePlatform(NotificationPermissionState.Unknown)
            val prefs = FakeReminders()
            val vm = make(store, prefs, platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NotificationsEvent.SetStreak(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, platform.requests)
            assertTrue(prefs.value.value.streakEnabled)
            assertEquals(1, platform.refreshes)
            assertEquals(NotificationPermissionState.Allowed, vm.state.value.permission)
            store.clear()
        }

    @Test
    fun `a refused permission leaves the reminder off and says why`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePlatform(NotificationPermissionState.Unknown, grants = false)
            val prefs = FakeReminders()
            val vm = make(store, prefs, platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NotificationsEvent.SetWeeklyGoal(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(prefs.value.value.weeklyGoalEnabled)
            assertEquals(0, platform.refreshes)
            val message = assertNotNull(vm.state.value.message)
            assertTrue(message.isError)
            assertEquals("Notifications are turned off for Boundless in system settings.", message.text)
            vm.onEvent(NotificationsEvent.MessageShown(message.id))
            assertEquals(null, vm.state.value.message)
            store.clear()
        }

    @Test
    fun `turning a reminder off needs no permission`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePlatform(NotificationPermissionState.Denied)
            val prefs = FakeReminders(ReminderSettings(streakEnabled = true))
            val vm = make(store, prefs, platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NotificationsEvent.SetStreak(false))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(0, platform.requests)
            assertFalse(prefs.value.value.streakEnabled)
            assertEquals(1, platform.refreshes)
            store.clear()
        }

    @Test
    fun `the weekly target is held to one to fifty and reschedules`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePlatform()
            val prefs = FakeReminders()
            val vm = make(store, prefs, platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NotificationsEvent.SetChaptersPerWeek(500))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(50, vm.state.value.chaptersPerWeek)
            vm.onEvent(NotificationsEvent.SetChaptersPerWeek(0))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, vm.state.value.chaptersPerWeek)
            assertEquals(2, platform.refreshes)
            store.clear()
        }

    @Test
    fun `chapters finished this week are counted from the history`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val history =
                listOf(
                    record("a", LocalDate(2026, 10, 17), 1.0),
                    record("b", LocalDate(2026, 10, 18), 1.0),
                    record("c", LocalDate(2026, 10, 20), 0.95),
                    record("d", LocalDate(2026, 10, 21), 0.5),
                )
            val vm = make(store, history = history)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(2, vm.state.value.completedThisWeek)
            store.clear()
        }

    @Test
    fun `the system settings and the guide open through the platform and coming back re-checks`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val platform = FakePlatform(NotificationPermissionState.Denied)
            val vm = make(store, platform = platform)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NotificationsEvent.OpenSystemSettings)
            vm.onEvent(NotificationsEvent.OpenBackgroundGuide)
            assertEquals(1, platform.openedSettings)
            assertEquals(1, platform.openedGuide)

            platform.permission = NotificationPermissionState.Allowed
            vm.onEvent(NotificationsEvent.Resumed)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(NotificationPermissionState.Allowed, vm.state.value.permission)
            assertEquals(1, platform.refreshes)
            store.clear()
        }

    @Test
    fun `a build without the push service says so and keeps the switch off`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store)
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.pushAvailable)
            vm.onEvent(NotificationsEvent.SetPush(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.pushEnabled)
            assertEquals(
                "Push notifications aren't set up on this build yet.",
                vm.state.value.message
                    ?.text,
            )
            store.clear()
        }

    @Test
    fun `turning push on keeps the choice and saves this device's token`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val tokens = FakeDeviceTokens()
            val prefs = FakePushPreferences()
            val vm = make(store, push = PushRegistration(prefs, tokens, FakePushClient(), MutableStateFlow(true)))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.pushAvailable)

            vm.onEvent(NotificationsEvent.SetPush(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.pushEnabled)
            assertEquals(listOf("tok-1" to DevicePlatform.Ios), tokens.registered)
            store.clear()
        }

    @Test
    fun `a refused permission leaves push off and says why`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val tokens = FakeDeviceTokens()
            val vm =
                make(
                    store,
                    push =
                        PushRegistration(
                            FakePushPreferences(),
                            tokens,
                            FakePushClient(start = PushStart.Denied),
                            MutableStateFlow(true),
                        ),
                )
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(NotificationsEvent.SetPush(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.pushEnabled)
            assertTrue(tokens.registered.isEmpty())
            assertEquals(
                "Notifications are turned off for Boundless in system settings.",
                vm.state.value.message
                    ?.text,
            )
            store.clear()
        }

    @Test
    fun `turning push off removes the token and stops the service`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val tokens = FakeDeviceTokens()
            val client = FakePushClient()
            val vm = make(store, push = PushRegistration(FakePushPreferences(true), tokens, client, MutableStateFlow(true)))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.pushEnabled)

            vm.onEvent(NotificationsEvent.SetPush(false))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.pushEnabled)
            assertEquals(listOf("tok-1"), tokens.removed)
            assertEquals(1, client.stops)
            store.clear()
        }
}
