package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.translation.TranslationSettings

/** The Live Translation choices. Device local. */
public interface TranslationPreferences {
    public val settings: Flow<TranslationSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (TranslationSettings) -> TranslationSettings)

    /** The settings as they are now, for a service that runs while no screen is open. */
    public suspend fun current(): TranslationSettings
}
