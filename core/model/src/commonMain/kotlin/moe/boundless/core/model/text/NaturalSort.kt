package moe.boundless.core.model.text

/**
 * The order imported chapter and page names read in: "Chapter 2" before "Chapter 10", unlike a plain string sort, and a name with no
 * number in it after every numbered one, so a "Bonus.txt" does not jump to the front for starting with a B. A name splits into
 * runs of digits and runs of anything else; digit runs compare as numbers, the rest ignoring case.
 */
public object NaturalSort : Comparator<String> {
    override fun compare(
        a: String,
        b: String,
    ): Int {
        val left = runsOf(a)
        val right = runsOf(b)
        val leftHasNumber = left.any { it is Run.Number }
        val rightHasNumber = right.any { it is Run.Number }
        if (leftHasNumber != rightHasNumber) return if (leftHasNumber) -1 else 1
        for (i in 0 until minOf(left.size, right.size)) {
            val l = left[i]
            val r = right[i]
            val order =
                if (l is Run.Number && r is Run.Number) {
                    l.value.compareTo(r.value)
                } else {
                    l.text.lowercase().compareTo(r.text.lowercase())
                }
            if (order != 0) return order
        }
        return left.size.compareTo(right.size)
    }

    /** [names] in natural order. The sort is stable, so two equal names keep the order they came in. */
    public fun sorted(names: List<String>): List<String> = names.sortedWith(this)

    private sealed interface Run {
        val text: String

        class Number(
            override val text: String,
            val value: Double,
        ) : Run

        class Words(
            override val text: String,
        ) : Run
    }

    private val pattern = Regex("""\d+\.\d+|\d+|\D+""")

    private fun runsOf(value: String): List<Run> =
        pattern
            .findAll(value)
            .map { match ->
                val token = match.value
                val number = token.toDoubleOrNull()
                if (number != null && token.first().isDigit()) Run.Number(token, number) else Run.Words(token)
            }.toList()
}
