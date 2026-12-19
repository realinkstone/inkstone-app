package moe.boundless.kmp.player.logic

/** Orders names the way a person reads them: "Episode 2" before "Episode 10". */
internal object NaturalOrder : Comparator<String> {
    private val CHUNK = Regex("""\d+|\D+""")

    override fun compare(
        a: String,
        b: String,
    ): Int {
        val left = CHUNK.findAll(a.lowercase()).map { it.value }.toList()
        val right = CHUNK.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(left.size, right.size)) {
            val x = left[i]
            val y = right[i]
            val byNumber = if (x[0].isDigit() && y[0].isDigit()) compareNumbers(x, y) else 0
            val result = if (byNumber != 0) byNumber else x.compareTo(y)
            if (result != 0) return result
        }
        return left.size.compareTo(right.size)
    }

    private fun compareNumbers(
        x: String,
        y: String,
    ): Int {
        val a = x.trimStart('0')
        val b = y.trimStart('0')
        return if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)
    }
}
