package moe.boundless.ui.app.settings.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.feature.settings.cards.CardBadgesEvent
import moe.boundless.feature.settings.cards.CardBadgesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cardbadges_corner_bottom_left
import moe.boundless.ui.app.resources.cardbadges_corner_bottom_right
import moe.boundless.ui.app.resources.cardbadges_corner_top_left
import moe.boundless.ui.app.resources.cardbadges_corner_top_right
import moe.boundless.ui.app.resources.cardbadges_corners
import moe.boundless.ui.app.resources.cardbadges_corners_note
import moe.boundless.ui.app.resources.cardbadges_extra
import moe.boundless.ui.app.resources.cardbadges_extra_note
import moe.boundless.ui.app.resources.cardbadges_kind_content_rating
import moe.boundless.ui.app.resources.cardbadges_kind_downloaded_count
import moe.boundless.ui.app.resources.cardbadges_kind_in_library
import moe.boundless.ui.app.resources.cardbadges_kind_new_chapters
import moe.boundless.ui.app.resources.cardbadges_kind_pinned
import moe.boundless.ui.app.resources.cardbadges_kind_reading_status
import moe.boundless.ui.app.resources.cardbadges_kind_source
import moe.boundless.ui.app.resources.cardbadges_kind_tracker_score
import moe.boundless.ui.app.resources.cardbadges_kind_unread_count
import moe.boundless.ui.app.resources.cardbadges_note_in_library
import moe.boundless.ui.app.resources.cardbadges_note_source
import moe.boundless.ui.app.resources.cardbadges_note_tracker_score
import moe.boundless.ui.app.resources.cardbadges_reset
import moe.boundless.ui.app.resources.cardbadges_show
import moe.boundless.ui.app.resources.cardbadges_switch_in_library
import moe.boundless.ui.app.resources.cardbadges_text
import moe.boundless.ui.app.resources.cardbadges_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Card Badges page. */
public object CardBadgesTags {
    public const val SCREEN: String = "card_badges_screen"
    public const val RESET: String = "card_badges_reset"
}

/** The Card Badges page in Mint: which badges a cover carries, the corner each sits in and the extra line under a title. */
@Composable
public fun CardBadgesScreen(
    state: CardBadgesUiState,
    onEvent: (CardBadgesEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(
        stringResource(Res.string.cardbadges_title),
        onBack,
        modifier.testTag(CardBadgesTags.SCREEN),
        contentPadding,
        animate,
    ) {
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSettingsPage
        }
        MintSection(stringResource(Res.string.cardbadges_show))
        for (kind in state.switchKinds) {
            val note = noteOf(kind)
            MintToggleRow(
                stringResource(if (kind == PosterBadgeKind.InLibrary) Res.string.cardbadges_switch_in_library else kindName(kind)),
                state.badges.isOn(kind),
                { onEvent(CardBadgesEvent.SetBadge(kind, it)) },
                note = note?.let { stringResource(it) },
            )
        }

        MintSection(stringResource(Res.string.cardbadges_corners))
        val corners =
            mapOf(
                PosterBadgeCorner.TopLeft to stringResource(Res.string.cardbadges_corner_top_left),
                PosterBadgeCorner.TopRight to stringResource(Res.string.cardbadges_corner_top_right),
                PosterBadgeCorner.BottomLeft to stringResource(Res.string.cardbadges_corner_bottom_left),
                PosterBadgeCorner.BottomRight to stringResource(Res.string.cardbadges_corner_bottom_right),
            )
        for (kind in state.cornerKinds) {
            MonoLabel(stringResource(kindName(kind)), Modifier.padding(top = 12.dp), MintColors.Body)
            MintChoices(
                PosterBadgeCorner.entries,
                state.cornerOf(kind),
                { corners.getValue(it) },
                { onEvent(CardBadgesEvent.SetCorner(kind, it)) },
            )
        }
        if (state.badges.hasCustomCorners) {
            MintTextAction(
                stringResource(Res.string.cardbadges_reset),
                { onEvent(CardBadgesEvent.ResetCorners) },
                Modifier.padding(top = 8.dp).testTag(CardBadgesTags.RESET),
            )
        }
        MintBody(stringResource(Res.string.cardbadges_corners_note), Modifier.padding(top = 8.dp), MintColors.Dim)

        MintSection(stringResource(Res.string.cardbadges_text))
        MintToggleRow(
            stringResource(Res.string.cardbadges_extra),
            state.showExtraCardInfo,
            { onEvent(CardBadgesEvent.SetExtraInfo(it)) },
            note = stringResource(Res.string.cardbadges_extra_note),
        )
    }
}

private fun kindName(kind: PosterBadgeKind): StringResource =
    when (kind) {
        PosterBadgeKind.ContentRating -> Res.string.cardbadges_kind_content_rating
        PosterBadgeKind.ReadingStatus -> Res.string.cardbadges_kind_reading_status
        PosterBadgeKind.NewChapters -> Res.string.cardbadges_kind_new_chapters
        PosterBadgeKind.UnreadCount -> Res.string.cardbadges_kind_unread_count
        PosterBadgeKind.DownloadedCount -> Res.string.cardbadges_kind_downloaded_count
        PosterBadgeKind.Pinned -> Res.string.cardbadges_kind_pinned
        PosterBadgeKind.TrackerScore -> Res.string.cardbadges_kind_tracker_score
        PosterBadgeKind.Source -> Res.string.cardbadges_kind_source
        PosterBadgeKind.InLibrary -> Res.string.cardbadges_kind_in_library
    }

private fun noteOf(kind: PosterBadgeKind): StringResource? =
    when (kind) {
        PosterBadgeKind.TrackerScore -> Res.string.cardbadges_note_tracker_score
        PosterBadgeKind.Source -> Res.string.cardbadges_note_source
        PosterBadgeKind.InLibrary -> Res.string.cardbadges_note_in_library
        else -> null
    }
