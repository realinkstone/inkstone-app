package moe.boundless.feature.settings.onboarding

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.feature.settings.appearance.RecordingAppearancePreferences
import moe.boundless.feature.settings.appearance.RecordingErrorLog
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The first run introduction: when it shows, and that it ends for good. */
class OnboardingViewModelTest {
    private fun make(
        preferences: RecordingAppearancePreferences,
        errors: RecordingErrorLog,
        store: ViewModelStore,
    ): OnboardingViewModel {
        val factory = viewModelFactory { addInitializer(OnboardingViewModel::class) { OnboardingViewModel(preferences, errors) } }
        return ViewModelProvider.create(store, factory)[OnboardingViewModel::class]
    }

    @Test
    fun `nothing is known until a fresh install has stored its first run`() =
        runSettingsScreenTest { dispatcher ->
            val preferences = RecordingAppearancePreferences(FakeAppearancePreferences(stored = false))
            val store = ViewModelStore()
            val vm = make(preferences, RecordingErrorLog(), store)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(OnboardingStatus.Unknown, vm.state.value.status)

            preferences.ensureFirstRun(LookPlatform.Android)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(OnboardingStatus.Pending, vm.state.value.status)
            store.clear()
        }

    @Test
    fun `an install that already had settings is not shown the introduction`() =
        runSettingsScreenTest { dispatcher ->
            val preferences = RecordingAppearancePreferences(FakeAppearancePreferences(stored = true))
            val store = ViewModelStore()
            val vm = make(preferences, RecordingErrorLog(), store)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(OnboardingStatus.Complete, vm.state.value.status)
            store.clear()
        }

    @Test
    fun `finishing or skipping ends it for good`() =
        runSettingsScreenTest { dispatcher ->
            val preferences = RecordingAppearancePreferences(FakeAppearancePreferences(stored = false))
            val store = ViewModelStore()
            val vm = make(preferences, RecordingErrorLog(), store)
            preferences.ensureFirstRun(LookPlatform.Ios)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(OnboardingEvent.Finish)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(OnboardingStatus.Complete, vm.state.value.status)

            // A later launch finds the settings stored and does not bring it back.
            preferences.ensureFirstRun(LookPlatform.Ios)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(OnboardingStatus.Complete, vm.state.value.status)
            store.clear()
        }

    @Test
    fun `a store that cannot be written is logged and the introduction stays`() =
        runSettingsScreenTest { dispatcher ->
            val preferences = RecordingAppearancePreferences(FakeAppearancePreferences(stored = false))
            val errors = RecordingErrorLog()
            val store = ViewModelStore()
            val vm = make(preferences, errors, store)
            preferences.ensureFirstRun(LookPlatform.Android)
            dispatcher.scheduler.advanceUntilIdle()

            preferences.failing = true
            vm.onEvent(OnboardingEvent.Finish)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(OnboardingStatus.Pending, vm.state.value.status)
            assertTrue(errors.records.single().startsWith("The introduction could not be ended"))
            store.clear()
        }
}
