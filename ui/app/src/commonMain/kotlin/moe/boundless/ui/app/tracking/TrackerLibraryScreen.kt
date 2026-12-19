package moe.boundless.ui.app.tracking

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.tracking.screen.TrackerLibraryDestination
import moe.boundless.feature.tracking.screen.TrackerLibraryEvent
import moe.boundless.feature.tracking.screen.TrackerLibraryItem
import moe.boundless.feature.tracking.screen.TrackerLibraryUiState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.tl_all
import moe.boundless.ui.app.resources.tl_chip
import moe.boundless.ui.app.resources.tl_empty
import moe.boundless.ui.app.resources.tl_find
import moe.boundless.ui.app.resources.tl_in_library
import moe.boundless.ui.app.resources.tl_link
import moe.boundless.ui.app.resources.tl_linking
import moe.boundless.ui.app.resources.tl_no_match
import moe.boundless.ui.app.resources.tl_progress
import moe.boundless.ui.app.resources.tl_progress_of
import moe.boundless.ui.app.resources.tl_refresh
import moe.boundless.ui.app.resources.tl_retry
import moe.boundless.ui.app.resources.tl_search
import moe.boundless.ui.app.resources.tl_summary
import moe.boundless.ui.app.resources.tl_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Tracker Library page. */
public object TrackerLibraryTags {
    public const val SCREEN: String = "tracker_library_screen"
    public const val REFRESH: String = "tracker_library_refresh"
    public const val RETRY: String = "tracker_library_retry"
    public const val SEARCH: String = "tracker_library_search"
    public const val LINK: String = "tracker_library_link"

    public fun chip(name: String): String = "tracker_library_chip_$name"

    public fun item(remoteId: String): String = "tracker_library_item_$remoteId"

    public fun find(remoteId: String): String = "tracker_library_find_$remoteId"
}

private val CoverWidth = 44.dp
private val CoverHeight = 62.dp

/** The status, chapter and score of one row as a single dim line: the parts that exist, joined by commas. */
internal fun libraryDetail(
    status: String?,
    progress: String,
    score: String?,
): String = listOfNotNull(status, progress, score).joinToString(", ")

/**
 * The Tracker Library page in Mint: the reader's whole list at one tracker, a search, a pill for each status, which titles are
 * linked to the Library, and Find in Sources for the ones that are not. A tap on a linked title opens it.
 */
@Composable
public fun TrackerLibraryScreen(
    state: TrackerLibraryUiState,
    onEvent: (TrackerLibraryEvent) -> Unit,
    onBack: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
    onShowSearch: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val request = state.navRequest
    LaunchedEffect(request?.id) {
        if (request != null) {
            when (val destination = request.destination) {
                is TrackerLibraryDestination.OpenSeries -> onOpenSeries(destination.series)
                TrackerLibraryDestination.ShowSearch -> onShowSearch()
            }
            onEvent(TrackerLibraryEvent.NavHandled(request.id))
        }
    }
    val message = state.message
    Box(modifier.fillMaxSize().testTag(TrackerLibraryTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.tl_title, state.tracker.displayName), onBack, Modifier, contentPadding, animate) {
            when {
                state.isLoading && state.total == 0 -> {
                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
                }

                state.error != null && state.total == 0 -> {
                    val failure = state.error.orEmpty()
                    BasicText(failure, Modifier.padding(top = 24.dp, bottom = 12.dp), style = note())
                    MintButton(
                        stringResource(Res.string.tl_retry),
                        { onEvent(TrackerLibraryEvent.Refresh) },
                        Modifier.testTag(TrackerLibraryTags.RETRY),
                    )
                }

                else -> {
                    Body(state, onEvent)
                }
            }
        }
        MintToast(
            message?.id,
            message?.text,
            { if (message != null) onEvent(TrackerLibraryEvent.MessageShown(message.id)) },
            Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding()),
        )
    }
}

@Composable
private fun note() = MintType.body(LocalMintFonts.current).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun Body(
    state: TrackerLibraryUiState,
    onEvent: (TrackerLibraryEvent) -> Unit,
) {
    val all = stringResource(Res.string.tl_all)
    MintTextField(
        state.query,
        { onEvent(TrackerLibraryEvent.SetQuery(it)) },
        Modifier.padding(top = 8.dp).testTag(TrackerLibraryTags.SEARCH),
        placeholder = stringResource(Res.string.tl_search),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
    val labels = state.chips.associate { chip -> chip.status to stringResource(Res.string.tl_chip, chip.status?.label ?: all, chip.count) }
    MonoTabs(
        state.chips.map { it.status },
        state.filter,
        { labels[it].orEmpty() },
        { onEvent(TrackerLibraryEvent.SelectFilter(it)) },
        Modifier.padding(top = 8.dp),
        scrollable = true,
        tabModifier = { Modifier.testTag(TrackerLibraryTags.chip(it?.name ?: "all")) },
    )
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            stringResource(Res.string.tl_summary, state.total, state.linkedCount),
            Modifier.weight(1f),
            style = note(),
        )
        MintTextAction(
            stringResource(Res.string.tl_refresh),
            { onEvent(TrackerLibraryEvent.Refresh) },
            Modifier.testTag(TrackerLibraryTags.REFRESH),
            tone = MintTone.Dim,
        )
    }
    MintTextAction(
        stringResource(if (state.matching) Res.string.tl_linking else Res.string.tl_link),
        { if (!state.matching) onEvent(TrackerLibraryEvent.LinkMatches) },
        Modifier.testTag(TrackerLibraryTags.LINK),
        tone = MintTone.Accent,
        enabled = !state.matching,
    )
    if (state.items.isEmpty()) {
        BasicText(
            stringResource(if (state.total == 0) Res.string.tl_empty else Res.string.tl_no_match),
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            style = note(),
        )
    } else {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            state.items.forEachIndexed { index, item ->
                if (index > 0) Hairline()
                ItemRow(item, onEvent)
            }
        }
    }
}

@Composable
private fun ItemRow(
    item: TrackerLibraryItem,
    onEvent: (TrackerLibraryEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val linked = item.linked != null
    val progress =
        item.totalChapters?.let { stringResource(Res.string.tl_progress_of, item.progress, it) }
            ?: stringResource(Res.string.tl_progress, item.progress)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (linked) Modifier.clickable { onEvent(TrackerLibraryEvent.OpenSeries(item.remoteId)) } else Modifier)
            .padding(vertical = 10.dp)
            .testTag(TrackerLibraryTags.item(item.remoteId)),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(CoverWidth, CoverHeight).clip(RoundedCornerShape(2.dp)).background(MintColors.Raised)) {
            item.coverUrl?.let { cover(ImageRef(it), false, Modifier.fillMaxSize()) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                item.title,
                style = MintType.title(fonts).copy(color = MintColors.Bone),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                libraryDetail(item.status?.label, progress, item.scoreText),
                style = note(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (linked) {
                BasicText(
                    stringResource(Res.string.tl_in_library),
                    style = MintType.label(fonts).copy(color = LocalMintAccent.current),
                )
            }
        }
        if (!linked) {
            MintTextAction(
                stringResource(Res.string.tl_find),
                { onEvent(TrackerLibraryEvent.FindInSources(item.remoteId)) },
                Modifier.testTag(TrackerLibraryTags.find(item.remoteId)),
                tone = MintTone.Accent,
            )
        }
    }
}
