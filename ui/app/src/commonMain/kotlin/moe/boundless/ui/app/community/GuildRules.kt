package moe.boundless.ui.app.community

import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.InviteLink
import moe.boundless.core.model.community.JoinMode

/** The small decisions of the guild pages, kept out of the composables so they can be tested. */
internal object GuildRules {
    const val MAX_USES = 100
    private const val BAR_DIGITS = 5

    /** The banner colours a look can take from the picker. */
    val LookColours =
        listOf(
            "#4B3AED",
            "#3D6FE0",
            "#17AACB",
            "#12A37E",
            "#4DDBAB",
            "#CFF7E7",
            "#D62828",
            "#E8732A",
            "#FFC93F",
            "#E0447B",
            "#FFD6E8",
            "#8A3FE8",
        )

    /** The colours a rank can take. */
    val RankColours = listOf("#4B3AED", "#17AACB", "#12A37E", "#D62828", "#E8732A", "#FFC93F", "#E0447B", "#8A3FE8")

    /** A bar typed as text: digits only, five at most, null when empty. */
    fun barNumber(text: String): Int? = text.filter { it.isDigit() }.take(BAR_DIGITS).toIntOrNull()

    /** The uses of an invite after a step, kept between 1 and [MAX_USES]. */
    fun stepUses(
        uses: Int,
        delta: Int,
    ): Int = (uses + delta).coerceIn(1, MAX_USES)

    /** What a reader copies or shares of an invite: its link, or the bare token when the server gave no link. */
    fun inviteText(link: InviteLink): String = link.url ?: link.token

    /** The username a transfer names, without the leading at sign or spaces. */
    fun transferTarget(raw: String): String = raw.trim().removePrefix("@")

    /** A full open guild reads as a waitlist. */
    fun isWaitlist(card: GuildCard): Boolean = card.full && card.mode == JoinMode.Open

    /** The language filter after a tap: off when it is on, the device language when it is off. */
    fun toggleLanguage(
        current: String?,
        device: String,
    ): String? = if (current == null) device else null

    /** The mode filter after a tap on [tapped]: a second tap on the same mode clears it. */
    fun toggleMode(
        current: JoinMode?,
        tapped: JoinMode,
    ): JoinMode? = if (current == tapped) null else tapped

    /** Days to show for a cooldown: the whole days left and today. */
    fun cooldownDays(daysLeft: Int?): Int = (daysLeft ?: 0) + 1
}
