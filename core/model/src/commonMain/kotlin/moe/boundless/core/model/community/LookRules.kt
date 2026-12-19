package moe.boundless.core.model.community

import kotlin.math.pow

/** Who may pick a cosmetic right now. */
public enum class FrameAccess {
    /** Anyone, or a founder level that is held: it can be chosen. */
    Free,

    /** Won in a season, shown but never chosen or written. */
    Earned,

    /** Needs a higher founder level than the guild has. */
    Locked,
}

/** A fault in a look the server would refuse. The UI turns each into words. */
public sealed interface LookIssue {
    public data class FrameLocked(
        val frame: LookFrame,
    ) : LookIssue

    public data class FrameEarned(
        val frame: LookFrame,
    ) : LookIssue

    public data class PatternLocked(
        val pattern: LookPattern,
    ) : LookIssue

    public data class TagStyleLocked(
        val style: TagStyle,
    ) : LookIssue

    /** [field] is `c0` or `c1`. */
    public data class BadColour(
        val field: String,
    ) : LookIssue

    /** The tag pill is under 3:1 against [field], the worse of the two colours. */
    public data class LowContrast(
        val field: String,
        val ratio: Double,
    ) : LookIssue
}

/** The contrast of a look: the pill colour that reads best and its ratio against each banner colour. */
public data class ContrastReport(
    val pillHex: String,
    val ratioC0: Double,
    val ratioC1: Double,
) {
    /** Both colours reach the minimum. */
    public val passes: Boolean get() = ratioC0 >= MIN_CONTRAST && ratioC1 >= MIN_CONTRAST
}

/** The least ratio between the tag pill and a banner colour. */
public const val MIN_CONTRAST: Double = 3.0

/**
 * The cosmetic rules the apps check before they ask the server, so a reader sees the fault at once. The server stays the judge:
 * it checks the same things and its answer wins.
 */
public object LookRules {
    private const val WHITE = "#FFFFFF"
    private const val BLACK = "#000000"

    /** The founder level at which paid cosmetics open: Supporter. */
    public const val SUPPORTER_LEVEL: Int = 1

    /** Whether [hex] is a `#RRGGBB` colour. */
    public fun isHex(hex: String): Boolean = hex.length == 7 && hex[0] == '#' && hex.drop(1).all { it.isHexDigit() }

    /** Whether the founder level reaches the paid cosmetics. */
    public fun paidOpen(founderLevel: Int): Boolean = founderLevel >= SUPPORTER_LEVEL

    public fun frameAccess(
        frame: LookFrame,
        founderLevel: Int,
    ): FrameAccess =
        when (frame) {
            LookFrame.Plain, LookFrame.Edge, LookFrame.Duo -> FrameAccess.Free
            LookFrame.Aurora, LookFrame.Sheen -> if (paidOpen(founderLevel)) FrameAccess.Free else FrameAccess.Locked
            LookFrame.Gold, LookFrame.Silver, LookFrame.Bronze -> FrameAccess.Earned
        }

    public fun patternAccess(
        pattern: LookPattern,
        founderLevel: Int,
    ): FrameAccess = if (pattern == LookPattern.Lines || paidOpen(founderLevel)) FrameAccess.Free else FrameAccess.Locked

    public fun tagStyleAccess(
        style: TagStyle,
        founderLevel: Int,
    ): FrameAccess = if (style == TagStyle.Plain || paidOpen(founderLevel)) FrameAccess.Free else FrameAccess.Locked

    /**
     * The pill colour (white or black) that reads best on both banner colours, with its ratio on each. A colour that does not
     * parse counts as ratio 0 so it never passes.
     */
    public fun contrast(look: Look): ContrastReport {
        val a = luminance(look.c0)
        val b = luminance(look.c1)
        return listOf(WHITE to 1.0, BLACK to 0.0)
            .map { (pill, lum) ->
                ContrastReport(pill, ratio(lum, a), ratio(lum, b))
            }.maxBy { minOf(it.ratioC0, it.ratioC1) }
    }

    /**
     * Every reason the server would refuse [look] for a guild of [founderLevel]. [current] is the look the guild already has: a
     * metal frame it already wears is kept and never counted as a fault.
     */
    public fun issues(
        look: Look,
        founderLevel: Int,
        current: Look? = null,
    ): List<LookIssue> =
        buildList {
            if (!isHex(look.c0)) add(LookIssue.BadColour("c0"))
            if (!isHex(look.c1)) add(LookIssue.BadColour("c1"))
            when (frameAccess(look.frame, founderLevel)) {
                FrameAccess.Locked -> add(LookIssue.FrameLocked(look.frame))
                FrameAccess.Earned -> if (current?.frame != look.frame) add(LookIssue.FrameEarned(look.frame))
                FrameAccess.Free -> Unit
            }
            if (patternAccess(look.pattern, founderLevel) == FrameAccess.Locked) add(LookIssue.PatternLocked(look.pattern))
            if (tagStyleAccess(look.tagStyle, founderLevel) == FrameAccess.Locked) add(LookIssue.TagStyleLocked(look.tagStyle))
            if (isHex(look.c0) && isHex(look.c1)) {
                val report = contrast(look)
                if (report.ratioC0 < MIN_CONTRAST) add(LookIssue.LowContrast("c0", report.ratioC0))
                if (report.ratioC1 < MIN_CONTRAST) add(LookIssue.LowContrast("c1", report.ratioC1))
            }
        }

    /** WCAG relative luminance of a `#RRGGBB` colour, or -1 when it does not parse. */
    internal fun luminance(hex: String): Double {
        if (!isHex(hex)) return -1.0

        fun channel(from: Int): Double {
            val v = hex.substring(from, from + 2).toInt(HEX_RADIX) / CHANNEL_MAX
            return if (v <= LINEAR_KNEE) v / LINEAR_DIVISOR else ((v + GAMMA_OFFSET) / GAMMA_SCALE).pow(GAMMA)
        }
        return R_WEIGHT * channel(1) + G_WEIGHT * channel(3) + B_WEIGHT * channel(5)
    }

    private fun ratio(
        pill: Double,
        colour: Double,
    ): Double {
        if (colour < 0) return 0.0
        val hi = maxOf(pill, colour)
        val lo = minOf(pill, colour)
        return (hi + FLARE) / (lo + FLARE)
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private const val HEX_RADIX = 16
    private const val CHANNEL_MAX = 255.0
    private const val LINEAR_KNEE = 0.03928
    private const val LINEAR_DIVISOR = 12.92
    private const val GAMMA_OFFSET = 0.055
    private const val GAMMA_SCALE = 1.055
    private const val GAMMA = 2.4
    private const val R_WEIGHT = 0.2126
    private const val G_WEIGHT = 0.7152
    private const val B_WEIGHT = 0.0722
    private const val FLARE = 0.05
}
