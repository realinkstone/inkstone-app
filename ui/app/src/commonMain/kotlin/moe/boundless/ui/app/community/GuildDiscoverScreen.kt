package moe.boundless.ui.app.community

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.JoinMode
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.DiscoverEvent
import moe.boundless.feature.social.guilds.DiscoverUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_active_count
import moe.boundless.ui.app.resources.cg_discover_empty_body
import moe.boundless.ui.app.resources.cg_discover_empty_title
import moe.boundless.ui.app.resources.cg_discover_search
import moe.boundless.ui.app.resources.cg_discover_title
import moe.boundless.ui.app.resources.cg_filter_all
import moe.boundless.ui.app.resources.cg_filter_my_language
import moe.boundless.ui.app.resources.cg_members
import moe.boundless.ui.app.resources.cg_roleplay
import moe.boundless.ui.app.resources.cg_show_more
import moe.boundless.ui.app.resources.cg_waitlist
import moe.boundless.ui.app.resources.cx_mode_open
import moe.boundless.ui.app.resources.cx_mode_request
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the guild pages. */
public object GuildTags {
    public const val SEARCH: String = "guild_search"
    public const val LIST: String = "guild_list"
    public const val JOIN: String = "guild_join"
    public const val APPLY: String = "guild_apply"
    public const val APPLY_SEND: String = "guild_apply_send"
    public const val SAVE: String = "guild_save"
}

/**
 * Discover in Mint: the public guilds, searched and filtered. Invite only and closed guilds are never listed. [language] is the
 * device language the "My language" filter asks for.
 */
@Composable
public fun GuildDiscoverScreen(
    state: DiscoverUiState,
    onEvent: (DiscoverEvent) -> Unit,
    nav: GuildNav,
    language: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var query by rememberSaveable { mutableStateOf(state.query) }
    // A query restored after process death is not yet in the view model.
    LaunchedEffect(Unit) { if (query.isNotEmpty() && state.query != query) onEvent(DiscoverEvent.SetQuery(query)) }
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(stringResource(Res.string.cg_discover_title), nav.back, Modifier, contentPadding, animate) {
            MintTextField(
                query,
                {
                    query = it
                    onEvent(DiscoverEvent.SetQuery(it))
                },
                Modifier.padding(top = 8.dp),
                placeholder = stringResource(Res.string.cg_discover_search),
                fieldModifier = Modifier.testTag(GuildTags.SEARCH),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MintTextAction(
                    stringResource(Res.string.cg_filter_all),
                    {
                        onEvent(DiscoverEvent.SetMode(null))
                        onEvent(DiscoverEvent.SetRoleplayOnly(false))
                    },
                    tone = MintTone.Bone,
                    dot = state.mode == null && !state.roleplayOnly,
                )
                MintTextAction(
                    stringResource(Res.string.cx_mode_open),
                    { onEvent(DiscoverEvent.SetMode(GuildRules.toggleMode(state.mode, JoinMode.Open))) },
                    dot = state.mode == JoinMode.Open,
                )
                MintTextAction(
                    stringResource(Res.string.cx_mode_request),
                    { onEvent(DiscoverEvent.SetMode(GuildRules.toggleMode(state.mode, JoinMode.Request))) },
                    dot = state.mode == JoinMode.Request,
                )
                MintTextAction(
                    stringResource(Res.string.cg_roleplay),
                    { onEvent(DiscoverEvent.SetRoleplayOnly(!state.roleplayOnly)) },
                    dot = state.roleplayOnly,
                )
                MintTextAction(
                    stringResource(Res.string.cg_filter_my_language),
                    { onEvent(DiscoverEvent.SetLanguage(GuildRules.toggleLanguage(state.language, language))) },
                    dot = state.language != null,
                )
            }
            when (state.phase) {
                SocialPhase.Loading -> {
                    GuildLoading()
                }

                SocialPhase.Failed -> {
                    CommunityFailure(state.error, { onEvent(DiscoverEvent.Refresh) })
                }

                SocialPhase.Ready -> {
                    if (state.items.isEmpty()) {
                        QuietNote(
                            stringResource(Res.string.cg_discover_empty_title),
                            stringResource(Res.string.cg_discover_empty_body),
                        )
                    } else {
                        state.items.forEachIndexed { index, card ->
                            if (index > 0) Hairline()
                            GuildCardRow(card) { nav.openGuild(card.slug) }
                        }
                        if (state.more) {
                            MintTextAction(
                                stringResource(Res.string.cg_show_more),
                                { onEvent(DiscoverEvent.LoadMore) },
                                Modifier.padding(top = 8.dp),
                                tone = MintTone.Accent,
                                enabled = !state.loadingMore,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One guild in a list: its banner as a swatch, its name with the quiet tag, one line of how many read, and its mode at the end. A
 * full open guild reads as a waitlist.
 */
@Composable
internal fun GuildCardRow(
    card: GuildCard,
    onClick: () -> Unit,
) {
    val facts =
        listOfNotNull(
            pluralStringResource(Res.plurals.cg_members, card.members, card.members),
            stringResource(Res.string.cg_active_count, card.active),
            stringResource(Res.string.cg_roleplay).takeIf { card.roleplay },
        ).joinToString(", ")
    GuildListRow(
        taggedName(card.name, card.tag),
        facts,
        onClick = onClick,
        leading = { BannerSwatch(card.look, Modifier.size(42.dp)) },
        trailing = {
            if (GuildRules.isWaitlist(card)) {
                TonePill(stringResource(Res.string.cg_waitlist), CommunityPalette.Warn)
            } else {
                ModePill(card.mode)
            }
        },
    )
}
