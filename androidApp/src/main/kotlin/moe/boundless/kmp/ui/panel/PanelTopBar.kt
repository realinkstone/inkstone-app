package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.Metrics
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the panel top bar (`tab_header.dart`). Pure, so a test pins them. */
internal object PanelTopBars {
    /** The brand mark beside the title. */
    const val MARK_DP = 28

    /** The gap between the mark and the title. */
    const val MARK_GAP_DP = 10

    /** The space above and below a tab header's title row (`TabHeader` pads 12 and 4). */
    const val HEADER_TOP_DP = 12
    const val HEADER_BOTTOM_DP = 4

    /** The height of an icon button, which the title row of a tab with buttons keeps. */
    const val BUTTON_ROW_DP = 48

    /** The inset the stock bar already gives a title that has no navigation icon. */
    const val STOCK_TITLE_INSET_DP = 16

    /** The extra start inset that brings a title with no navigation icon to the screen gutter. */
    val titleInsetDp: Int = Metrics.SCREEN_GUTTER.toInt() - STOCK_TITLE_INSET_DP

    /** The title role: the title, or the larger h1 for a prominent title in Liquid Glass. */
    fun titleRole(
        liquidGlass: Boolean,
        prominent: Boolean,
    ): TextRole = if (liquidGlass && prominent) TextRole.H1 else TextRole.Title
}

/**
 * The top bar of a tab or a settings page: a native bar with a clear container, the title in the title type at the screen gutter,
 * an optional [brandMark] before it, an optional [subtitle] under it (the Library count line), and its actions in the muted ink.
 * [prominent] sets the title in the larger h1 in Liquid Glass, as the Library does. Pass [navigationIcon] for a pushed page. The
 * title is a heading to a screen reader.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    brandMark: Boolean = false,
    prominent: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    minContentHeight: Dp = PanelTopBars.BUTTON_ROW_DP.dp,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val theme = MaterialTheme.panel
    val titleStyle = remember(theme, prominent) { theme.typography.style(PanelTopBars.titleRole(theme.isGlass, prominent)) }
    val subtitleStyle = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
    if (navigationIcon == null) {
        TabHeader(
            title = title,
            subtitle = subtitle,
            brandMark = brandMark,
            titleStyle = titleStyle,
            subtitleStyle = subtitleStyle,
            titleContent = titleContent,
            minContentHeight = minContentHeight,
            modifier = modifier,
            actions = actions,
        )
        return
    }
    TopAppBar(
        title = {
            if (titleContent != null) {
                titleContent()
                return@TopAppBar
            }
            Row(
                modifier = Modifier.padding(start = if (navigationIcon == null) PanelTopBars.titleInsetDp.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (brandMark) {
                    BrandMark(size = PanelTopBars.MARK_DP.dp)
                    Spacer(Modifier.width(PanelTopBars.MARK_GAP_DP.dp))
                }
                Column {
                    Text(
                        text = title,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) Text(text = subtitle, style = subtitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        modifier = modifier,
        navigationIcon = navigationIcon ?: {},
        actions = actions,
        colors = panelTopBarColors(),
    )
}

/**
 * The header of a tab (the Flutter `TabHeader`): the title at the screen gutter with 12 above and 4 below, tighter than the stock
 * 64 bar. [minContentHeight] holds the row to the height of the buttons whether or not this tab has any, so the title stays put
 * when the tab changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabHeader(
    title: String,
    subtitle: String?,
    brandMark: Boolean,
    titleStyle: TextStyle,
    subtitleStyle: TextStyle,
    titleContent: (@Composable () -> Unit)?,
    minContentHeight: Dp,
    modifier: Modifier,
    actions: @Composable RowScope.() -> Unit,
) {
    val colors = panelTopBarColors()
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.containerColor)
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(start = Metrics.SCREEN_GUTTER.dp, top = PanelTopBars.HEADER_TOP_DP.dp, end = Metrics.SCREEN_GUTTER.dp)
                .padding(bottom = PanelTopBars.HEADER_BOTTOM_DP.dp)
                .heightIn(min = minContentHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.titleContentColor) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (titleContent != null) {
                    titleContent()
                    return@Row
                }
                if (brandMark) {
                    BrandMark(size = PanelTopBars.MARK_DP.dp)
                    Spacer(Modifier.width(PanelTopBars.MARK_GAP_DP.dp))
                }
                Column {
                    Text(
                        text = title,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) Text(text = subtitle, style = subtitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides colors.actionIconContentColor) {
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelTopBarPreview() =
    PreviewLooks {
        Column {
            PanelTopBar(title = "History")
            PanelTopBar(
                title = "Library",
                subtitle = "128 titles",
                brandMark = true,
                prominent = true,
                actions = {
                    IconButton(onClick = {}) { Icon(Icons.Filled.Search, contentDescription = null) }
                    IconButton(onClick = {}) { Icon(Icons.Filled.MoreVert, contentDescription = null) }
                },
            )
        }
    }
