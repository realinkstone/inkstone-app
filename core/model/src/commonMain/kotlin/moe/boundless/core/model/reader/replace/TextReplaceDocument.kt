package moe.boundless.core.model.reader.replace

import kotlin.random.Random

/**
 * The text replacement rules and which titles switched them off (the Flutter `TextReplaceRulesStore` without its storage). Every
 * edit returns a new document and takes the time it happened at, so the merge of a restore or an iCloud pull never replaces rules
 * edited since the other side was written: it goes by id, with a timestamp per rule and a record of deletions. A rule with no
 * timestamp is never removed by a merge.
 */
public data class TextReplaceDocument(
    val rules: List<TextReplaceRule> = emptyList(),
    /** Rule ids that were deleted, with when. */
    val removed: Map<String, Long> = emptyMap(),
    val titles: Map<String, TitleReplaceOverride> = emptyMap(),
) {
    /** Every rule in the order they run. */
    public val ordered: List<TextReplaceRule> by lazy { rules.sortedWith(compareBy<TextReplaceRule> { it.order }.thenBy { it.id }) }

    /** The rules in run order, filed under their trimmed group names in the order each group first runs; the unnamed group is "". */
    public val grouped: List<Pair<String, List<TextReplaceRule>>> by lazy {
        val groups = LinkedHashMap<String, MutableList<TextReplaceRule>>()
        for (rule in ordered) groups.getOrPut(rule.group.trim()) { ArrayList() } += rule
        groups.map { it.key to it.value }
    }

    /** The rule with [id], or null. */
    public fun ruleById(id: String): TextReplaceRule? = rules.firstOrNull { it.id == id }

    /** What the title [mangaId] of [sourceId] switched off. */
    public fun titleOverride(
        sourceId: String,
        mangaId: String,
    ): TitleReplaceOverride = titles[titleReplaceKey(sourceId, mangaId)] ?: TitleReplaceOverride.None

    /** An id no rule has: the time and a random number, both in base 36. */
    public fun newId(
        now: Long,
        random: Random = Random,
    ): String {
        var id: String
        do {
            id = "${now.toString(RADIX)}-${random.nextLong(ID_RANGE).toString(RADIX)}"
        } while (ruleById(id) != null)
        return id
    }

    /** Adds [rule] at the end of the run order. Null when the list is full. */
    public fun add(
        rule: TextReplaceRule,
        now: Long,
    ): TextReplaceDocument? {
        if (rules.size >= TextReplaceRule.RULES_LIMIT) return null
        return copy(rules = rules + rule.copy(order = nextOrder(), updatedAt = now), removed = removed - rule.id)
    }

    /** Replaces the rule with the same id. Editing clears a failing flag. */
    public fun update(
        rule: TextReplaceRule,
        now: Long,
    ): TextReplaceDocument = edit(rule.id) { rule.copy(failing = false, updatedAt = now) }

    /** Switches one rule on or off. Switching on clears a failing flag. */
    public fun setEnabled(
        id: String,
        enabled: Boolean,
        now: Long,
    ): TextReplaceDocument = edit(id) { it.copy(enabled = enabled, failing = if (enabled) false else it.failing, updatedAt = now) }

    /** Switches every rule on or off. */
    public fun setAllEnabled(
        enabled: Boolean,
        now: Long,
    ): TextReplaceDocument =
        copy(
            rules =
                rules.map {
                    if (it.enabled == enabled && !(enabled && it.failing)) {
                        it
                    } else {
                        it.copy(enabled = enabled, failing = if (enabled) false else it.failing, updatedAt = now)
                    }
                },
        )

    /** Deletes a rule and remembers when. */
    public fun remove(
        id: String,
        now: Long,
    ): TextReplaceDocument {
        if (ruleById(id) == null) return this
        return copy(rules = rules.filter { it.id != id }, removed = trimmed(removed + (id to now)))
    }

    /** Deletes every rule and remembers when. */
    public fun removeAll(now: Long): TextReplaceDocument =
        if (rules.isEmpty()) this else copy(rules = emptyList(), removed = trimmed(removed + rules.associate { it.id to now }))

    /** Moves the rule at [from] to [to] in the run order, as a reorderable list reports it (a move down names the slot after it). */
    public fun move(
        from: Int,
        to: Int,
        now: Long,
    ): TextReplaceDocument {
        val sorted = ordered.toMutableList()
        if (from < 0 || from >= sorted.size) return this
        val target = (if (to > from) to - 1 else to).coerceIn(0, sorted.size - 1)
        if (target == from) return this
        sorted.add(target, sorted.removeAt(from))
        val numbers = sorted.withIndex().associate { (index, rule) -> rule.id to index }
        return copy(
            rules =
                rules.map { rule ->
                    numbers.getValue(rule.id).let { n ->
                        if (rule.order ==
                            n
                        ) {
                            rule
                        } else {
                            rule.copy(order = n, updatedAt = now)
                        }
                    }
                },
        )
    }

    /** Flags rules a pass timed out on, so they are skipped from now on. */
    public fun markFailing(
        ids: Collection<String>,
        now: Long,
    ): TextReplaceDocument = copy(rules = rules.map { if (it.id in ids && !it.failing) it.copy(failing = true, updatedAt = now) else it })

    /** Switches every rule off for one title, or back on. */
    public fun setTitleAll(
        sourceId: String,
        mangaId: String,
        all: Boolean,
        now: Long,
    ): TextReplaceDocument {
        val current = titleOverride(sourceId, mangaId)
        if (current.all == all) return this
        return copy(titles = titles + (titleReplaceKey(sourceId, mangaId) to current.copy(all = all, updatedAt = now)))
    }

    /** Switches one rule off for one title, or back on. */
    public fun setTitleRuleDisabled(
        sourceId: String,
        mangaId: String,
        ruleId: String,
        disabled: Boolean,
        now: Long,
    ): TextReplaceDocument {
        val current = titleOverride(sourceId, mangaId)
        if ((ruleId in current.disabledRuleIds) == disabled) return this
        val ids = if (disabled) current.disabledRuleIds + ruleId else current.disabledRuleIds - ruleId
        return copy(titles = titles + (titleReplaceKey(sourceId, mangaId) to current.copy(disabledRuleIds = ids, updatedAt = now)))
    }

    /** What [importRules] did. */
    public class Imported(
        public val document: TextReplaceDocument,
        public val added: Int,
        public val skipped: Int,
    )

    /**
     * Adds the rules of an export file under new ids, after the current ones. A rule identical to one already here is skipped, and
     * so is every rule once the list is full.
     */
    public fun importRules(
        incoming: List<TextReplaceRule>,
        now: Long,
        random: Random = Random,
    ): Imported {
        var document = this
        var added = 0
        var skipped = 0
        for (rule in incoming.sortedBy { it.order }) {
            val duplicate =
                document.rules.any {
                    it.pattern == rule.pattern &&
                        it.replacement == rule.replacement &&
                        it.isRegex == rule.isRegex &&
                        it.applyToContent == rule.applyToContent &&
                        it.applyToTitle == rule.applyToTitle
                }
            if (duplicate || document.rules.size >= TextReplaceRule.RULES_LIMIT) {
                skipped++
                continue
            }
            val fresh =
                TextReplaceRule(
                    id = document.newId(now, random),
                    pattern = rule.pattern,
                    replacement = rule.replacement,
                    name = rule.name.take(TextReplaceRule.NAME_LIMIT),
                    group = rule.group.take(TextReplaceRule.GROUP_LIMIT),
                    isRegex = rule.isRegex,
                    applyToContent = rule.applyToContent,
                    applyToTitle = rule.applyToTitle,
                    enabled = rule.enabled,
                    order = document.nextOrder(),
                    includeSources = rule.includeSources,
                    excludeSources = rule.excludeSources,
                    updatedAt = now,
                )
            document = document.copy(rules = document.rules + fresh)
            added++
        }
        return Imported(document, added, skipped)
    }

    /**
     * This document with [incoming] merged in. A rule goes by its id: the one edited last wins, a rule added on either side
     * stays, and a deletion wins over a rule it is newer than. The title switches with the newer time win. The same document
     * comes back when nothing changed.
     */
    public fun merge(incoming: TextReplaceDocument): TextReplaceDocument {
        val merged = rules.toMutableList()
        val gone = removed.toMutableMap()
        val switches = titles.toMutableMap()
        var changed = false

        for (rule in incoming.rules) {
            val removedAt = gone[rule.id]
            if (removedAt != null && removedAt >= rule.updatedAt) continue
            val index = merged.indexOfFirst { it.id == rule.id }
            if (index < 0) {
                merged += rule
                gone.remove(rule.id)
                changed = true
            } else if (rule.updatedAt > merged[index].updatedAt) {
                merged[index] = rule
                changed = true
            }
        }

        for ((id, at) in incoming.removed) {
            val index = merged.indexOfFirst { it.id == id }
            if (index >= 0) {
                val local = merged[index].updatedAt
                if (local > 0 && at > local) {
                    merged.removeAt(index)
                    gone[id] = at
                    changed = true
                }
            } else if ((gone[id] ?: -1L) < at) {
                gone[id] = at
                changed = true
            }
        }

        for ((key, title) in incoming.titles) {
            val local = switches[key]
            if (local == null || title.updatedAt > local.updatedAt) {
                switches[key] = title
                changed = true
            }
        }

        return if (changed) TextReplaceDocument(merged, trimmed(gone), switches) else this
    }

    private fun nextOrder(): Int = if (rules.isEmpty()) 0 else rules.maxOf { it.order } + 1

    private fun edit(
        id: String,
        change: (TextReplaceRule) -> TextReplaceRule,
    ): TextReplaceDocument {
        if (rules.none { it.id == id }) return this
        return copy(rules = rules.map { if (it.id == id) change(it) else it })
    }

    private fun trimmed(records: Map<String, Long>): Map<String, Long> =
        if (records.size <= MAX_REMOVALS) {
            records
        } else {
            records.entries
                .sortedByDescending { it.value }
                .take(MAX_REMOVALS)
                .associate { it.key to it.value }
        }

    /** The limits of the record. */
    public companion object {
        /** The most deletions remembered; the oldest go first. */
        public const val MAX_REMOVALS: Int = 1000

        private const val RADIX = 36
        private const val ID_RANGE = 1L shl 32
    }
}
