package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.design.AppearanceDefaults
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.core.preferences.AppearancePreferences

/**
 * In-memory [AppearancePreferences]. Like the real store it repairs a text scale on write and applies the first run settings
 * only while no document is stored: [stored] starts false and any update or first run sets it.
 */
public class FakeAppearancePreferences(
    initial: AppearanceSettings = AppearanceSettings(),
    stored: Boolean = false,
) : AppearancePreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<AppearanceSettings> = state
    private val onboardingState = MutableStateFlow(if (stored) OnboardingStatus.Complete else OnboardingStatus.Unknown)
    override val onboarding: Flow<OnboardingStatus> = onboardingState

    /** The settings now, for a test to read without collecting. */
    public val current: AppearanceSettings get() = state.value

    /** Whether a document is stored, so the first run no longer applies. */
    public var stored: Boolean = stored
        private set

    override suspend fun update(change: (AppearanceSettings) -> AppearanceSettings) {
        state.value = change(state.value).normalized()
        stored = true
    }

    override suspend fun ensureFirstRun(platform: LookPlatform) {
        if (stored) return
        state.value = AppearanceDefaults.firstRun(platform)
        stored = true
        onboardingState.value = OnboardingStatus.Pending
    }

    override suspend fun completeOnboarding() {
        onboardingState.value = OnboardingStatus.Complete
    }
}
