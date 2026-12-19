package moe.boundless.ui.app.library

import moe.boundless.feature.library.ContinueCard

/** What a Continue card's bar shows. Pure, so a test pins it. */
internal object ContinueLines {
    /** How far the bar fills, 0 to 1000: the title's progress. */
    fun barPermille(card: ContinueCard): Int? = card.progressPermille
}
