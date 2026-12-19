package moe.boundless.ui.app.settings.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.feature.shell.NavigationSettingsEvent
import moe.boundless.feature.shell.NavigationSettingsUiState
import moe.boundless.feature.shell.PairRow
import moe.boundless.feature.shell.TabRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.nav_browse
import moe.boundless.ui.app.resources.nav_community
import moe.boundless.ui.app.resources.nav_history
import moe.boundless.ui.app.resources.nav_library
import moe.boundless.ui.app.resources.nav_more
import moe.boundless.ui.app.resources.nav_search
import moe.boundless.ui.app.resources.nav_stats
import moe.boundless.ui.app.resources.nav_upcoming
import moe.boundless.ui.app.resources.nav_updates
import moe.boundless.ui.app.resources.navigation_always_shown
import moe.boundless.ui.app.resources.navigation_bar_footer
import moe.boundless.ui.app.resources.navigation_bar_footer_hide
import moe.boundless.ui.app.resources.navigation_cancel
import moe.boundless.ui.app.resources.navigation_compact
import moe.boundless.ui.app.resources.navigation_compact_note
import moe.boundless.ui.app.resources.navigation_continue
import moe.boundless.ui.app.resources.navigation_continue_note
import moe.boundless.ui.app.resources.navigation_hide_bar
import moe.boundless.ui.app.resources.navigation_hide_bar_note
import moe.boundless.ui.app.resources.navigation_layer
import moe.boundless.ui.app.resources.navigation_left_out
import moe.boundless.ui.app.resources.navigation_library
import moe.boundless.ui.app.resources.navigation_move_down
import moe.boundless.ui.app.resources.navigation_move_up
import moe.boundless.ui.app.resources.navigation_pair_choice_none
import moe.boundless.ui.app.resources.navigation_pair_message
import moe.boundless.ui.app.resources.navigation_pair_none
import moe.boundless.ui.app.resources.navigation_pair_note
import moe.boundless.ui.app.resources.navigation_pair_title
import moe.boundless.ui.app.resources.navigation_pairs_footer
import moe.boundless.ui.app.resources.navigation_replace_choice
import moe.boundless.ui.app.resources.navigation_replace_message
import moe.boundless.ui.app.resources.navigation_replace_message_capacity
import moe.boundless.ui.app.resources.navigation_replace_title
import moe.boundless.ui.app.resources.navigation_restore
import moe.boundless.ui.app.resources.navigation_sidebar
import moe.boundless.ui.app.resources.navigation_sidebar_always
import moe.boundless.ui.app.resources.navigation_sidebar_auto
import moe.boundless.ui.app.resources.navigation_sidebar_footer
import moe.boundless.ui.app.resources.navigation_sidebar_never
import moe.boundless.ui.app.resources.navigation_sidebar_style
import moe.boundless.ui.app.resources.navigation_tab_bar
import moe.boundless.ui.app.resources.navigation_tabs
import moe.boundless.ui.app.resources.navigation_tabs_capacity
import moe.boundless.ui.app.resources.navigation_tabs_footer
import moe.boundless.ui.app.resources.navigation_tabs_layers
import moe.boundless.ui.app.resources.navigation_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintSwitch
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.stringResource

/** A choice the platform offers on a page, with its words. */
public class NavigationChoice(
    public val id: String,
    public val title: String,
    public val note: String?,
)

/** Which rows this device offers on the Navigation page, and the switches only the platform stores. */
public class NavigationPlatform(
    public val offersHideBarOnScroll: Boolean,
    public val offersContinueButton: Boolean,
    public val offersCompactBar: Boolean,
    public val offersSidebarChoice: Boolean,
    public val compactBar: Boolean,
    /** The looks of the sidebar this device offers, none where it has no sidebar to dress. */
    public val sidebarLooks: List<NavigationChoice>,
    public val sidebarLook: String,
)

/** Test tags of the Navigation page. */
public object NavigationSettingsTags {
    public const val SCREEN: String = "navigation_screen"
    public const val RESTORE: String = "navigation_restore"
    public const val HIDE_BAR: String = "navigation_hide_bar"
    public const val CONTINUE: String = "navigation_continue"

    public fun pair(tab: AppTab): String = "navigation_pair_${tab.storedName}"

    public fun pairChoice(tab: AppTab?): String = "navigation_pair_choice_${tab?.storedName ?: "none"}"

    public fun tab(tab: AppTab): String = "navigation_tab_${tab.storedName}"
}

/**
 * The Navigation page in Mint: which tabs the bar or the sidebar shows and in what order, and the switches that shape the shell around
 * them. [platform] says which rows this device offers; the switches the platform stores itself report through [onCompactBar]
 * and [onSidebarLook].
 */
@Composable
public fun NavigationSettingsScreen(
    state: NavigationSettingsUiState,
    onEvent: (NavigationSettingsEvent) -> Unit,
    onBack: (() -> Unit)?,
    platform: NavigationPlatform,
    onCompactBar: (Boolean) -> Unit,
    onSidebarLook: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var compact by remember { mutableStateOf(platform.compactBar) }
    var pairing by remember { mutableStateOf<AppTab?>(null) }
    var look by remember { mutableStateOf(platform.sidebarLook) }
    Box(modifier.testTag(NavigationSettingsTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.navigation_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintSection(stringResource(Res.string.navigation_tabs))
            state.rows.forEachIndexed { index, row ->
                key(row.tab) {
                    TabLine(row, state.barSize != null, index > 0, index < state.rows.size - 1, onEvent)
                    // The double tap choice sits under the bar tab it belongs to.
                    state.pairRows.firstOrNull { it.tab == row.tab }?.let { pair -> PairLine(pair) { pairing = pair.tab } }
                }
            }
            val footer = stringResource(Res.string.navigation_tabs_footer)
            val barSize = state.barSize
            val capacity = state.capacity
            val pairsNote = if (state.pairRows.isNotEmpty()) " " + stringResource(Res.string.navigation_pairs_footer) else ""
            MintBody(
                when {
                    barSize != null -> footer + " " + stringResource(Res.string.navigation_tabs_layers, barSize) + pairsNote
                    capacity != null -> footer + " " + stringResource(Res.string.navigation_tabs_capacity, capacity)
                    else -> footer
                },
                Modifier.padding(top = 6.dp),
                MintColors.Dim,
            )
            if (state.isCustom) {
                MintActionRow(
                    stringResource(Res.string.navigation_restore),
                    { onEvent(NavigationSettingsEvent.RestoreDefaultTabs) },
                    Modifier.testTag(NavigationSettingsTags.RESTORE),
                )
            }

            val showsHide = platform.offersHideBarOnScroll && !(compact && platform.offersCompactBar)
            if (platform.offersCompactBar) {
                MintSection(stringResource(Res.string.navigation_tab_bar))
                MintToggleRow(
                    stringResource(Res.string.navigation_compact),
                    compact,
                    {
                        compact = it
                        onCompactBar(it)
                    },
                    note = stringResource(Res.string.navigation_compact_note),
                )
            }
            if (showsHide) {
                if (!platform.offersCompactBar) MintSection(stringResource(Res.string.navigation_tab_bar))
                MintToggleRow(
                    stringResource(Res.string.navigation_hide_bar),
                    state.hideBarOnScroll,
                    { onEvent(NavigationSettingsEvent.SetHideBarOnScroll(it)) },
                    Modifier.testTag(NavigationSettingsTags.HIDE_BAR),
                    note = stringResource(Res.string.navigation_hide_bar_note),
                )
                if (!platform.offersContinueButton) MintBody(stringResource(Res.string.navigation_bar_footer_hide), color = MintColors.Dim)
            }
            if (platform.offersContinueButton) {
                MintSection(stringResource(Res.string.navigation_library))
                MintToggleRow(
                    stringResource(Res.string.navigation_continue),
                    state.continueButton,
                    { onEvent(NavigationSettingsEvent.SetContinueButton(it)) },
                    Modifier.testTag(NavigationSettingsTags.CONTINUE),
                    note = stringResource(Res.string.navigation_continue_note),
                )
                MintBody(
                    stringResource(
                        if (platform.offersHideBarOnScroll) Res.string.navigation_bar_footer_hide else Res.string.navigation_bar_footer,
                    ),
                    color = MintColors.Dim,
                )
            }
            if (platform.offersSidebarChoice) {
                MintSection(stringResource(Res.string.navigation_sidebar))
                val words =
                    mapOf(
                        SidebarPreference.Auto to stringResource(Res.string.navigation_sidebar_auto),
                        SidebarPreference.Shown to stringResource(Res.string.navigation_sidebar_always),
                        SidebarPreference.Hidden to stringResource(Res.string.navigation_sidebar_never),
                    )
                MintChoices(
                    SidebarPreference.entries,
                    state.sidebarPreference,
                    { words.getValue(it) },
                    { onEvent(NavigationSettingsEvent.SetSidebarPreference(it)) },
                    Modifier.testTag("navigation_sidebar"),
                )
                MintBody(stringResource(Res.string.navigation_sidebar_footer), Modifier.padding(top = 6.dp), MintColors.Dim)
            }
            if (platform.sidebarLooks.isNotEmpty()) {
                MintSection(stringResource(Res.string.navigation_sidebar_style))
                for (option in platform.sidebarLooks) {
                    MintOptionRow(
                        option.title,
                        option.id == look,
                        {
                            look = option.id
                            onSidebarLook(option.id)
                        },
                        note = option.note,
                    )
                }
            }
        }
        state.pairRows.firstOrNull { it.tab == pairing }?.let { row ->
            val name = tabName(row.tab)
            MintDialog(
                stringResource(Res.string.navigation_pair_title, name),
                { pairing = null },
                message = stringResource(Res.string.navigation_pair_message, name),
                animate = animate,
                content = {
                    for (choice in row.choices + null) {
                        MintOptionRow(
                            choice?.let { tabName(it) } ?: stringResource(Res.string.navigation_pair_choice_none),
                            choice == row.partner,
                            {
                                onEvent(NavigationSettingsEvent.SetPair(row.tab, choice))
                                pairing = null
                            },
                            Modifier.testTag(NavigationSettingsTags.pairChoice(choice)),
                        )
                    }
                },
            ) {
                MintTextAction(stringResource(Res.string.navigation_cancel), { pairing = null }, tone = MintTone.Dim)
            }
        }
        state.replacement?.let { waiting ->
            val tabName = tabName(waiting.tab)
            MintDialog(
                stringResource(Res.string.navigation_replace_title, tabName),
                { onEvent(NavigationSettingsEvent.CancelReplacement) },
                message =
                    state.capacity?.let { stringResource(Res.string.navigation_replace_message_capacity, tabName, it) }
                        ?: stringResource(Res.string.navigation_replace_message, tabName),
                animate = animate,
                content = {
                    for (candidate in waiting.candidates) {
                        MintActionRow(
                            stringResource(Res.string.navigation_replace_choice, tabName(candidate)),
                            { onEvent(NavigationSettingsEvent.ReplaceTab(waiting.tab, candidate)) },
                            Modifier.testTag("navigation_replace_${candidate.storedName}"),
                        )
                    }
                },
            ) {
                MintTextAction(
                    stringResource(Res.string.navigation_cancel),
                    { onEvent(NavigationSettingsEvent.CancelReplacement) },
                    tone = MintTone.Dim,
                )
            }
        }
    }
}

/** The double tap choice of a bar tab, nested under its row with a return arrow, as in "Library, then its partner". */
@Composable
private fun PairLine(
    row: PairRow,
    onOpen: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val note =
        row.partner?.let { stringResource(Res.string.navigation_pair_note, tabName(it)) } ?: stringResource(Res.string.navigation_pair_none)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag(NavigationSettingsTags.pair(row.tab))
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NestedArrow()
        BasicText(note, style = MintType.label(fonts))
    }
}

// Drawn, not typed: the Mint fonts have no return arrow, so a glyph would come from a different face on each platform.
@Composable
private fun NestedArrow() {
    val color = MintColors.Dim
    Canvas(Modifier.size(width = 18.dp, height = 20.dp)) {
        val stroke = 1.5.dp.toPx()
        val head = 4.dp.toPx()
        val y = size.height * 0.6f
        val line =
            Path().apply {
                moveTo(stroke / 2, 0f)
                lineTo(stroke / 2, y)
                lineTo(size.width - stroke / 2, y)
            }
        drawPath(line, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val tip =
            Path().apply {
                moveTo(size.width - head, y - head)
                lineTo(size.width - stroke / 2, y)
                lineTo(size.width - head, y + head)
            }
        drawPath(tip, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun TabLine(
    row: TabRow,
    layered: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEvent: (NavigationSettingsEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val note =
        when {
            row.locked -> stringResource(Res.string.navigation_always_shown)
            row.leftOut && layered -> stringResource(Res.string.navigation_layer)
            row.leftOut -> stringResource(Res.string.navigation_left_out)
            else -> null
        }
    val up by rememberUpdatedState(canMoveUp)
    val down by rememberUpdatedState(canMoveDown)
    var offset by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableFloatStateOf(0f) }
    var lifted by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .onSizeChanged { height = it.height.toFloat() }
            .zIndex(if (lifted) 1f else 0f)
            .graphicsLayer {
                translationY = offset
                alpha = if (lifted) 0.85f else 1f
            }.dragToReorder(
                onLift = { lifted = true },
                onDrag = { dy ->
                    offset += dy
                    while (offset > height / 2 && down && height > 0f) {
                        onEvent(NavigationSettingsEvent.MoveTabDown(row.tab))
                        offset -= height
                    }
                    while (offset < -height / 2 && up && height > 0f) {
                        onEvent(NavigationSettingsEvent.MoveTabUp(row.tab))
                        offset += height
                    }
                },
                onDrop = {
                    lifted = false
                    offset = 0f
                },
            ).testTag(NavigationSettingsTags.tab(row.tab)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(tabName(row.tab), style = MintType.title(fonts))
            if (note != null) BasicText(note, style = MintType.label(fonts))
        }
        MintTextAction(
            "↑",
            { onEvent(NavigationSettingsEvent.MoveTabUp(row.tab)) },
            tone = MintTone.Dim,
            enabled = canMoveUp,
            description = stringResource(Res.string.navigation_move_up),
        )
        MintTextAction(
            "↓",
            { onEvent(NavigationSettingsEvent.MoveTabDown(row.tab)) },
            tone = MintTone.Dim,
            enabled = canMoveDown,
            description = stringResource(Res.string.navigation_move_down),
        )
        Box(
            Modifier
                .heightIn(min = 44.dp)
                .then(
                    if (row.locked) {
                        Modifier
                    } else {
                        Modifier.toggleable(!row.hidden, role = Role.Switch) { onEvent(NavigationSettingsEvent.SetTabHidden(row.tab, !it)) }
                    },
                ).padding(start = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            MintSwitch(!row.hidden)
        }
    }
}

@Composable
private fun tabName(tab: AppTab): String =
    stringResource(
        when (tab) {
            AppTab.Library -> Res.string.nav_library
            AppTab.Browse -> Res.string.nav_browse
            AppTab.Search -> Res.string.nav_search
            AppTab.History -> Res.string.nav_history
            AppTab.More -> Res.string.nav_more
            AppTab.Updates -> Res.string.nav_updates
            AppTab.Upcoming -> Res.string.nav_upcoming
            AppTab.Stats -> Res.string.nav_stats
            AppTab.Community -> Res.string.nav_community
        },
    )

/**
 * Reorders by dragging: a mouse drags at once past the touch slop, a finger drags after a long press so the page still scrolls.
 * [onDrag] gets each vertical step in pixels.
 */
private fun Modifier.dragToReorder(
    onLift: () -> Unit,
    onDrag: (Float) -> Unit,
    onDrop: () -> Unit,
): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val grabbed =
                if (down.type == PointerType.Mouse) {
                    awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                } else {
                    awaitLongPressOrCancellation(down.id)
                }
            if (grabbed == null) return@awaitEachGesture
            onLift()
            val id = grabbed.id
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == id } ?: break
                    if (!change.pressed) break
                    val dy = (change.position - change.previousPosition).y
                    if (dy != 0f) {
                        change.consume()
                        onDrag(dy)
                    }
                }
            } finally {
                onDrop()
            }
        }
    }
