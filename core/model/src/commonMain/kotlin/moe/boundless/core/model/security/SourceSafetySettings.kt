package moe.boundless.core.model.security

/** The outward surfaces a hide level applies to. [storedName] is the Flutter name. */
public enum class SafetySurface(
    public val storedName: String,
) {
    DiscordPresence("discordPresence"),
    HomeWidget("homeWidget"),
    UpdateNotifications("updateNotifications"),
    HistoryAndContinue("historyAndContinue"),
    UpdatesFeed("updatesFeed"),
    ;

    /** Building them. */
    public companion object {
        /** The surface stored as [name], or null for one this build does not know. */
        public fun ofStoredName(name: String?): SafetySurface? = entries.firstOrNull { it.storedName == name }
    }
}

/** When opening a Mature or Unrestricted title turns incognito on. [storedName] is the Flutter name. */
public enum class IncognitoRule(
    public val storedName: String,
) {
    Never("never"),
    Ask("ask"),
    Always("always"),
    ;

    /** Building them. */
    public companion object {
        /** The rule stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: IncognitoRule = Never,
        ): IncognitoRule = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/**
 * The Source Safety settings: how much each outward surface hides, the incognito rule, and the optional Library hide. Every default
 * is what the app did before these existed. Hiding here is display only and never lifts a Parental Controls block or a content
 * setting.
 */
public data class SourceSafetySettings(
    val levels: Map<SafetySurface, SafetyHideLevel> = emptyMap(),
    val incognitoRule: IncognitoRule = IncognitoRule.Never,
    /** The lowest safety the incognito rule applies to: Mature or Unrestricted. */
    val incognitoMinLevel: TitleSafety = TitleSafety.Mature,
    val pauseTrackersWhileIncognito: Boolean = true,
    val keepIncognitoAtLaunch: Boolean = false,
    val hiddenSourceIds: Set<String> = emptySet(),
    val hideMatureFromLibrary: Boolean = false,
    val hideRestrictedFromLibrary: Boolean = false,
) {
    /** How much [surface] hides. */
    public fun levelFor(surface: SafetySurface): SafetyHideLevel = levels[surface] ?: SafetyHideLevel.Off

    /** Whether [surface] hides a title of [safety]. */
    public fun hides(
        surface: SafetySurface,
        safety: TitleSafety,
    ): Boolean = levelFor(surface).hides(safety)

    /** Whether the incognito rule applies to a title of [safety]. */
    public fun incognitoAppliesTo(safety: TitleSafety): Boolean =
        incognitoRule != IncognitoRule.Never && safety != TitleSafety.Safe && safety.atLeast(incognitoMinLevel)

    /** Whether the optional Library hide removes a title of [safety]. */
    public fun libraryHides(safety: TitleSafety): Boolean =
        when (safety) {
            TitleSafety.Safe -> false
            TitleSafety.Mature -> hideMatureFromLibrary
            TitleSafety.Restricted -> hideRestrictedFromLibrary || hideMatureFromLibrary
        }

    /** Whether the reader hid every title of the source [sourceId] from the Library. */
    public fun isSourceHidden(sourceId: String): Boolean = sourceId in hiddenSourceIds

    /** These settings with [surface] hiding at [level]. */
    public fun withLevel(
        surface: SafetySurface,
        level: SafetyHideLevel,
    ): SourceSafetySettings = copy(levels = levels + (surface to level))

    /** These settings with the source [sourceId] hidden from the Library, or shown again. */
    public fun withSourceHidden(
        sourceId: String,
        hidden: Boolean,
    ): SourceSafetySettings = copy(hiddenSourceIds = if (hidden) hiddenSourceIds + sourceId else hiddenSourceIds - sourceId)
}

/** What opening a title does about incognito. */
public enum class IncognitoOpenDecision {
    None,
    Ask,
    Lease,
}

/**
 * The truth table of the incognito rule: [safety] is the title's rating and [askAnswer] this session's answer for it, null when it
 * has not been asked. Never, and a title under the minimum level, do nothing; Always holds incognito on for the reading; Ask asks
 * once per title per session.
 */
public fun incognitoDecisionFor(
    rule: IncognitoRule,
    minLevel: TitleSafety,
    safety: TitleSafety,
    askAnswer: Boolean?,
): IncognitoOpenDecision {
    if (rule == IncognitoRule.Never) return IncognitoOpenDecision.None
    if (safety == TitleSafety.Safe || !safety.atLeast(minLevel)) return IncognitoOpenDecision.None
    if (rule == IncognitoRule.Always) return IncognitoOpenDecision.Lease
    return when (askAnswer) {
        null -> IncognitoOpenDecision.Ask
        true -> IncognitoOpenDecision.Lease
        false -> IncognitoOpenDecision.None
    }
}

/** The reason a lease gives, finishing "On for this title because ...". */
public fun incognitoLeaseReason(
    safety: TitleSafety,
    asked: Boolean,
): String = if (asked) "you chose to read it in incognito" else "it is rated ${safety.label}"

/** The levels the incognito minimum offers. Unrestricted stays out of reach until the unlock is on, unless it is already chosen. */
public fun incognitoMinLevelOptions(
    unrestrictedUnlocked: Boolean,
    current: TitleSafety,
): List<TitleSafety> =
    buildList {
        add(TitleSafety.Mature)
        if (unrestrictedUnlocked || current == TitleSafety.Restricted) add(TitleSafety.Restricted)
    }
