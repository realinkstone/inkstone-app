package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.OnboardingStatus

/**
 * The look choices (the Flutter `AppTheme` fields that `app_theme_store_v1` keeps and this slice reads). One typed value so the
 * root reads it once and a write changes the fields it names (`update { it.copy(mode = AppearanceMode.Light) }`) atomically.
 * A value this build does not know, and a damaged one, reads as its default; a fresh install is `AppearanceSettings()` until
 * [ensureFirstRun] runs.
 */
public interface AppearancePreferences {
    /** The settings now and after every change that alters them. A write of an unrelated key does not emit. */
    public val settings: Flow<AppearanceSettings>

    /** Applies [change] to the stored settings in one atomic write. The result is normalized, so a raw text scale is repaired. */
    public suspend fun update(change: (AppearanceSettings) -> AppearanceSettings)

    /**
     * Stores the first run settings of [platform] when no document is stored yet, and does nothing once one is: not after a
     * later choice, not after a restore. Call it once at launch, before the first frame reads [settings].
     */
    public suspend fun ensureFirstRun(platform: LookPlatform)

    /**
     * Whether the first run introduction is still to show. [OnboardingStatus.Pending] only on an install that stored its first run
     * settings in this build; one that already had settings, and a restore, read as [OnboardingStatus.Complete].
     */
    public val onboarding: Flow<OnboardingStatus>

    /** Ends the introduction for good, whether it was finished or skipped. */
    public suspend fun completeOnboarding()
}
