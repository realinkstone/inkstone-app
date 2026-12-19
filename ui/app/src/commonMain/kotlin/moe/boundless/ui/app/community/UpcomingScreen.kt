package moe.boundless.ui.app.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseDays
import moe.boundless.feature.library.tabs.UpcomingEmpty
import moe.boundless.feature.library.tabs.UpcomingEvent
import moe.boundless.feature.library.tabs.UpcomingRow
import moe.boundless.feature.library.tabs.UpcomingUiState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.cm_up_adjust
import moe.boundless.ui.app.resources.cm_up_adjust_settings
import moe.boundless.ui.app.resources.cm_up_confidence_high
import moe.boundless.ui.app.resources.cm_up_confidence_low
import moe.boundless.ui.app.resources.cm_up_confidence_medium
import moe.boundless.ui.app.resources.cm_up_empty_hidden
import moe.boundless.ui.app.resources.cm_up_empty_hidden_body
import moe.boundless.ui.app.resources.cm_up_empty_nothing
import moe.boundless.ui.app.resources.cm_up_empty_nothing_body
import moe.boundless.ui.app.resources.cm_up_empty_soon
import moe.boundless.ui.app.resources.cm_up_empty_soon_body
import moe.boundless.ui.app.resources.cm_up_every_day
import moe.boundless.ui.app.resources.cm_up_every_days
import moe.boundless.ui.app.resources.cm_up_every_other_weekday
import moe.boundless.ui.app.resources.cm_up_every_two_weeks
import moe.boundless.ui.app.resources.cm_up_every_week
import moe.boundless.ui.app.resources.cm_up_every_weekday
import moe.boundless.ui.app.resources.cm_up_hiatus
import moe.boundless.ui.app.resources.cm_up_hidden_message
import moe.boundless.ui.app.resources.cm_up_hidden_note
import moe.boundless.ui.app.resources.cm_up_in_days
import moe.boundless.ui.app.resources.cm_up_late
import moe.boundless.ui.app.resources.cm_up_late_days
import moe.boundless.ui.app.resources.cm_up_menu_hide
import moe.boundless.ui.app.resources.cm_up_menu_open
import moe.boundless.ui.app.resources.cm_up_none
import moe.boundless.ui.app.resources.cm_up_settings
import moe.boundless.ui.app.resources.cm_up_stalled
import moe.boundless.ui.app.resources.cm_up_subtitle
import moe.boundless.ui.app.resources.cm_up_title
import moe.boundless.ui.app.resources.cm_up_today
import moe.boundless.ui.app.resources.cm_up_tomorrow
import moe.boundless.ui.app.resources.cm_up_undo
import moe.boundless.ui.app.resources.cm_up_unread
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What the platform words for the Upcoming page. */
public class UpcomingOptions(
    /** The heading of a day further off than tomorrow: the weekday and the date. */
    public val dayTitle: (epochDay: Int, weekday: Int) -> String,
    /** The full name of an ISO weekday, 1 Monday to 7 Sunday, in the reader's language. */
    public val weekdayName: (weekday: Int) -> String,
)

/** Test tags of the Upcoming page. */
public object UpcomingTags {
    public const val SCREEN: String = "upcoming_screen"
    public const val LIST: String = "upcoming_list"
    public const val SETTINGS: String = "upcoming_settings"
    public const val UNDO: String = "upcoming_undo"
    public const val EMPTY: String = "upcoming_empty"
    public const val HIDDEN_NOTE: String = "upcoming_hidden_note"
    public const val MENU_OPEN: String = "upcoming_menu_open"
    public const val MENU_HIDE: String = "upcoming_menu_hide"

    public fun row(key: String): String = "upcoming_row_$key"
}

private val ColumnWidth = 720.dp
private const val UNDO_MS = 5000L

/**
 * The Upcoming page in Mint: when the next chapter of each title is likely to come, by the day. A long press on a title offers to
 * stop predicting it, with an Undo for five seconds. [onBack] is given when the page is pushed and null when it is the tab.
 * [contentPadding] carries the insets of the host: its bottom clears the bar at the foot of the app on the tab.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
public fun UpcomingScreen(
    state: UpcomingUiState,
    onEvent: (UpcomingEvent) -> Unit,
    onBack: (() -> Unit)?,
    options: UpcomingOptions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var menuKey by remember { mutableStateOf<String?>(null) }
    val direction = LocalLayoutDirection.current
    val title = stringResource(Res.string.cm_up_title)
    val menu = menuKey?.let { key -> UpcomingRules.rowsOf(state).firstOrNull { UpcomingRules.rowKey(it) == key } }
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(UpcomingTags.SCREEN)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            MintTopBar(
                "",
                onBack = onBack,
                backLabel = stringResource(Res.string.back),
                actions = {
                    MintTextAction(
                        stringResource(Res.string.cm_up_settings),
                        { onEvent(UpcomingEvent.OpenSettings) },
                        Modifier.testTag(UpcomingTags.SETTINGS),
                    )
                },
            )
            if (!state.isLoaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
            } else {
                LazyColumn(Modifier.fillMaxSize().testTag(UpcomingTags.LIST), horizontalAlignment = Alignment.CenterHorizontally) {
                    item(key = "head") {
                        Column(Modifier.column()) {
                            FittedHeadline(
                                title,
                                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                                largest = 56.sp,
                                animate = animate,
                            )
                            MonoLabel(
                                if (state.shown == 0) {
                                    stringResource(Res.string.cm_up_none)
                                } else {
                                    pluralStringResource(Res.plurals.cm_up_subtitle, state.shown, state.shown)
                                },
                                Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                    if (state.empty != UpcomingEmpty.None) {
                        item(key = "empty") { Empty(state, onEvent, Modifier.column().testTag(UpcomingTags.EMPTY)) }
                    } else {
                        listItems(state, options, onEvent) { menuKey = UpcomingRules.rowKey(it) }
                    }
                    item(key = "foot") { Box(Modifier.padding(bottom = contentPadding.calculateBottomPadding() + 96.dp)) }
                }
            }
        }
        Undo(state, onEvent, Modifier.align(Alignment.BottomCenter).padding(contentPadding))
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(UpcomingEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = message?.isError == true,
        )
    }
    if (menu != null) {
        MintSheet({ menuKey = null }, title = menu.title, animate = animate) {
            MintActionRow(
                stringResource(Res.string.cm_up_menu_open),
                {
                    menuKey = null
                    onEvent(UpcomingEvent.OpenTitle(menu.series))
                },
                Modifier.testTag(UpcomingTags.MENU_OPEN),
            )
            MintActionRow(
                stringResource(Res.string.cm_up_menu_hide),
                {
                    menuKey = null
                    onEvent(UpcomingEvent.HideTitle(menu.series, menu.title))
                },
                Modifier.testTag(UpcomingTags.MENU_HIDE),
            )
        }
    }
}

private fun Modifier.column(): Modifier = widthIn(max = ColumnWidth).fillMaxWidth().padding(horizontal = MintMetrics.Gutter)

private fun LazyListScope.listItems(
    state: UpcomingUiState,
    options: UpcomingOptions,
    onEvent: (UpcomingEvent) -> Unit,
    onMenu: (UpcomingRow) -> Unit,
) {
    section("late", { stringResource(Res.string.cm_up_late) }, state.late, options, onEvent, onMenu)
    for (day in state.days) {
        section("day${day.epochDay}", { dayTitle(day.epochDay, day.daysAway, day.weekday, options) }, day.rows, options, onEvent, onMenu)
    }
    section("stalled", { stringResource(Res.string.cm_up_stalled) }, state.stalled, options, onEvent, onMenu)
    hiddenNote(state, onEvent)
}

private fun LazyListScope.section(
    key: String,
    heading: @Composable () -> String,
    rows: List<UpcomingRow>,
    options: UpcomingOptions,
    onEvent: (UpcomingEvent) -> Unit,
    onMenu: (UpcomingRow) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = "header:$key") { MonoLabel(heading(), Modifier.column().padding(top = 22.dp, bottom = 4.dp)) }
    rows.forEach { row ->
        item(key = "$key:${UpcomingRules.rowKey(row)}") {
            Column(Modifier.column()) {
                Hairline()
                TitleRow(row, options, { onEvent(UpcomingEvent.OpenTitle(row.series)) }, { onMenu(row) })
            }
        }
    }
}

private fun LazyListScope.hiddenNote(
    state: UpcomingUiState,
    onEvent: (UpcomingEvent) -> Unit,
) {
    if (state.hidden <= 0) return
    item(key = "hidden") {
        Column(Modifier.column().padding(top = 16.dp)) {
            MintActionRow(
                pluralStringResource(Res.plurals.cm_up_hidden_note, state.hidden, state.hidden),
                { onEvent(UpcomingEvent.OpenSettings) },
                Modifier.testTag(UpcomingTags.HIDDEN_NOTE),
                trailing = stringResource(Res.string.cm_up_adjust),
            )
        }
    }
}

@Composable
private fun dayTitle(
    epochDay: Int,
    daysAway: Int,
    weekday: Int,
    options: UpcomingOptions,
): String =
    when (daysAway) {
        0 -> stringResource(Res.string.cm_up_today)
        1 -> stringResource(Res.string.cm_up_tomorrow)
        else -> options.dayTitle(epochDay, weekday)
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TitleRow(
    row: UpcomingRow,
    options: UpcomingOptions,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(UpcomingTags.row(UpcomingRules.rowKey(row)))
            .combinedClickable(role = Role.Button, onLongClick = onMenu, onClick = onOpen)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(width = 48.dp, height = 68.dp).clip(RoundedCornerShape(3.dp))) {
            cover(row.coverUrl?.let { ImageRef(it, row.series.sourceId, row.coverHeaders) }, false, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(row.title, style = MintType.title(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(row.sourceLabel, style = mintNote(fonts), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(rhythmText(row, options), style = mintNote(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DueChip(row)
            ConfidenceBars(row.confidence)
        }
    }
}

@Composable
private fun rhythmText(
    row: UpcomingRow,
    options: UpcomingOptions,
): String {
    val names = ReleaseDays.days(row.weekdays).map(options.weekdayName)
    val days = if (names.isEmpty()) null else ReleaseDays.join(names)
    val every =
        when (val rhythm = UpcomingRules.rhythm(row.intervalDays, row.onHiatus, days, names.size)) {
            UpcomingRhythm.Hiatus -> stringResource(Res.string.cm_up_hiatus)
            UpcomingRhythm.EveryDay -> stringResource(Res.string.cm_up_every_day)
            UpcomingRhythm.EveryWeek -> stringResource(Res.string.cm_up_every_week)
            is UpcomingRhythm.EveryWeekday -> stringResource(Res.string.cm_up_every_weekday, rhythm.days)
            is UpcomingRhythm.EveryOtherWeekday -> stringResource(Res.string.cm_up_every_other_weekday, rhythm.days)
            UpcomingRhythm.EveryTwoWeeks -> stringResource(Res.string.cm_up_every_two_weeks)
            is UpcomingRhythm.EveryDays -> stringResource(Res.string.cm_up_every_days, rhythm.count)
        }
    val parts = ArrayList<String>(2)
    parts += every
    if (row.unreadCount > 0) parts += pluralStringResource(Res.plurals.cm_up_unread, row.unreadCount, row.unreadCount)
    return parts.joinToString(" · ")
}

@Composable
private fun DueChip(row: UpcomingRow) {
    when {
        row.daysAway < 0 -> MonoLabel(stringResource(Res.string.cm_up_late_days, -row.daysAway), color = MintColors.ErrorInk)
        row.daysAway == 0 -> MonoLabel(stringResource(Res.string.cm_up_today), color = LocalMintAccent.current)
        else -> MonoLabel(stringResource(Res.string.cm_up_in_days, row.daysAway), color = MintColors.Bone)
    }
}

/** Three bars, filled by how sure the prediction is, so a guess never looks like clockwork. */
@Composable
private fun ConfidenceBars(confidence: ReleaseConfidence) {
    val accent = LocalMintAccent.current
    val filled =
        when (confidence) {
            ReleaseConfidence.High -> 3
            ReleaseConfidence.Medium -> 2
            ReleaseConfidence.Low -> 1
        }
    val description =
        stringResource(
            when (confidence) {
                ReleaseConfidence.High -> Res.string.cm_up_confidence_high
                ReleaseConfidence.Medium -> Res.string.cm_up_confidence_medium
                ReleaseConfidence.Low -> Res.string.cm_up_confidence_low
            },
        )
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (bar in 1..3) {
            Box(
                Modifier
                    .width(4.dp)
                    .height((4 + bar * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (bar <= filled) accent else MintColors.Line),
            )
        }
    }
}

@Composable
private fun Empty(
    state: UpcomingUiState,
    onEvent: (UpcomingEvent) -> Unit,
    modifier: Modifier,
) {
    val (title, body) =
        when (state.empty) {
            UpcomingEmpty.AllHidden -> Res.string.cm_up_empty_hidden to Res.string.cm_up_empty_hidden_body
            UpcomingEmpty.NothingSoon -> Res.string.cm_up_empty_soon to Res.string.cm_up_empty_soon_body
            else -> Res.string.cm_up_empty_nothing to Res.string.cm_up_empty_nothing_body
        }
    Column(modifier) {
        QuietNote(stringResource(title), stringResource(body))
        if (state.hidden > 0) MintButton(stringResource(Res.string.cm_up_adjust_settings), { onEvent(UpcomingEvent.OpenSettings) })
    }
}

/** The offer to take back a hide: shown for five seconds, then let go. */
@Composable
private fun Undo(
    state: UpcomingUiState,
    onEvent: (UpcomingEvent) -> Unit,
    modifier: Modifier,
) {
    val undo = state.undo ?: return
    LaunchedEffect(undo.id) {
        delay(UNDO_MS)
        onEvent(UpcomingEvent.UndoDismissed(undo.id))
    }
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier
            .padding(horizontal = MintMetrics.Gutter, vertical = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(MintColors.Surface)
            .border(MintMetrics.Hairline, MintColors.Line, shape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            stringResource(Res.string.cm_up_hidden_message, undo.title),
            Modifier.weight(1f).padding(vertical = 12.dp),
            style = MintType.body(LocalMintFonts.current),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        MintTextAction(
            stringResource(Res.string.cm_up_undo),
            { onEvent(UpcomingEvent.UndoHide(undo.id)) },
            Modifier.testTag(UpcomingTags.UNDO),
        )
    }
}
