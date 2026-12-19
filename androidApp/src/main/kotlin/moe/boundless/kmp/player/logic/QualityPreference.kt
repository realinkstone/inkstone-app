package moe.boundless.kmp.player.logic

internal object QualityPreference {
    /**
     * The row a remembered pick lands on in [choices], or null for Auto (no pick, or a pick that has no row to show on). A stream with
     * sizes uses [maxHeight]: the row of that height, else the tallest below it, else, when the pick is under every row, the lowest (the
     * player plays the lowest then). A stream with no sizes uses [maxBitrate] the same way.
     */
    fun effective(
        choices: List<QualityChoice>,
        maxHeight: Int,
        maxBitrate: Int = 0,
    ): QualityChoice? =
        when {
            choices.isEmpty() -> null
            choices.first().sized -> if (maxHeight > 0) nearest(choices, maxHeight) { it.height } else null
            maxBitrate > 0 -> nearest(choices, maxBitrate) { it.bitrate }
            else -> null
        }

    private fun nearest(
        choices: List<QualityChoice>,
        max: Int,
        value: (QualityChoice) -> Int,
    ): QualityChoice =
        choices.firstOrNull { value(it) == max }
            ?: choices.filter { value(it) < max }.maxByOrNull(value)
            ?: choices.minBy(value)
}
