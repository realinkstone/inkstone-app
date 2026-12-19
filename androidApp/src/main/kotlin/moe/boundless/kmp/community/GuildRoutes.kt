package moe.boundless.kmp.community

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.social.guilds.ApplySheetEvent
import moe.boundless.feature.social.guilds.ApplySheetViewModel
import moe.boundless.feature.social.guilds.DiscoverViewModel
import moe.boundless.feature.social.guilds.GuildLookEditorViewModel
import moe.boundless.feature.social.guilds.GuildPageViewModel
import moe.boundless.feature.social.guilds.GuildSettingsViewModel
import moe.boundless.feature.social.guilds.MembersViewModel
import moe.boundless.feature.social.guilds.RanksEditorViewModel
import moe.boundless.feature.social.guilds.RequestsQueueViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.community.GuildApplySheet
import moe.boundless.ui.app.community.GuildDiscoverScreen
import moe.boundless.ui.app.community.GuildLookScreen
import moe.boundless.ui.app.community.GuildMembersScreen
import moe.boundless.ui.app.community.GuildNav
import moe.boundless.ui.app.community.GuildPageScreen
import moe.boundless.ui.app.community.GuildQueueScreen
import moe.boundless.ui.app.community.GuildRanksScreen
import moe.boundless.ui.app.community.GuildSettingsScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/*
 * The guild pages: the shared Mint screens over the shared state holders. Each page is keyed by its guild so a screen shown for
 * another guild gets its own holder.
 */

@Composable
private fun rememberGuildNav(nav: CommunityNav): GuildNav {
    val context = LocalContext.current
    return remember(nav, context) {
        GuildNav(
            back = nav.back,
            openDiscover = nav.openDiscover,
            openGuild = nav.openGuild,
            openReader = { person -> nav.openReader(ReaderTarget.of(person)) },
            openMembers = nav.openMembers,
            openRequests = nav.openGuildRequests,
            openRanks = nav.openRanks,
            openSettings = nav.openSettings,
            openLook = nav.openLook,
            shareGuild = { slug -> shareGuildLink(context, slug) },
        )
    }
}

// The system share sheet with the guild's public link.
private fun shareGuildLink(
    context: Context,
    slug: String,
) {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://boundless.moe/guild/$slug")
        }
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
internal fun DiscoverRoute(nav: CommunityNav) {
    val viewModel = koinViewModel<DiscoverViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    MintPage { padding, animate ->
        GuildDiscoverScreen(
            state,
            viewModel::onEvent,
            guildNav,
            LocalConfiguration.current.locales[0].language,
            contentPadding = padding,
            animate = animate,
        )
    }
}

@Composable
internal fun GuildPageRoute(
    slug: String?,
    nav: CommunityNav,
) {
    val viewModel =
        koinViewModel<GuildPageViewModel>(
            key = "guild-${slug.orEmpty()}",
            parameters = { if (slug == null) parametersOf() else parametersOf(slug) },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    MintPage { padding, animate ->
        GuildPageScreen(
            state,
            viewModel::onEvent,
            guildNav,
            apply = { guild, onDismiss, onSent -> ApplyHost(guild, animate, onDismiss, onSent) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

/** The apply sheet of one guild over its own holder, fresh per open so a reopened sheet does not keep the old answer. */
@Composable
private fun ApplyHost(
    slug: String,
    animate: Boolean,
    onDismiss: () -> Unit,
    onSent: () -> Unit,
) {
    val opened = rememberSaveable { System.nanoTime() }
    val viewModel = koinViewModel<ApplySheetViewModel>(key = "apply-$slug-$opened", parameters = { parametersOf(slug) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (ApplySheetEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    GuildApplySheet(state, onEvent, onDismiss, onSent, animate)
}

@Composable
internal fun MembersRoute(
    slug: String,
    nav: CommunityNav,
) {
    val viewModel = koinViewModel<MembersViewModel>(key = "members-$slug", parameters = { parametersOf(slug) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    MintPage { padding, animate -> GuildMembersScreen(state, viewModel::onEvent, guildNav, contentPadding = padding, animate = animate) }
}

@Composable
internal fun RequestsQueueRoute(
    slug: String,
    nav: CommunityNav,
) {
    val viewModel = koinViewModel<RequestsQueueViewModel>(key = "queue-$slug", parameters = { parametersOf(slug) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    MintPage { padding, animate -> GuildQueueScreen(state, viewModel::onEvent, guildNav, contentPadding = padding, animate = animate) }
}

@Composable
internal fun GuildSettingsRoute(
    slug: String,
    nav: CommunityNav,
) {
    val viewModel = koinViewModel<GuildSettingsViewModel>(key = "settings-$slug", parameters = { parametersOf(slug) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    val options = rememberCommunityOptions()
    MintPage { padding, animate ->
        GuildSettingsScreen(state, viewModel::onEvent, guildNav, options, contentPadding = padding, animate = animate)
    }
}

@Composable
internal fun GuildLookRoute(
    slug: String,
    nav: CommunityNav,
) {
    val viewModel = koinViewModel<GuildLookEditorViewModel>(key = "look-$slug", parameters = { parametersOf(slug) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    MintPage { padding, animate -> GuildLookScreen(slug, state, viewModel::onEvent, guildNav, contentPadding = padding, animate = animate) }
}

@Composable
internal fun RanksEditorRoute(
    slug: String,
    nav: CommunityNav,
) {
    val viewModel = koinViewModel<RanksEditorViewModel>(key = "ranks-$slug", parameters = { parametersOf(slug) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val guildNav = rememberGuildNav(nav)
    MintPage { padding, animate -> GuildRanksScreen(state, viewModel::onEvent, guildNav, contentPadding = padding, animate = animate) }
}
