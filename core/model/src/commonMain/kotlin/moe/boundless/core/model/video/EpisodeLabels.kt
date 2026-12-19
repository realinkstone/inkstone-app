package moe.boundless.core.model.video

/**
 * The short names an episode goes by in History, the Continue rail and the Discord card: "S2 · EP 5" when its season is known and
 * "Episode 5" when it is not. Pure.
 */
public object EpisodeLabels {
    private val seasonName = Regex("^\\s*season\\s*0*(\\d+)\\s*$", RegexOption.IGNORE_CASE)
    private val seasonId = Regex("^\\s*s0*(\\d+)\\s*$", RegexOption.IGNORE_CASE)

    /** The separator between the parts of a label. */
    public const val SEPARATOR: String = " · "

    /** "S2" for the season "Season 2" or the id `s2`, the label itself for Specials, OVAs and Movies, null when neither is known. */
    public fun seasonTag(
        seasonId: String?,
        seasonLabel: String?,
    ): String? {
        val label = seasonLabel?.trim().orEmpty()
        seasonName.find(label)?.let { return "S" + it.groupValues[1] }
        if (label.isEmpty()) {
            seasonId?.let { raw -> this.seasonId.find(raw)?.let { return "S" + it.groupValues[1] } }
            return null
        }
        return label
    }

    /** "EP 5", or null for an episode with no number. */
    public fun numberTag(number: Double?): String? = number?.takeIf { it > 0.0 }?.let { "EP ${EpisodeNames.formatNumber(it)}" }

    /** "S2 · EP 5" when the season and the number are known, the season alone without a number, null without a season. */
    public fun short(
        seasonTag: String?,
        number: Double?,
    ): String? {
        val tag = numberTag(number) ?: return seasonTag?.takeIf { it.isNotBlank() }
        val season = seasonTag?.takeIf { it.isNotBlank() } ?: return null
        return season + SEPARATOR + tag
    }

    /** "Episode 5", or null for an episode with no number. */
    public fun long(number: Double?): String? = number?.takeIf { it > 0.0 }?.let { "Episode ${EpisodeNames.formatNumber(it)}" }

    /**
     * The label a history row and a presence card carry: "S2 · EP 5" with a known season, else "Episode 5", else [fallback] (the
     * source's own name for it), else "Episode".
     */
    public fun of(
        seasonId: String?,
        seasonLabel: String?,
        number: Double?,
        fallback: String? = null,
    ): String =
        short(seasonTag(seasonId, seasonLabel), number)
            ?: long(number)
            ?: fallback?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Episode"
}
