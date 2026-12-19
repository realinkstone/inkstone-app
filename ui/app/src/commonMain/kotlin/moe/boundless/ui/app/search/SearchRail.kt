package moe.boundless.ui.app.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.library.CaptionMono
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_rail_title
import moe.boundless.ui.app.resources.search_section_open
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

private const val ROW_CONTENT_TYPE = "source"
private const val TITLE_CONTENT_TYPE = "title"
private const val TITLE_KEY = "rail-title"
private val IconSize = 28.dp

/**
 * The sources that answered, failed or are still out, down the side of the results in a wide window: each with its icon and how far it
 * has got. A tap on a source with results scrolls to its block, a tap on one that failed opens its page, and one still out waits. A
 * right click, where the platform has one, offers the page of the source. It is how a long list of sources is crossed in one move.
 */
@Composable
internal fun SearchRail(
    rows: List<RailRow>,
    icons: Map<String, ImageRef>,
    onJump: (String) -> Unit,
    onOpenSource: (String) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(Res.string.search_rail_title)
    Row(modifier.width(RAIL_WIDTH_DP.dp).fillMaxHeight().testTag(SearchTags.RAIL)) {
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = title },
            contentPadding = PaddingValues(start = MintMetrics.Gutter, end = 10.dp, top = 4.dp, bottom = bottomInset + 12.dp),
        ) {
            item(key = TITLE_KEY, contentType = TITLE_CONTENT_TYPE) {
                MonoLabel(title, Modifier.padding(bottom = 6.dp).semantics { heading() })
            }
            items(rows, key = { it.sourceId }, contentType = { ROW_CONTENT_TYPE }) { row ->
                val own = row.iconUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(it, row.sourceId) }
                RailItem(row, own ?: icons[row.sourceId], onJump, onOpenSource)
            }
        }
        Hairline(vertical = true)
    }
}

@Composable
private fun RailItem(
    row: RailRow,
    icon: ImageRef?,
    onJump: (String) -> Unit,
    onOpenSource: (String) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val wrap = LocalTitleMenu.current
    val status = row.status
    val line = RailRules.lineOf(status).text()
    val openWords = stringResource(Res.string.search_section_open, row.name)
    val menu: () -> List<CardMenuEntry> = { listOf(CardMenuEntry(openWords) { onOpenSource(row.sourceId) }) }
    wrap(menu) {
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag(SearchTags.rail(row.sourceId))
                .clickable(enabled = RailRules.enabled(status), onClickLabel = openWords, role = Role.Button) {
                    if (RailRules.jumps(status)) onJump(row.sourceId) else onOpenSource(row.sourceId)
                }.padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceMark(row.name, icon, IconSize)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    row.name,
                    style = MintType.title(fonts).copy(fontSize = 14.sp, lineHeight = 18.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CaptionMono(line)
            }
        }
    }
}
