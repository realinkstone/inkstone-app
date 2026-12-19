package moe.boundless.desktop.ui.textreplace

import moe.boundless.core.model.reader.replace.TextReplaceEngine
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.feature.settings.textreplace.ReplaceSource
import moe.boundless.feature.settings.textreplace.TextReplaceGroup
import kotlin.math.abs

/** The decisions of the Text Replacement page that need no screen: what a row says, what the editor allows, how far a rule moves. */
internal object ReplaceRules {
    /** The longest pattern or replacement a row quotes before it is cut. */
    private const val QUOTE_LIMIT = 48

    /** A pattern or replacement as a row quotes it: one line, tabs and line breaks written out, cut with an ellipsis when long. */
    fun quote(text: String): String {
        val line =
            text
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\r", "\\n")
                .replace("\t", "\\t")
        return if (line.length <= QUOTE_LIMIT) line else line.take(QUOTE_LIMIT - 1).trimEnd() + "\u2026"
    }

    /** What the list calls the rule: its name, else its pattern as one short line. */
    fun labelOf(rule: TextReplaceRule): String = rule.name.trim().ifEmpty { quote(rule.pattern) }

    /** What a rule does and where, in two short lines: the change, then how and to what it applies. */
    fun summaryOf(rule: TextReplaceRule): String {
        val change =
            if (rule.replacement.isEmpty()) {
                TextReplaceText.removes(quote(rule.pattern))
            } else {
                TextReplaceText.replaces(quote(rule.pattern), quote(rule.replacement))
            }
        val applies =
            when {
                rule.applyToContent && rule.applyToTitle -> TextReplaceText.APPLIES_BOTH
                rule.applyToContent -> TextReplaceText.APPLIES_TEXT
                rule.applyToTitle -> TextReplaceText.APPLIES_TITLES
                else -> null
            }
        val notes =
            listOfNotNull(
                if (rule.failing) TextReplaceText.FAILING else applies,
                TextReplaceText.PLAIN.takeIf { !rule.isRegex },
                TextReplaceText.CHOSEN_SOURCES.takeIf { rule.includeSources.isNotEmpty() },
                TextReplaceText.EXCLUDED_SOURCES.takeIf { rule.excludeSources.isNotEmpty() },
            )
        return if (notes.isEmpty()) change else change + "\n" + notes.joinToString(", ")
    }

    /** The subtitle of the Text Replacement row of the Novels page. */
    fun rowSummary(
        on: Int,
        total: Int,
    ): String = if (total == 0) TextReplaceText.ROW_EMPTY else TextReplaceText.summary(on, total)

    /** The sources a rule is limited to or kept out of, as a row says them: the name of one, else how many. */
    fun sourcesLabel(
        ids: List<String>,
        sources: List<ReplaceSource>,
    ): String =
        when (ids.size) {
            0 -> TextReplaceText.NONE_CHOSEN
            1 -> sources.firstOrNull { it.id == ids.first() }?.name ?: ids.first()
            else -> TextReplaceText.sourceCount(ids.size)
        }

    /** The choices of a source picker: every source, then the ones the rule names that are no longer installed, so they can be taken out. */
    fun pickerChoices(
        sources: List<ReplaceSource>,
        selected: List<String>,
    ): List<ReplaceSource> = sources + selected.filter { id -> sources.none { it.id == id } }.map { ReplaceSource(it, it) }

    /** The choices whose name holds [query], ignoring case; all of them for a blank query. */
    fun filtered(
        choices: List<ReplaceSource>,
        query: String,
    ): List<ReplaceSource> {
        val needle = query.trim()
        return if (needle.isEmpty()) choices else choices.filter { it.name.contains(needle, ignoreCase = true) }
    }

    /** The ids of [chosen] that are in [choices], in the order of [choices]. */
    fun inOrder(
        choices: List<ReplaceSource>,
        chosen: Set<String>,
    ): List<String> = choices.map { it.id }.filter { it in chosen }

    /** Why the pattern cannot be saved, or null; nothing is said while the field is still empty. */
    fun patternProblem(
        pattern: String,
        isRegex: Boolean,
        replacement: String,
    ): String? = if (pattern.isEmpty()) null else TextReplaceEngine.validate(pattern, isRegex, replacement)

    /** The problem to show beside the switches: no place to apply the rule to, or a pattern that ran past the preview budget. */
    fun otherProblem(
        applyToContent: Boolean,
        applyToTitle: Boolean,
        timedOut: Boolean,
    ): String? =
        when {
            !applyToContent && !applyToTitle -> TextReplaceText.PROBLEM_SCOPE
            timedOut -> TextReplaceText.PROBLEM_SLOW
            else -> null
        }

    /** True when the rule can be saved. */
    fun canSave(
        pattern: String,
        isRegex: Boolean,
        replacement: String,
        applyToContent: Boolean,
        applyToTitle: Boolean,
        timedOut: Boolean,
    ): Boolean = TextReplaceEngine.validate(pattern, isRegex, replacement) == null && (applyToContent || applyToTitle) && !timedOut

    /** Every rule in the order they run, from the groups the page shows. */
    fun runOrder(groups: List<TextReplaceGroup>): List<TextReplaceRule> =
        groups.flatMap { it.rules }.sortedWith(compareBy<TextReplaceRule> { it.order }.thenBy { it.id })

    /**
     * How many places in the run order [id] moves to pass its neighbour in the group the page shows it in: [earlier] toward the top
     * of the group, else toward the foot. The run order spans every group, so a rule whose neighbour is further away moves more
     * than one place. 0 when the rule is first or last of its group, or unknown.
     */
    fun steps(
        runOrder: List<TextReplaceRule>,
        group: List<TextReplaceRule>,
        id: String,
        earlier: Boolean,
    ): Int {
        val at = group.indexOfFirst { it.id == id }
        val neighbour = group.getOrNull(if (earlier) at - 1 else at + 1) ?: return 0
        if (at < 0) return 0
        val from = runOrder.indexOfFirst { it.id == id }
        val to = runOrder.indexOfFirst { it.id == neighbour.id }
        return if (from < 0 || to < 0) 0 else abs(from - to)
    }

    /** The rules of the group of [id] in the order the page shows them, or an empty list. */
    fun groupOf(
        groups: List<TextReplaceGroup>,
        id: String,
    ): List<TextReplaceRule> = groups.firstOrNull { group -> group.rules.any { it.id == id } }?.rules.orEmpty()

    /** The groups without the rules in [hidden], and without a group that has none left. */
    fun without(
        groups: List<TextReplaceGroup>,
        hidden: Set<String>,
    ): List<TextReplaceGroup> =
        if (hidden.isEmpty()) {
            groups
        } else {
            groups.map { group -> group.copy(rules = group.rules.filter { it.id !in hidden }) }.filter { it.rules.isNotEmpty() }
        }

    /** The name a group is filed under on the page. */
    fun groupName(name: String): String = name.ifEmpty { TextReplaceText.DEFAULT_GROUP }

    /** A rules file name with the extension the file is read back by. */
    fun withExtension(name: String): String = if ('.' in name) name else "$name.json"
}
