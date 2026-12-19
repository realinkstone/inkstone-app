package moe.boundless.core.model.reader.replace

/**
 * One find and replace rule for novel text (the Flutter `TextReplaceRule`). Every field beyond [id], [pattern] and [replacement]
 * has a default, so a stored or imported rule missing a key loads unchanged.
 */
public data class TextReplaceRule(
    val id: String,
    val pattern: String,
    val replacement: String = "",
    val name: String = "",
    val group: String = "",
    val isRegex: Boolean = true,
    val applyToContent: Boolean = true,
    val applyToTitle: Boolean = false,
    val enabled: Boolean = true,
    val order: Int = 0,
    /** Source ids the rule is limited to; empty means every source. */
    val includeSources: List<String> = emptyList(),
    /** Source ids the rule never applies to. */
    val excludeSources: List<String> = emptyList(),
    /** Set when a pass timed out on this rule. A failing rule is skipped until it is edited or switched on again. */
    val failing: Boolean = false,
    /** Epoch milliseconds of the last edit, what a restore merges by. */
    val updatedAt: Long = 0,
) {
    /** What the list shows for the rule: its name, else its pattern. */
    public val title: String get() = name.trim().ifEmpty { pattern }

    /** Everything that changes what the rule does to a text, so a cached result is reused only while it still holds. */
    public val processingKey: String get() = "$id\u0001$pattern\u0001$replacement\u0001$isRegex\u0001$order"

    /** Whether the rule is on and not skipped for running too long. */
    public val active: Boolean get() = enabled && !failing

    /** The limits a rule is held to. */
    public companion object {
        /** The longest pattern. */
        public const val PATTERN_LIMIT: Int = 500

        /** The longest replacement. */
        public const val REPLACEMENT_LIMIT: Int = 2000

        /** The longest name. */
        public const val NAME_LIMIT: Int = 80

        /** The longest group name. */
        public const val GROUP_LIMIT: Int = 40

        /** The most rules there can be. */
        public const val RULES_LIMIT: Int = 200
    }
}

/** What one title switched off: every rule, or just the listed ones. */
public data class TitleReplaceOverride(
    val all: Boolean = false,
    val disabledRuleIds: Set<String> = emptySet(),
    val updatedAt: Long = 0,
) {
    /** True when the title switched nothing off. */
    public val isDefault: Boolean get() = !all && disabledRuleIds.isEmpty()

    /** The no-switches override. */
    public companion object {
        /** A title that switched nothing off. */
        public val None: TitleReplaceOverride = TitleReplaceOverride()
    }
}

/** The key a title's override is stored under, the Flutter `extensionId|mangaId`. */
public fun titleReplaceKey(
    sourceId: String,
    mangaId: String,
): String = "$sourceId|$mangaId"

/** What a pass did to a text. */
public data class TextReplaceResult(
    val text: String,
    /** Rules whose pattern could not be compiled or matches empty text. */
    val invalidRuleIds: List<String> = emptyList(),
    /** Rules that ran past the time budget. The text is then the original. */
    val timedOutRuleIds: List<String> = emptyList(),
)
