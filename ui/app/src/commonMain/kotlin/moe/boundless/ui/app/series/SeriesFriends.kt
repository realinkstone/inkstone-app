package moe.boundless.ui.app.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.feature.social.friends.StripPhase
import moe.boundless.feature.social.friends.TitleFriendsStripUiState
import moe.boundless.ui.app.community.PersonAvatar
import moe.boundless.ui.app.community.mintNote
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.series_friends
import moe.boundless.ui.app.resources.series_friends_at
import moe.boundless.ui.app.resources.series_friends_many
import moe.boundless.ui.app.resources.series_friends_more
import moe.boundless.ui.app.resources.series_friends_one
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.stringResource

/** Test tag of the friends section of the title page. */
public const val SERIES_FRIENDS_TAG: String = "series_friends"

private const val FACES = 5

/** Which friends read this title: their faces, a count and where the first one is. Nothing while there is nothing to say. */
@Composable
internal fun FriendsReading(state: TitleFriendsStripUiState) {
    if (state.phase != StripPhase.Ready || state.friends.isEmpty()) return
    val fonts = LocalMintFonts.current
    val shown = state.friends.take(FACES)
    val first = shown.first()
    val summary =
        if (state.total == 1) {
            stringResource(Res.string.series_friends_one)
        } else {
            stringResource(Res.string.series_friends_many, state.total)
        }
    val name = first.person.displayName.ifBlank { first.person.username }
    val at = first.chapter?.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.series_friends_at, name, it) } ?: name
    Field(stringResource(Res.string.series_friends)) {
        Row(
            Modifier.testTag(SERIES_FRIENDS_TAG),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row {
                shown.forEachIndexed { index, reading ->
                    Box(Modifier.offset(x = (-5 * index).dp)) { PersonAvatar(reading.person, size = 34.dp) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(summary, style = MintType.title(fonts))
                BasicText(at, style = mintNote(fonts), maxLines = 2)
            }
            val extra = state.total - shown.size
            if (extra >
                0
            ) {
                BasicText(
                    stringResource(Res.string.series_friends_more, extra),
                    Modifier.padding(end = 4.dp),
                    style = MintType.title(fonts),
                )
            }
        }
    }
}
