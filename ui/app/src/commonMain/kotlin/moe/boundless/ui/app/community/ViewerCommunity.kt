package moe.boundless.ui.app.community

import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.Medal

/** What the reader's own card wears: the look of their guild, whose frame it takes, and the Season chip of its finish. */
public data class ViewerCommunity(
    val look: Look? = null,
    val medal: Medal? = null,
    val place: Int? = null,
    val member: Boolean = false,
    /** The guild itself, for the card the Guilds segment opens with. */
    val guild: GuildCard? = null,
) {
    public companion object {
        /** The viewer of a guild card, or nobody. */
        public fun of(card: GuildCard?): ViewerCommunity =
            if (card == null) ViewerCommunity() else ViewerCommunity(card.look, card.medal, card.seasonRank, member = true, guild = card)
    }
}
