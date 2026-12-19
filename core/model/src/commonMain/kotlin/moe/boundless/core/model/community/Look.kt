package moe.boundless.core.model.community

/** The banner pattern of a guild card. Dots and waves need a founder. */
public enum class LookPattern(
    public val key: String,
) {
    Lines("lines"),
    Dots("dots"),
    Waves("waves"),
    ;

    public companion object {
        /** The pattern a server word names, or lines when the word is unknown. */
        public fun of(key: String?): LookPattern = entries.firstOrNull { it.key == key } ?: Lines
    }
}

/** The frame round a card. Plain, edge and duo are free, aurora and sheen need a founder, the metals are won in a season. */
public enum class LookFrame(
    public val key: String,
) {
    Plain("plain"),
    Edge("edge"),
    Duo("duo"),
    Aurora("aurora"),
    Sheen("sheen"),
    Gold("gold"),
    Silver("silver"),
    Bronze("bronze"),
    ;

    /** True for the three season metals, which the server sets and no client may write. */
    public val isMetal: Boolean get() = this == Gold || this == Silver || this == Bronze

    public companion object {
        /** The frame a server word names, or plain when the word is unknown. */
        public fun of(key: String?): LookFrame = entries.firstOrNull { it.key == key } ?: Plain
    }
}

/** How the guild tag is drawn on its pill. Outline and solid need a founder. */
public enum class TagStyle(
    public val key: String,
) {
    Plain("plain"),
    Outline("outline"),
    Solid("solid"),
    ;

    public companion object {
        /** The style a server word names, or plain when the word is unknown. */
        public fun of(key: String?): TagStyle = entries.firstOrNull { it.key == key } ?: Plain
    }
}

/** A card's cosmetics. [c0] and [c1] are `#RRGGBB`. */
public data class Look(
    val pattern: LookPattern,
    val c0: String,
    val c1: String,
    val frame: LookFrame,
    val tagStyle: TagStyle,
)
