package moe.boundless.ui.app.series

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.sources.SourcesEvent
import moe.boundless.feature.series.sources.SourcesUiState
import moe.boundless.feature.social.friends.TitleFriendsStripUiState
import moe.boundless.feature.tracking.screen.TrackCardEvent
import moe.boundless.feature.tracking.screen.TrackCardUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.series_cancel
import moe.boundless.ui.app.resources.series_details_name
import moe.boundless.ui.app.resources.series_details_rating
import moe.boundless.ui.app.resources.series_done
import moe.boundless.ui.app.resources.series_mark_all_read
import moe.boundless.ui.app.resources.series_mark_all_unread
import moe.boundless.ui.app.resources.series_mark_body
import moe.boundless.ui.app.resources.series_mark_read_title
import moe.boundless.ui.app.resources.series_mark_unread_title
import moe.boundless.ui.app.resources.series_menu_categories
import moe.boundless.ui.app.resources.series_menu_copy_link
import moe.boundless.ui.app.resources.series_menu_cover
import moe.boundless.ui.app.resources.series_menu_cover_camera
import moe.boundless.ui.app.resources.series_menu_cover_file
import moe.boundless.ui.app.resources.series_menu_details
import moe.boundless.ui.app.resources.series_menu_export
import moe.boundless.ui.app.resources.series_menu_migrate
import moe.boundless.ui.app.resources.series_menu_paste_cover
import moe.boundless.ui.app.resources.series_menu_refresh
import moe.boundless.ui.app.resources.series_menu_reset_cover
import moe.boundless.ui.app.resources.series_menu_share
import moe.boundless.ui.app.resources.series_menu_sources
import moe.boundless.ui.app.resources.series_menu_track
import moe.boundless.ui.app.resources.series_menu_website
import moe.boundless.ui.app.resources.series_more
import moe.boundless.ui.app.resources.series_rating_default
import moe.boundless.ui.app.resources.series_rating_mature
import moe.boundless.ui.app.resources.series_rating_unrestricted
import moe.boundless.ui.app.resources.series_save
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * What the title page asks its platform to do, since each does it its own way: a null one is left out of the menu. The page itself
 * handles refresh, edit details, reset cover and mark all.
 */
@Immutable
public class SeriesHostActions(
    public val onOpenComments: (() -> Unit)? = null,
    public val onOpenTracking: (() -> Unit)? = null,
    public val onEditCategories: (() -> Unit)? = null,
    public val onChangeCover: (() -> Unit)? = null,
    public val onPasteCover: (() -> Unit)? = null,
    public val onCoverFromCamera: (() -> Unit)? = null,
    public val onCoverFromFile: (() -> Unit)? = null,
    public val onOpenSources: (() -> Unit)? = null,
    public val onMigrate: (() -> Unit)? = null,
    public val onOpenWebsite: (() -> Unit)? = null,
    public val onCopyLink: (() -> Unit)? = null,
    public val onExport: (() -> Unit)? = null,
    public val onShare: (() -> Unit)? = null,
)

/**
 * The page's other parts, each its own view model's state with its events: tracking, what the databases know, other sources and
 * copies. A null part is left off the page.
 */
@Immutable
public class SeriesExtras(
    public val track: TrackCardUiState? = null,
    public val onTrack: (TrackCardEvent) -> Unit = {},
    public val about: MetadataUiState? = null,
    public val onAbout: (MetadataEvent) -> Unit = {},
    public val sources: SourcesUiState? = null,
    public val onSources: (SourcesEvent) -> Unit = {},
    public val copies: SeriesCopiesUiState? = null,
    public val onCopies: (SeriesCopiesEvent) -> Unit = {},
    public val friends: TitleFriendsStripUiState? = null,
)

/** The page's menu: a sheet of everything that is not on the page itself. */
@Composable
internal fun SeriesMenuSheet(
    state: SeriesUiState,
    host: SeriesHostActions,
    onEvent: (SeriesEvent) -> Unit,
    onEditDetails: () -> Unit,
    onMarkAll: (read: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    MintSheet(onDismiss, title = stringResource(Res.string.series_more), doneLabel = stringResource(Res.string.series_done)) {
        @Composable
        fun item(
            text: String,
            run: () -> Unit,
        ) = MintOptionRow(text, false, {
            onDismiss()
            run()
        })
        item(stringResource(Res.string.series_menu_refresh)) { onEvent(SeriesEvent.Refresh) }
        host.onOpenTracking?.let { item(stringResource(Res.string.series_menu_track), it) }
        val saved = state.library.inLibrary && !state.library.isBusy
        if (saved) host.onEditCategories?.let { item(stringResource(Res.string.series_menu_categories), it) }
        if (state.details != null) item(stringResource(Res.string.series_menu_details), onEditDetails)
        if (state.customCover.canReplace) {
            host.onChangeCover?.let { item(stringResource(Res.string.series_menu_cover), it) }
            host.onPasteCover?.let { item(stringResource(Res.string.series_menu_paste_cover), it) }
            host.onCoverFromCamera?.let { item(stringResource(Res.string.series_menu_cover_camera), it) }
            host.onCoverFromFile?.let { item(stringResource(Res.string.series_menu_cover_file), it) }
        }
        if (state.customCover.isCustom) item(stringResource(Res.string.series_menu_reset_cover)) { onEvent(SeriesEvent.ResetCover) }
        if (state.chapters.total > 0) {
            item(stringResource(Res.string.series_mark_all_read)) { onMarkAll(true) }
            item(stringResource(Res.string.series_mark_all_unread)) { onMarkAll(false) }
        }
        host.onExport?.let { item(stringResource(Res.string.series_menu_export), it) }
        host.onShare?.let { item(stringResource(Res.string.series_menu_share), it) }
        host.onOpenSources?.let { item(stringResource(Res.string.series_menu_sources), it) }
        if (saved) host.onMigrate?.let { item(stringResource(Res.string.series_menu_migrate), it) }
        host.onOpenWebsite?.let { item(stringResource(Res.string.series_menu_website), it) }
        host.onCopyLink?.let { item(stringResource(Res.string.series_menu_copy_link), it) }
    }
}

/** Asks before every chapter is marked: it cannot be taken back in one step, and trackers follow it. */
@Composable
internal fun MarkAllDialog(
    read: Boolean,
    total: Int,
    onEvent: (SeriesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    MintDialog(
        stringResource(if (read) Res.string.series_mark_read_title else Res.string.series_mark_unread_title),
        onDismiss,
        message = stringResource(Res.string.series_mark_body, total),
    ) {
        MintTextAction(stringResource(Res.string.series_cancel), onDismiss, tone = MintTone.Dim)
        MintTextAction(stringResource(if (read) Res.string.series_mark_all_read else Res.string.series_mark_all_unread), {
            onEvent(if (read) SeriesEvent.MarkAllRead else SeriesEvent.MarkAllUnread)
            onDismiss()
        }, tone = MintTone.Accent)
    }
}

/** The display title and a content rating that can only be raised. Saving both blank puts the source's back. */
@Composable
internal fun EditDetailsDialog(
    details: TitleDetails,
    onEvent: (SeriesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(details) { mutableStateOf(details.title) }
    var rating by remember(details) { mutableStateOf(details.rating) }
    MintDialog(
        stringResource(Res.string.series_menu_details),
        onDismiss,
        content = {
            MintTextField(
                title,
                { title = it.take(TitleOverrides.TITLE_LIMIT) },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.series_details_name),
                placeholder = details.originalTitle,
            )
            MonoLabel(stringResource(Res.string.series_details_rating), Modifier.padding(top = 18.dp, bottom = 4.dp))
            MintOptionRow(stringResource(Res.string.series_rating_default), rating == null, { rating = null })
            details.ratingChoices.forEach { choice ->
                MintOptionRow(ratingText(choice), rating == choice, { rating = choice })
            }
        },
    ) {
        MintTextAction(stringResource(Res.string.series_cancel), onDismiss, tone = MintTone.Dim)
        MintTextAction(stringResource(Res.string.series_save), {
            onEvent(SeriesEvent.SaveTitleDetails(title.trim(), rating))
            onDismiss()
        }, tone = MintTone.Accent)
    }
}

@Composable
private fun ratingText(rating: ContentRating): String =
    stringResource(
        when (rating) {
            ContentRating.Mature -> Res.string.series_rating_mature
            ContentRating.Restricted -> Res.string.series_rating_unrestricted
            ContentRating.Unknown -> Res.string.series_rating_default
        },
    )
