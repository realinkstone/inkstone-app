package moe.boundless.feature.settings.search

/** A stretch of a result's label, set heavier when it is a word the reader typed. */
public data class LabelRun(
    val text: String,
    val hit: Boolean,
)

/** An entry that matched, with the label cut into [runs] for the words that hit and its [position] in the index searched. */
public data class SettingsSearchMatch(
    val entry: SettingsSearchEntry,
    val runs: List<LabelRun>,
    val position: Int,
)

/** The search over the settings index: every word of the query must be somewhere in an entry, in any case and any order. */
public object SettingsSearch {
    /** The words of [query]: lower case, split on white space, none empty. */
    public fun words(query: String): List<String> = query.lowercase().split(WHITE_SPACE).filter { it.isNotEmpty() }

    /**
     * The entries of [index] that hold every word of [query], an entry whose own label holds them all first and the rest in the order
     * of the index. A query with no words finds nothing.
     */
    public fun find(
        query: String,
        index: List<SettingsSearchEntry> = SettingsSearchIndex.entries,
    ): List<SettingsSearchMatch> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        val (inLabel, elsewhere) =
            index
                .withIndex()
                .filter { (_, entry) ->
                    val haystack = haystackOf(entry)
                    words.all { it in haystack }
                }.partition { (_, entry) ->
                    val label = entry.label.lowercase()
                    words.all { it in label }
                }
        return (inLabel + elsewhere).map { (position, entry) -> SettingsSearchMatch(entry, runsOf(entry.label, words), position) }
    }

    /** [label] cut into runs, every stretch that a word of [words] covers marked as a hit. */
    public fun runsOf(
        label: String,
        words: List<String>,
    ): List<LabelRun> {
        if (label.isEmpty()) return emptyList()
        val lower = label.lowercase()
        // Lower casing can change a length (a dotted capital I), so a label whose lengths differ is left unmarked rather than misaligned.
        if (lower.length != label.length) return listOf(LabelRun(label, hit = false))
        val marked = BooleanArray(label.length)
        for (word in words) {
            var from = lower.indexOf(word)
            while (from >= 0) {
                for (i in from until from + word.length) marked[i] = true
                from = lower.indexOf(word, from + word.length)
            }
        }
        val runs = ArrayList<LabelRun>()
        var start = 0
        for (i in 1..label.length) {
            if (i == label.length || marked[i] != marked[start]) {
                runs += LabelRun(label.substring(start, i), marked[start])
                start = i
            }
        }
        return runs
    }

    private fun haystackOf(entry: SettingsSearchEntry): String =
        listOfNotNull(
            entry.label,
            entry.section,
            entry.subtitle,
            entry.aliases.ifEmpty {
                null
            },
        ).joinToString(" ").lowercase()

    private val WHITE_SPACE = Regex("\\s+")
}
