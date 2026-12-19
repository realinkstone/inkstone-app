package moe.boundless.ui.app.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryLook
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibrarySourcePill
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_badge_switch_downloaded
import moe.boundless.ui.app.resources.library_badge_switch_new
import moe.boundless.ui.app.resources.library_badge_switch_rating
import moe.boundless.ui.app.resources.library_badge_switch_status
import moe.boundless.ui.app.resources.library_badge_switch_unread
import moe.boundless.ui.app.resources.library_cancel
import moe.boundless.ui.app.resources.library_chapters_ambiguous
import moe.boundless.ui.app.resources.library_chapters_closest
import moe.boundless.ui.app.resources.library_chapters_missing
import moe.boundless.ui.app.resources.library_chapters_title
import moe.boundless.ui.app.resources.library_done
import moe.boundless.ui.app.resources.library_empty_clear
import moe.boundless.ui.app.resources.library_filters_bookmarked
import moe.boundless.ui.app.resources.library_filters_bookmarks
import moe.boundless.ui.app.resources.library_filters_no_sources
import moe.boundless.ui.app.resources.library_filters_sources
import moe.boundless.ui.app.resources.library_filters_status
import moe.boundless.ui.app.resources.library_filters_title
import moe.boundless.ui.app.resources.library_filters_type
import moe.boundless.ui.app.resources.library_menu_categories
import moe.boundless.ui.app.resources.library_menu_check
import moe.boundless.ui.app.resources.library_menu_merge_duplicates
import moe.boundless.ui.app.resources.library_menu_updates
import moe.boundless.ui.app.resources.library_more_open
import moe.boundless.ui.app.resources.library_remove_confirm
import moe.boundless.ui.app.resources.library_remove_message
import moe.boundless.ui.app.resources.library_remove_title
import moe.boundless.ui.app.resources.library_selection_edit_details
import moe.boundless.ui.app.resources.library_selection_invert
import moe.boundless.ui.app.resources.library_selection_mark_read
import moe.boundless.ui.app.resources.library_selection_mark_unread
import moe.boundless.ui.app.resources.library_selection_migrate
import moe.boundless.ui.app.resources.library_selection_pin
import moe.boundless.ui.app.resources.library_selection_select_all
import moe.boundless.ui.app.resources.library_selection_unpin
import moe.boundless.ui.app.resources.library_sheet_badges
import moe.boundless.ui.app.resources.library_sheet_density
import moe.boundless.ui.app.resources.library_sheet_display
import moe.boundless.ui.app.resources.library_sheet_progress
import moe.boundless.ui.app.resources.library_sheet_sort_by
import moe.boundless.ui.app.resources.library_sheet_title
import moe.boundless.ui.app.resources.library_sort_asc_mark
import moe.boundless.ui.app.resources.library_sort_desc_mark
import moe.boundless.ui.app.resources.library_sort_descending
import moe.boundless.ui.app.resources.library_sort_progress_hint
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val CHOICE_CONTENT_TYPE = "choice"
private val ChoicesMaxHeight = 320.dp

/** The mono heading over a group of a sheet. */
@Composable
private fun SectionLabel(text: String) {
    MonoLabel(text, Modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() })
}

/** A line of small print under a control. */
@Composable
private fun Note(text: String) {
    val fonts = LocalMintFonts.current
    BasicText(
        text,
        Modifier.padding(top = 2.dp, bottom = 6.dp),
        style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 19.sp),
    )
}

/**
 * The Sort and Display sheet (design section 7.1): the sorts with the direction, the grid or list modes, the density, the readout on
 * covers and the badges. Every control sends its event at once and the list behind the sheet follows. Tapping the sort in force
 * reverses it, as in the Flutter sheet, and the switch shows and flips the same direction.
 */
@Composable
internal fun LibrarySortSheet(
    sort: LibrarySort,
    look: LibraryLook,
    onEvent: (LibraryEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(LibraryTags.SORT_SHEET),
        title = stringResource(Res.string.library_sheet_title),
        doneLabel = stringResource(Res.string.library_done),
        animate = animate,
    ) {
        SortSection(sort, onEvent)
        DisplaySection(look, onEvent)
        BadgesSection(look, onEvent)
    }
}

@Composable
private fun ColumnScope.SortSection(
    sort: LibrarySort,
    onEvent: (LibraryEvent) -> Unit,
) {
    val ascending = stringResource(Res.string.library_sort_asc_mark)
    val descending = stringResource(Res.string.library_sort_desc_mark)
    SectionLabel(stringResource(Res.string.library_sheet_sort_by))
    for (sortKey in SortRules.keys) {
        key(sortKey) {
            val mark = SortRules.markOf(sort, sortKey)
            MintOptionRow(
                text = stringResource(sortKey.labelRes()),
                chosen = mark != SortMark.None,
                onChoose = { onEvent(LibraryEvent.SetSort(sortKey)) },
                modifier = Modifier.testTag(LibraryTags.sortKey(sortKey)),
                trailing =
                    when (mark) {
                        SortMark.Ascending -> ascending
                        SortMark.Descending -> descending
                        SortMark.None, SortMark.Chosen -> null
                    },
            )
        }
    }
    if (SortRules.showsDirection(sort)) {
        MintToggleRow(
            title = stringResource(Res.string.library_sort_descending),
            checked = sort.descending,
            onChange = { onEvent(LibraryEvent.SetSort(sort.key)) },
            modifier = Modifier.testTag(LibraryTags.SORT_DESCENDING),
        )
    }
    if (sort.key == LibrarySortKey.ReadingProgress) Note(stringResource(Res.string.library_sort_progress_hint))
}

@Composable
private fun ColumnScope.DisplaySection(
    look: LibraryLook,
    onEvent: (LibraryEvent) -> Unit,
) {
    val modes = LibraryDisplayMode.entries
    val modeWords = modes.associateWith { stringResource(it.labelRes()) }
    val densities = LibraryGridDensity.entries
    val densityWords = densities.associateWith { stringResource(it.labelRes()) }
    val readouts = LibraryProgressReadout.entries
    val readoutWords = readouts.associateWith { stringResource(it.nameRes()) }
    SectionLabel(stringResource(Res.string.library_sheet_display))
    MintChoices(
        options = modes,
        selected = look.displayMode,
        label = { modeWords.getValue(it) },
        onSelect = { onEvent(LibraryEvent.SetDisplayMode(it)) },
        optionModifier = { Modifier.testTag(LibraryTags.displayMode(it)) },
    )
    SectionLabel(stringResource(Res.string.library_sheet_density))
    MintChoices(
        options = densities,
        selected = look.density,
        label = { densityWords.getValue(it) },
        onSelect = { onEvent(LibraryEvent.SetDensity(it)) },
        optionModifier = { Modifier.testTag(LibraryTags.density(it)) },
    )
    SectionLabel(stringResource(Res.string.library_sheet_progress))
    MintChoices(
        options = readouts,
        selected = look.progressReadout,
        label = { readoutWords.getValue(it) },
        onSelect = { onEvent(LibraryEvent.SetProgressReadout(it)) },
        optionModifier = { Modifier.testTag(LibraryTags.readout(it)) },
    )
}

@Composable
private fun ColumnScope.BadgesSection(
    look: LibraryLook,
    onEvent: (LibraryEvent) -> Unit,
) {
    val badges = look.badges
    SectionLabel(stringResource(Res.string.library_sheet_badges))
    MintToggleRow(
        title = stringResource(Res.string.library_badge_switch_rating),
        checked = badges.contentRating,
        onChange = { onEvent(LibraryEvent.SetBadges(badges.copy(contentRating = it))) },
        modifier = Modifier.testTag(LibraryTags.badgeSwitch("rating")),
    )
    MintToggleRow(
        title = stringResource(Res.string.library_badge_switch_status),
        checked = badges.readingStatus,
        onChange = { onEvent(LibraryEvent.SetBadges(badges.copy(readingStatus = it))) },
        modifier = Modifier.testTag(LibraryTags.badgeSwitch("status")),
    )
    MintToggleRow(
        title = stringResource(Res.string.library_badge_switch_new),
        checked = badges.newChapters,
        onChange = { onEvent(LibraryEvent.SetBadges(badges.copy(newChapters = it))) },
        modifier = Modifier.testTag(LibraryTags.badgeSwitch("new")),
    )
    MintToggleRow(
        title = stringResource(Res.string.library_badge_switch_unread),
        checked = badges.unreadCount,
        onChange = { onEvent(LibraryEvent.SetBadges(badges.copy(unreadCount = it))) },
        modifier = Modifier.testTag(LibraryTags.badgeSwitch("unread")),
    )
    MintToggleRow(
        title = stringResource(Res.string.library_badge_switch_downloaded),
        checked = badges.downloadedCount,
        onChange = { onEvent(LibraryEvent.SetBadges(badges.copy(downloadedCount = it))) },
        modifier = Modifier.testTag(LibraryTags.badgeSwitch("downloaded")),
    )
}

/**
 * The Filters sheet (design section 7.1): the sources that hold saved titles, the publication statuses, the Type and the Bookmarked
 * filter for titles with a starred episode. A choice sends its event at once; Clear sends [onClear], which also empties the search
 * field the screen keeps. The Type filter is saved, the others last for the visit.
 */
@Composable
internal fun LibraryFilterSheet(
    narrowing: LibraryNarrowing,
    sourcePills: List<LibrarySourcePill>,
    onEvent: (LibraryEvent) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    val types = LibraryContentType.entries
    val typeWords = types.associateWith { stringResource(it.labelRes()) }
    // Comics and Novels both read "Series" here, so with nothing to tell apart the choice stays out.
    val offerType = typeWords.getValue(LibraryContentType.Comics) != typeWords.getValue(LibraryContentType.Novels)
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(LibraryTags.FILTER_SHEET),
        title = stringResource(Res.string.library_filters_title),
        animate = animate,
        headerActions = {
            MintTextAction(
                stringResource(Res.string.library_empty_clear),
                onClear,
                Modifier.testTag(LibraryTags.FILTER_CLEAR),
                tone = MintTone.Dim,
                enabled = narrowing.isNarrowing,
            )
            MintTextAction(
                stringResource(Res.string.library_done),
                onDismiss,
                Modifier.testTag(LibraryTags.FILTER_DONE),
                tone = MintTone.Accent,
            )
        },
    ) {
        SectionLabel(stringResource(Res.string.library_filters_sources))
        if (sourcePills.isEmpty()) {
            Note(stringResource(Res.string.library_filters_no_sources))
        } else {
            for (pill in sourcePills) {
                key(pill.sourceId) {
                    MintCheckRow(
                        text = pill.label,
                        checked = pill.sourceId in narrowing.sourceIds,
                        onChange = { onEvent(LibraryEvent.ToggleSource(pill.sourceId)) },
                        modifier = Modifier.testTag(LibraryTags.filterSource(pill.sourceId)),
                        trailing = pill.titleCount.toString(),
                    )
                }
            }
        }
        SectionLabel(stringResource(Res.string.library_filters_status))
        for (status in StatusChoices) {
            key(status) {
                MintCheckRow(
                    text = stringResource(status.filterLabelRes()),
                    checked = status in narrowing.statuses,
                    onChange = { onEvent(LibraryEvent.ToggleStatus(status)) },
                    modifier = Modifier.testTag(LibraryTags.filterStatus(status)),
                )
            }
        }
        if (offerType) {
            SectionLabel(stringResource(Res.string.library_filters_type))
            MintChoices(
                options = types,
                selected = narrowing.contentType,
                label = { typeWords.getValue(it) },
                onSelect = { onEvent(LibraryEvent.SetContentType(it)) },
                optionModifier = { Modifier.testTag(LibraryTags.filterType(it)) },
            )
        }
        SectionLabel(stringResource(Res.string.library_filters_bookmarks))
        MintCheckRow(
            text = stringResource(Res.string.library_filters_bookmarked),
            checked = narrowing.bookmarkedOnly,
            onChange = { onEvent(LibraryEvent.SetBookmarkedOnly(it)) },
            modifier = Modifier.testTag(LibraryTags.FILTER_BOOKMARKED),
        )
    }
}

/** The rest of the Library's actions, behind More: the categories, the update settings, a check now and the duplicates. */
@Composable
internal fun LibraryMoreSheet(
    onEvent: (LibraryEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(LibraryTags.MORE_SHEET),
        title = stringResource(Res.string.library_more_open),
        doneLabel = stringResource(Res.string.library_done),
        animate = animate,
    ) {
        MoreRow(stringResource(Res.string.library_menu_categories), LibraryTags.MENU_CATEGORIES, onDismiss) {
            onEvent(LibraryEvent.OpenCategories)
        }
        MoreRow(stringResource(Res.string.library_menu_updates), LibraryTags.MENU_UPDATES, onDismiss) {
            onEvent(LibraryEvent.OpenUpdateSettings)
        }
        MoreRow(stringResource(Res.string.library_menu_merge_duplicates), LibraryTags.MENU_MERGE_DUPLICATES, onDismiss) {
            onEvent(LibraryEvent.OpenMergeDuplicates)
        }
        MoreRow(stringResource(Res.string.library_menu_check), LibraryTags.MENU_CHECK, onDismiss) {
            onEvent(LibraryEvent.CheckForUpdates)
        }
    }
}

/** One action of a sheet: it closes the sheet, then does its work, so the page behind is clear when what it opens appears. */
@Composable
private fun MoreRow(
    text: String,
    tag: String,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    MintActionRow(
        text = text,
        onClick = {
            onDismiss()
            onClick()
        },
        modifier = Modifier.testTag(tag),
        enabled = enabled,
    )
}

/** The callbacks of the selection sheet. Each sends one event, and the sheet closes first. */
@Immutable
internal class SelectionMoreActions(
    val onSelectAll: () -> Unit,
    val onInvert: () -> Unit,
    val onMarkRead: () -> Unit,
    val onMarkUnread: () -> Unit,
    val onMigrate: () -> Unit,
    val onEditDetails: () -> Unit,
    val onTogglePin: () -> Unit,
)

/**
 * What More holds in selection mode: select all, invert, mark watched and unwatched, migrate, edit details and pin. A row the
 * state cannot do now is dim and dead, as [SelectionRules] says.
 */
@Composable
internal fun SelectionMoreSheet(
    enabled: SelectionActions,
    unpins: Boolean,
    actions: SelectionMoreActions,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(LibraryTags.SELECTION_MORE_SHEET),
        title = stringResource(Res.string.library_more_open),
        doneLabel = stringResource(Res.string.library_done),
        animate = animate,
    ) {
        MoreRow(stringResource(Res.string.library_selection_select_all), LibraryTags.SELECTION_SELECT_ALL, onDismiss, enabled.selectAll) {
            actions.onSelectAll()
        }
        MoreRow(stringResource(Res.string.library_selection_invert), LibraryTags.SELECTION_INVERT, onDismiss, enabled.invert) {
            actions.onInvert()
        }
        MoreRow(stringResource(Res.string.library_selection_mark_read), LibraryTags.SELECTION_MARK_READ, onDismiss, enabled.markRead) {
            actions.onMarkRead()
        }
        MoreRow(
            stringResource(Res.string.library_selection_mark_unread),
            LibraryTags.SELECTION_MARK_UNREAD,
            onDismiss,
            enabled.markUnread,
        ) { actions.onMarkUnread() }
        MoreRow(stringResource(Res.string.library_selection_migrate), LibraryTags.SELECTION_MIGRATE, onDismiss, enabled.migrate) {
            actions.onMigrate()
        }
        MoreRow(
            stringResource(Res.string.library_selection_edit_details),
            LibraryTags.SELECTION_EDIT_DETAILS,
            onDismiss,
            enabled.editDetails,
        ) { actions.onEditDetails() }
        MoreRow(
            stringResource(if (unpins) Res.string.library_selection_unpin else Res.string.library_selection_pin),
            LibraryTags.SELECTION_PIN,
            onDismiss,
            enabled.pin,
        ) { actions.onTogglePin() }
    }
}

/** Asks before removing [count] titles from the library, which cannot be taken back (design section 5.1). */
@Composable
internal fun RemoveDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintDialog(
        title = pluralStringResource(Res.plurals.library_remove_title, count, count),
        onDismiss = onDismiss,
        message = stringResource(Res.string.library_remove_message),
        animate = animate,
        actions = {
            MintTextAction(
                stringResource(Res.string.library_cancel),
                onDismiss,
                Modifier.testTag(LibraryTags.REMOVE_CANCEL),
                tone = MintTone.Dim,
            )
            MintTextAction(
                stringResource(Res.string.library_remove_confirm),
                onConfirm,
                Modifier.testTag(LibraryTags.REMOVE_CONFIRM),
                tone = MintTone.Error,
            )
        },
    )
}

/**
 * "Which episode?": the question after a Continue that could not be pinned to one episode (design section 9). It lists the episodes
 * that matched the saved label, or the whole list with the closest match marked, and a tap answers with that episode.
 */
@Composable
internal fun ChapterQuestionDialog(
    choices: ChapterChoices,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    val message =
        if (choices.ambiguous) {
            stringResource(Res.string.library_chapters_ambiguous, choices.savedLabel, choices.seriesTitle)
        } else {
            stringResource(Res.string.library_chapters_missing, choices.savedLabel, choices.seriesTitle)
        }
    MintDialog(
        title = stringResource(Res.string.library_chapters_title),
        onDismiss = onDismiss,
        modifier = Modifier.testTag(LibraryTags.CHAPTERS_DIALOG),
        message = message,
        animate = animate,
        content = { ChoiceList(choices, onChoose) },
        actions = {
            MintTextAction(
                stringResource(Res.string.library_cancel),
                onDismiss,
                Modifier.testTag(LibraryTags.CHAPTERS_CANCEL),
                tone = MintTone.Dim,
            )
        },
    )
}

@Composable
private fun ChoiceList(
    choices: ChapterChoices,
    onChoose: (String) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val closestWords = stringResource(Res.string.library_chapters_closest)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = ChapterChoiceRules.firstVisibleIndex(choices))
    LazyColumn(state = listState, modifier = Modifier.heightIn(max = ChoicesMaxHeight).testTag(LibraryTags.CHAPTERS_LIST)) {
        // A source may repeat an episode id, and a lazy list throws on a repeated key, so the position joins the key.
        itemsIndexed(
            choices.choices,
            key = { index, choice -> ChapterChoiceRules.itemKey(index, choice.chapterId) },
            contentType = { _, _ -> CHOICE_CONTENT_TYPE },
        ) { _, choice ->
            val closest = choice.chapterId == choices.highlightChapterId
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(LibraryTags.chapterChoice(choice.chapterId))
                    .clickable(role = Role.Button) { onChoose(choice.chapterId) }
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                BasicText(
                    choice.title,
                    style = MintType.title(fonts).copy(fontSize = 15.sp, fontWeight = if (closest) FontWeight.Bold else FontWeight.Normal),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (closest) {
                    BasicText(
                        closestWords.mintCaps(),
                        style = MintType.label(fonts).copy(color = accent, fontSize = 11.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
