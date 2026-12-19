package moe.boundless.ui.app.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_info_how_step_one
import moe.boundless.ui.app.resources.browse_info_how_step_three
import moe.boundless.ui.app.resources.browse_info_how_step_two
import moe.boundless.ui.app.resources.browse_info_how_title
import moe.boundless.ui.app.resources.browse_info_notes_more
import moe.boundless.ui.app.resources.browse_info_notes_title
import moe.boundless.ui.app.resources.browse_info_source_body
import moe.boundless.ui.app.resources.browse_info_source_title
import moe.boundless.ui.app.resources.browse_info_tagline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.fadeUp
import org.jetbrains.compose.resources.stringResource

/** The column of a step's numeral: as wide as the widest digit at its size. */
private const val STEP_NUMERAL_DP = 34

/** The widest the words of the Boundless page run, so a wide window does not stretch a line across it. */
private const val INFO_MAX_DP = 640

/**
 * The Boundless page, where Browse opens on a fresh install and what its tab shows afterwards: what the app is in one line, how it
 * works in three numbered steps, the way to add a source, and what to know. It says what the app does not do, in plain words.
 */
@Composable
internal fun BoundlessInfoPage(
    frame: BrowseFrame,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(1),
        modifier = modifier.fillMaxSize().testTag(BrowseTags.INFO),
        state = frame.gridState,
        contentPadding = PaddingValues(bottom = frame.bottomInset + 32.dp),
    ) {
        item(key = HEADER_KEY, contentType = HEADER_CONTENT_TYPE, span = { GridItemSpan(maxLineSpan) }) { frame.header() }
        item(key = INFO_KEY, span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                InfoBody(frame, onOpenSources, Modifier.widthIn(max = INFO_MAX_DP.dp))
            }
        }
    }
}

private const val INFO_KEY = "info"

@Composable
private fun InfoBody(
    frame: BrowseFrame,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val steps =
        listOf(
            stringResource(Res.string.browse_info_how_step_one),
            stringResource(Res.string.browse_info_how_step_two),
            stringResource(Res.string.browse_info_how_step_three),
        )
    Column(modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).padding(top = 30.dp)) {
        BasicText(
            stringResource(Res.string.browse_info_tagline),
            Modifier.fadeUp(frame.entrances, "info:tagline", 0, frame.animate).semantics { heading() },
            style = MintType.figure(fonts).copy(fontSize = 34.sp, lineHeight = 38.sp),
        )
        Hairline(Modifier.padding(top = 28.dp))
        MonoLabel(
            stringResource(Res.string.browse_info_how_title),
            Modifier.padding(top = 22.dp).fadeUp(frame.entrances, "info:how", 1, frame.animate).semantics { heading() },
        )
        steps.forEachIndexed { index, step ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .fadeUp(frame.entrances, "info:step:$index", index + 2, frame.animate),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // One width for every numeral, so the words of each step start on one line.
                MintNumeral(
                    (index + 1).toString(),
                    Modifier.width(STEP_NUMERAL_DP.dp).padding(top = 2.dp),
                    size = 44.sp,
                    color = MintColors.Dim,
                )
                BasicText(step, Modifier.weight(1f).padding(top = 6.dp), style = MintType.body(fonts).copy(color = MintColors.Bone))
            }
        }
        Hairline(Modifier.padding(top = 28.dp))
        Column(Modifier.padding(top = 24.dp).fadeUp(frame.entrances, "info:source", 5, frame.animate)) {
            BasicText(
                stringResource(Res.string.browse_info_source_body),
                style = MintType.body(fonts),
            )
            MintButton(
                text = stringResource(Res.string.browse_info_source_title),
                onClick = onOpenSources,
                modifier = Modifier.padding(top = 18.dp).testTag(BrowseTags.INFO_ACTION),
            )
        }
        MonoLabel(
            stringResource(Res.string.browse_info_notes_title),
            Modifier.padding(top = 36.dp).semantics { heading() },
        )
        BasicText(
            stringResource(Res.string.browse_info_notes_more),
            Modifier.padding(top = 10.dp),
            style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 14.sp, lineHeight = 21.sp),
        )
    }
}
