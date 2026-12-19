package moe.boundless.ui.app.library

import androidx.compose.runtime.Composable
import moe.boundless.feature.library.CardInfo
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_card_info_chapters
import org.jetbrains.compose.resources.stringResource

/** The line under a grid title: the status, the episode count and the tracker score, in the words of the app. */
@Composable
internal fun cardInfoText(info: CardInfo): String {
    val status = info.status?.let { stringResource(it.filterLabelRes()) }
    val chapters = info.chapters?.let { stringResource(Res.string.library_card_info_chapters, it) }
    return CardInfoText.join(status, chapters, info.score)
}

/** The joining of the parts, apart from the words so a test pins it. */
internal object CardInfoText {
    /** The parts that exist, with a middle dot between them. */
    fun join(vararg parts: String?): String = parts.filterNotNull().joinToString(SEPARATOR)

    private const val SEPARATOR = " · "
}
