package moe.boundless.core.model.reader.replace

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Which rules apply to a text and what they do to it (the Flutter `text_replace_engine.dart`). The rules read the text of a
 * chapter, never change the stored one, and never throw: a pattern that cannot run is skipped and reported, and a pass that runs
 * past its budget gives the original text back with the rule that was running named.
 */
public object TextReplaceEngine {
    /** How long one pass over a chapter may run before it is abandoned. */
    public val BUDGET: Duration = 3.seconds

    /** How long the preview in the rule editor may run. */
    public val PREVIEW_BUDGET: Duration = 1.seconds

    // A regular expression has no timeout of its own, so the guarded text looks at the clock once in this many reads.
    private const val CLOCK_MASK = 0x3FF

    private const val DIGIT_ZERO = '0'.code
    private const val DIGIT_NINE = '9'.code

    /**
     * The rules that apply to a text of this kind from [sourceId] and [mangaId], in the order they run. A title that switched
     * every rule off gets none.
     */
    public fun select(
        rules: List<TextReplaceRule>,
        sourceId: String,
        mangaId: String,
        isTitle: Boolean = false,
        titleOverrides: Map<String, TitleReplaceOverride> = emptyMap(),
    ): List<TextReplaceRule> {
        val override = titleOverrides[titleReplaceKey(sourceId, mangaId)] ?: TitleReplaceOverride.None
        if (override.all) return emptyList()
        return rules
            .filter { rule ->
                rule.active &&
                    rule.pattern.isNotEmpty() &&
                    (if (isTitle) rule.applyToTitle else rule.applyToContent) &&
                    (rule.includeSources.isEmpty() || sourceId in rule.includeSources) &&
                    sourceId !in rule.excludeSources &&
                    rule.id !in override.disabledRuleIds
            }.sortedWith(compareBy<TextReplaceRule> { it.order }.thenBy { it.id })
    }

    /** Why [pattern] cannot be saved as a rule, or null when it can. */
    public fun validate(
        pattern: String,
        isRegex: Boolean,
        replacement: String = "",
    ): String? {
        if (pattern.isEmpty()) return "Enter the text to find."
        if (pattern.length > TextReplaceRule.PATTERN_LIMIT) return "The pattern is longer than ${TextReplaceRule.PATTERN_LIMIT} characters."
        if (replacement.length > TextReplaceRule.REPLACEMENT_LIMIT) {
            return "The replacement is longer than ${TextReplaceRule.REPLACEMENT_LIMIT} characters."
        }
        if (!isRegex) return null
        val regex =
            try {
                compile(pattern)
            } catch (failure: IllegalArgumentException) {
                val reason =
                    failure.message
                        ?.lineSequence()
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                return if (reason.isEmpty()) "Not a valid pattern." else "Not a valid pattern: $reason"
            }
        if (regex.containsMatchIn("")) {
            return "This pattern also matches empty text, so it would change every position. Make it match at least one character."
        }
        return null
    }

    /**
     * Applies [rules], already selected and ordered, to [text]. Plain text rules cannot backtrack and always finish; the budget
     * guards the regular expressions. On a timeout the original text comes back and [TextReplaceResult.timedOutRuleIds] names the
     * rule that was running.
     */
    public fun apply(
        text: String,
        rules: List<TextReplaceRule>,
        budget: Duration = BUDGET,
        onRule: (Int) -> Unit = {},
    ): TextReplaceResult = apply(text, rules, budget, TimeSource.Monotonic, onRule)

    /**
     * [apply] by the clock of [time]. A test spends the budget itself with it: no pattern is slow on every platform's engine (`a*b`
     * over a long run of a is quadratic on the JVM and one pass on Kotlin/Native), so a test that waits for a real clock to run out
     * holds on one platform only.
     */
    internal fun apply(
        text: String,
        rules: List<TextReplaceRule>,
        budget: Duration,
        time: TimeSource,
        onRule: (Int) -> Unit = {},
    ): TextReplaceResult {
        if (rules.isEmpty()) return TextReplaceResult(text)
        val deadline = time.markNow() + budget
        var current = text
        val invalid = ArrayList<String>()
        for ((index, rule) in rules.withIndex()) {
            onRule(index)
            if (rule.isRegex && deadline.hasPassedNow()) return timedOut(text, invalid, rule)
            val next =
                try {
                    applyRule(current, rule) { deadline.hasPassedNow() }
                } catch (timeout: RuleTimedOut) {
                    return timedOut(text, invalid, rule)
                }
            if (next == null) invalid += rule.id else current = next
        }
        return TextReplaceResult(current, invalidRuleIds = invalid)
    }

    private fun timedOut(
        text: String,
        invalid: List<String>,
        rule: TextReplaceRule,
    ) = TextReplaceResult(text, invalidRuleIds = invalid, timedOutRuleIds = listOf(rule.id))

    private fun compile(pattern: String): Regex = Regex(pattern, RegexOption.MULTILINE)

    // The text with one rule applied, or null when the rule cannot run.
    @Suppress("TooGenericExceptionCaught")
    private fun applyRule(
        text: String,
        rule: TextReplaceRule,
        expired: () -> Boolean,
    ): String? {
        if (!rule.isRegex) return if (rule.pattern.isEmpty()) null else text.replace(rule.pattern, rule.replacement)
        return try {
            val regex = compile(rule.pattern)
            if (regex.containsMatchIn("")) return null
            replaceAll(text, regex, parseReplacement(rule.replacement), expired)
        } catch (timeout: RuleTimedOut) {
            throw timeout
        } catch (failure: Throwable) {
            // A pattern the platform engine refuses or runs out of stack on is a rule that cannot run, never a crash.
            null
        }
    }

    private fun replaceAll(
        text: String,
        regex: Regex,
        pieces: List<Piece>,
        expired: () -> Boolean,
    ): String {
        val guarded = GuardedText(text, expired)
        val out = StringBuilder(text.length)
        var last = 0
        var any = false
        for (match in regex.findAll(guarded)) {
            any = true
            out.append(text, last, match.range.first)
            for (piece in pieces) {
                when {
                    piece.group < 0 -> out.append(piece.literal)
                    piece.group < match.groups.size -> out.append(match.groups[piece.group]?.value.orEmpty())
                    else -> out.append('$').append(piece.group)
                }
            }
            last = match.range.last + 1
        }
        if (!any) return text
        out.append(text, last, text.length)
        return out.toString()
    }

    private class Piece(
        val literal: String,
        val group: Int,
    )

    // Splits a replacement into literal runs and group references: $1 to $9, ${12} and $$ for a dollar sign.
    private fun parseReplacement(replacement: String): List<Piece> {
        val pieces = ArrayList<Piece>()
        val literal = StringBuilder()

        fun flush() {
            if (literal.isEmpty()) return
            pieces += Piece(literal.toString(), -1)
            literal.clear()
        }
        var i = 0
        while (i < replacement.length) {
            val c = replacement[i]
            val next = replacement.getOrNull(i + 1)
            when {
                c != '$' || next == null -> {
                    literal.append(c)
                    i++
                }

                next == '$' -> {
                    literal.append('$')
                    i += 2
                }

                next.code in DIGIT_ZERO..DIGIT_NINE -> {
                    flush()
                    pieces += Piece("", next.code - DIGIT_ZERO)
                    i += 2
                }

                next == '{' -> {
                    val close = replacement.indexOf('}', i + 2)
                    val number = if (close < 0) null else replacement.substring(i + 2, close).toIntOrNull()
                    if (number == null) {
                        literal.append(c)
                        i++
                    } else {
                        flush()
                        pieces += Piece("", number)
                        i = close + 1
                    }
                }

                else -> {
                    literal.append(c)
                    i++
                }
            }
        }
        flush()
        return pieces
    }

    private class RuleTimedOut : RuntimeException()

    // The text a regular expression reads: every so many reads it asks the clock and gives up once the budget is spent.
    private class GuardedText(
        private val text: String,
        private val expired: () -> Boolean,
    ) : CharSequence {
        private var reads = 0

        override val length: Int get() = text.length

        override fun get(index: Int): Char {
            if ((++reads and CLOCK_MASK) == 0 && expired()) throw RuleTimedOut()
            return text[index]
        }

        override fun subSequence(
            startIndex: Int,
            endIndex: Int,
        ): CharSequence = text.subSequence(startIndex, endIndex)

        override fun toString(): String = text
    }
}
