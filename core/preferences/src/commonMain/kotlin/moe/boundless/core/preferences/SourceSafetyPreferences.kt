package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.security.SourceSafetySettings

/**
 * The Source Safety settings (how much each outward surface hides, the incognito rule, the Library hide and the hidden sources). A
 * backup carries them with the content rating rules. Unlike Parental Controls they need no PIN: they hide things from view for the
 * reader's own sake and never lift a block.
 */
public interface SourceSafetyPreferences {
    /** The settings now and after every change. A fresh install changes nothing the app did before. */
    public val settings: Flow<SourceSafetySettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (SourceSafetySettings) -> SourceSafetySettings)
}
