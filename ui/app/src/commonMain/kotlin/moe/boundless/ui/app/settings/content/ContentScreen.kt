package moe.boundless.ui.app.settings.content

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.content_adult_sources
import moe.boundless.ui.app.resources.content_covers
import moe.boundless.ui.app.resources.content_covers_blur
import moe.boundless.ui.app.resources.content_covers_hide
import moe.boundless.ui.app.resources.content_covers_show
import moe.boundless.ui.app.resources.content_lock_mature
import moe.boundless.ui.app.resources.content_lock_restricted
import moe.boundless.ui.app.resources.content_note
import moe.boundless.ui.app.resources.content_rating_mature
import moe.boundless.ui.app.resources.content_rating_restricted
import moe.boundless.ui.app.resources.content_rating_unknown
import moe.boundless.ui.app.resources.content_ratings
import moe.boundless.ui.app.resources.content_ratings_eyebrow
import moe.boundless.ui.app.resources.content_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Content page. */
public object ContentTags {
    public const val SCREEN: String = "content_screen"
    public const val ADULT_SOURCES: String = "content_adult_sources"

    public fun rating(name: String): String = "content_rating_$name"
}

/** The Content page in Mint: how a title of each rating shows (Show, Blur, Hide) and the switch for restricted sources. */
@Composable
public fun ContentScreen(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    Box(modifier.fillMaxSize().testTag(ContentTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.content_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            val content = state.content
            MintSection(stringResource(Res.string.content_covers))
            MintBody(stringResource(Res.string.content_note), color = MintColors.Dim)
            MintSection(stringResource(Res.string.content_ratings))
            MintBody(stringResource(Res.string.content_ratings_eyebrow), color = MintColors.Dim)
            val actions = ContentAction.entries
            val words =
                mapOf(
                    ContentAction.Show to stringResource(Res.string.content_covers_show),
                    ContentAction.Blur to stringResource(Res.string.content_covers_blur),
                    ContentAction.Hide to stringResource(Res.string.content_covers_hide),
                )
            val rows =
                listOf(
                    Triple(ContentRating.Unknown, content.unknownAction, false),
                    Triple(ContentRating.Mature, content.matureAction, content.matureLocked),
                    Triple(ContentRating.Restricted, content.restrictedAction, content.restrictedLocked),
                )
            for ((rating, action, locked) in rows) {
                val title =
                    stringResource(
                        when (rating) {
                            ContentRating.Unknown -> Res.string.content_rating_unknown
                            ContentRating.Mature -> Res.string.content_rating_mature
                            ContentRating.Restricted -> Res.string.content_rating_restricted
                        },
                    )
                MonoLabel(title, Modifier.padding(top = 14.dp), MintColors.Body)
                if (locked && rating != ContentRating.Unknown) {
                    MintBody(
                        stringResource(
                            if (rating == ContentRating.Mature) Res.string.content_lock_mature else Res.string.content_lock_restricted,
                        ),
                        color = MintColors.Dim,
                    )
                }
                MintChoices(
                    actions,
                    action,
                    { words.getValue(it) },
                    { if (!locked) onEvent(SettingsEvent.SetRatingAction(rating, it)) },
                    Modifier.testTag(ContentTags.rating(rating.name)),
                )
            }
            MintToggleRow(
                stringResource(Res.string.content_adult_sources),
                content.showAdultSources,
                { if (content.canShowAdultSources) onEvent(SettingsEvent.SetShowAdultSources(it)) },
                Modifier.padding(top = 18.dp).testTag(ContentTags.ADULT_SOURCES),
            )
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(SettingsEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}
