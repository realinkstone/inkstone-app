package moe.boundless.feature.security.safety

import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.TitleSafety

/** One outward surface and how much it hides, with the levels it offers. */
public data class SurfaceRow(
    val surface: SafetySurface,
    val level: SafetyHideLevel,
    /** Off, Unrestricted (only once unlocked, or when already chosen) and Mature and Unrestricted. */
    val options: List<SafetyHideLevel>,
)

/** One installed source in the Hide Sources list. */
public data class SafetySourceRow(
    val id: String,
    val name: String,
    val hidden: Boolean,
    /** The source's effective rating when it is not Safe, as the word the pages use, else null. */
    val ratingLabel: String?,
)

/** Everything the Source Safety page shows. */
public data class SourceSafetyUiState(
    val isLoaded: Boolean = false,
    /** Whether restricted content is unlocked: the Unrestricted choices stay out of reach until it is. */
    val unrestrictedUnlocked: Boolean = false,
    val surfaces: List<SurfaceRow> = emptyList(),
    val hideMature: Boolean = false,
    val hideRestricted: Boolean = false,
    val hiddenSourceCount: Int = 0,
    val sources: List<SafetySourceRow> = emptyList(),
    /** True while the Hide Sources list is open. */
    val sourcesShown: Boolean = false,
    /** Incognito Mode now: the switch, or a hold from the rule. */
    val incognitoActive: Boolean = false,
    val keepIncognitoAtLaunch: Boolean = false,
    val incognitoRule: IncognitoRule = IncognitoRule.Never,
    val incognitoMinLevel: TitleSafety = TitleSafety.Mature,
    val incognitoMinOptions: List<TitleSafety> = listOf(TitleSafety.Mature),
    val pauseTrackers: Boolean = false,
)

/** What the Source Safety page tells its state holder. */
public sealed interface SourceSafetyEvent {
    public data class SetLevel(
        val surface: SafetySurface,
        val level: SafetyHideLevel,
    ) : SourceSafetyEvent

    public data class SetHideMature(
        val hide: Boolean,
    ) : SourceSafetyEvent

    public data class SetHideRestricted(
        val hide: Boolean,
    ) : SourceSafetyEvent

    public data class SetSourceHidden(
        val sourceId: String,
        val hidden: Boolean,
    ) : SourceSafetyEvent

    public data object OpenSources : SourceSafetyEvent

    public data object CloseSources : SourceSafetyEvent

    public data class SetIncognito(
        val on: Boolean,
    ) : SourceSafetyEvent

    public data class SetKeepIncognitoAtLaunch(
        val keep: Boolean,
    ) : SourceSafetyEvent

    public data class SetRule(
        val rule: IncognitoRule,
    ) : SourceSafetyEvent

    public data class SetMinLevel(
        val level: TitleSafety,
    ) : SourceSafetyEvent

    public data class SetPauseTrackers(
        val pause: Boolean,
    ) : SourceSafetyEvent
}
