package moe.boundless.kmp.library.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import moe.boundless.feature.library.CardInfo
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.badgeStyle

/** The line under a grid title: the status, the chapter count and the tracker score, in the words of the app. */
@Composable
internal fun cardInfoText(info: CardInfo): String {
    val status = info.status?.badgeStyle()?.let { stringResource(it.label) }
    val chapters = info.chapters?.let { stringResource(R.string.library_card_info_chapters, it) }
    return CardInfoText.join(status, chapters, info.score)
}

/** The joining of the parts, apart from the words so a test pins it. */
internal object CardInfoText {
    /** The parts that exist, with a middle dot between them. */
    fun join(vararg parts: String?): String = parts.filterNotNull().joinToString(SEPARATOR)

    private const val SEPARATOR = " \u00b7 "
}
