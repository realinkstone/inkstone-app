package moe.boundless.ui.app.more

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.library.HeroRecipes
import moe.boundless.ui.app.library.ScrollRules
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.more_account
import moe.boundless.ui.app.resources.more_advanced
import moe.boundless.ui.app.resources.more_app_lock
import moe.boundless.ui.app.resources.more_appearance
import moe.boundless.ui.app.resources.more_backup
import moe.boundless.ui.app.resources.more_check_updates
import moe.boundless.ui.app.resources.more_community
import moe.boundless.ui.app.resources.more_contact
import moe.boundless.ui.app.resources.more_content
import moe.boundless.ui.app.resources.more_diagnostics
import moe.boundless.ui.app.resources.more_discord
import moe.boundless.ui.app.resources.more_downloads
import moe.boundless.ui.app.resources.more_drive_backup
import moe.boundless.ui.app.resources.more_error_log
import moe.boundless.ui.app.resources.more_group_about
import moe.boundless.ui.app.resources.more_group_help
import moe.boundless.ui.app.resources.more_group_library
import moe.boundless.ui.app.resources.more_group_look
import moe.boundless.ui.app.resources.more_group_pages
import moe.boundless.ui.app.resources.more_group_reading
import moe.boundless.ui.app.resources.more_group_safety
import moe.boundless.ui.app.resources.more_group_sources
import moe.boundless.ui.app.resources.more_group_system
import moe.boundless.ui.app.resources.more_group_you
import moe.boundless.ui.app.resources.more_icloud
import moe.boundless.ui.app.resources.more_language
import moe.boundless.ui.app.resources.more_library_updates
import moe.boundless.ui.app.resources.more_local_files
import moe.boundless.ui.app.resources.more_moderation
import moe.boundless.ui.app.resources.more_navigation
import moe.boundless.ui.app.resources.more_network
import moe.boundless.ui.app.resources.more_notifications
import moe.boundless.ui.app.resources.more_parental
import moe.boundless.ui.app.resources.more_permissions
import moe.boundless.ui.app.resources.more_privacy
import moe.boundless.ui.app.resources.more_profile
import moe.boundless.ui.app.resources.more_reading
import moe.boundless.ui.app.resources.more_reading_activity
import moe.boundless.ui.app.resources.more_recent_updates
import moe.boundless.ui.app.resources.more_search
import moe.boundless.ui.app.resources.more_servers
import moe.boundless.ui.app.resources.more_source_preferences
import moe.boundless.ui.app.resources.more_source_safety
import moe.boundless.ui.app.resources.more_sources
import moe.boundless.ui.app.resources.more_statistics
import moe.boundless.ui.app.resources.more_storage
import moe.boundless.ui.app.resources.more_terms
import moe.boundless.ui.app.resources.more_title
import moe.boundless.ui.app.resources.more_tracking
import moe.boundless.ui.app.resources.more_translation
import moe.boundless.ui.app.resources.more_tts
import moe.boundless.ui.app.resources.more_upcoming
import moe.boundless.ui.app.resources.more_version
import moe.boundless.ui.app.resources.more_whats_new
import moe.boundless.ui.app.wide.WideCells
import moe.boundless.ui.app.wide.wideColumns
import moe.boundless.ui.app.wide.widePadding
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A page the More hub opens. Each platform says which it offers and opens them its own way. */
public enum class MoreLink {
    Profile,
    Account,
    Community,
    Backup,
    DriveBackup,
    Appearance,
    Navigation,
    Reading,
    Tts,
    Translation,
    LibraryUpdates,
    Downloads,
    Tracking,
    LocalFiles,
    Servers,
    RecentUpdates,
    Upcoming,
    Statistics,
    Sources,
    SourcePreferences,
    Content,
    SourceSafety,
    ParentalControls,
    AppLock,
    Notifications,
    Permissions,
    Network,
    Storage,
    WhatsNew,
    Contact,
    ErrorLog,
    Moderation,
    Discord,
    CheckForUpdates,
    Privacy,
    Terms,
    ReadingActivity,
    Advanced,
    Diagnostics,
    ICloud,
    Language,
}

/** A section of the hub: its eyebrow and its links, in the order a person reaches for them. */
internal class MoreGroup(
    val title: StringResource,
    val links: List<MoreLink>,
)

/**
 * The hub's sections. What a person changes most sits first (who they are, how the app looks, how it reads), the library and its
 * pages next, then sources and safety, the system, and help last.
 */
internal object MoreRules {
    val groups: List<MoreGroup> =
        listOf(
            MoreGroup(
                Res.string.more_group_you,
                listOf(
                    MoreLink.Profile,
                    MoreLink.Account,
                    MoreLink.Community,
                    MoreLink.ReadingActivity,
                    MoreLink.Backup,
                    MoreLink.DriveBackup,
                ),
            ),
            MoreGroup(Res.string.more_group_look, listOf(MoreLink.Appearance, MoreLink.Navigation, MoreLink.Language)),
            MoreGroup(Res.string.more_group_reading, listOf(MoreLink.Reading, MoreLink.Tts, MoreLink.Translation)),
            MoreGroup(
                Res.string.more_group_library,
                listOf(MoreLink.LibraryUpdates, MoreLink.Downloads, MoreLink.Tracking, MoreLink.LocalFiles, MoreLink.Servers),
            ),
            MoreGroup(Res.string.more_group_pages, listOf(MoreLink.RecentUpdates, MoreLink.Upcoming, MoreLink.Statistics)),
            MoreGroup(Res.string.more_group_sources, listOf(MoreLink.Sources, MoreLink.SourcePreferences)),
            MoreGroup(
                Res.string.more_group_safety,
                listOf(MoreLink.Content, MoreLink.SourceSafety, MoreLink.ParentalControls, MoreLink.AppLock),
            ),
            MoreGroup(
                Res.string.more_group_system,
                listOf(MoreLink.Notifications, MoreLink.Permissions, MoreLink.Network, MoreLink.Storage, MoreLink.Advanced),
            ),
            MoreGroup(
                Res.string.more_group_help,
                listOf(MoreLink.Contact, MoreLink.Discord, MoreLink.ErrorLog, MoreLink.Diagnostics, MoreLink.Moderation),
            ),
            MoreGroup(
                Res.string.more_group_about,
                listOf(MoreLink.WhatsNew, MoreLink.CheckForUpdates, MoreLink.Privacy, MoreLink.Terms),
            ),
        )

    /** The sections with only the links [offered] here; a section left with none is dropped. */
    fun shown(offered: Set<MoreLink>): List<MoreGroup> =
        groups.mapNotNull { group ->
            group.links
                .filter { it in offered }
                .takeIf { it.isNotEmpty() }
                ?.let { MoreGroup(group.title, it) }
        }

    /**
     * [groups] cut in order into [count] runs of about the same height (a section counts its links and its heading), each with the
     * place the section has in the whole, so a wide window reads down column by column.
     */
    fun columnsOf(
        groups: List<MoreGroup>,
        count: Int,
    ): List<List<IndexedValue<MoreGroup>>> {
        val weights = groups.map { it.links.size + 2 }
        val total = weights.sum()
        val runs = List(count) { mutableListOf<IndexedValue<MoreGroup>>() }
        var done = 0
        groups.withIndex().forEach { item ->
            val weight = weights[item.index]
            val column = ((done + weight / 2) * count / total.coerceAtLeast(1)).coerceAtMost(count - 1)
            runs[column] += item
            done += weight
        }
        return runs
    }
}

private fun MoreLink.words(): StringResource =
    when (this) {
        MoreLink.Profile -> Res.string.more_profile
        MoreLink.Account -> Res.string.more_account
        MoreLink.Community -> Res.string.more_community
        MoreLink.Backup -> Res.string.more_backup
        MoreLink.DriveBackup -> Res.string.more_drive_backup
        MoreLink.Appearance -> Res.string.more_appearance
        MoreLink.Navigation -> Res.string.more_navigation
        MoreLink.Reading -> Res.string.more_reading
        MoreLink.Tts -> Res.string.more_tts
        MoreLink.Translation -> Res.string.more_translation
        MoreLink.LibraryUpdates -> Res.string.more_library_updates
        MoreLink.Downloads -> Res.string.more_downloads
        MoreLink.Tracking -> Res.string.more_tracking
        MoreLink.LocalFiles -> Res.string.more_local_files
        MoreLink.Servers -> Res.string.more_servers
        MoreLink.RecentUpdates -> Res.string.more_recent_updates
        MoreLink.Upcoming -> Res.string.more_upcoming
        MoreLink.Statistics -> Res.string.more_statistics
        MoreLink.Sources -> Res.string.more_sources
        MoreLink.SourcePreferences -> Res.string.more_source_preferences
        MoreLink.Content -> Res.string.more_content
        MoreLink.SourceSafety -> Res.string.more_source_safety
        MoreLink.ParentalControls -> Res.string.more_parental
        MoreLink.AppLock -> Res.string.more_app_lock
        MoreLink.Notifications -> Res.string.more_notifications
        MoreLink.Permissions -> Res.string.more_permissions
        MoreLink.Network -> Res.string.more_network
        MoreLink.Storage -> Res.string.more_storage
        MoreLink.WhatsNew -> Res.string.more_whats_new
        MoreLink.Contact -> Res.string.more_contact
        MoreLink.ErrorLog -> Res.string.more_error_log
        MoreLink.Moderation -> Res.string.more_moderation
        MoreLink.Discord -> Res.string.more_discord
        MoreLink.CheckForUpdates -> Res.string.more_check_updates
        MoreLink.Privacy -> Res.string.more_privacy
        MoreLink.Terms -> Res.string.more_terms
        MoreLink.ReadingActivity -> Res.string.more_reading_activity
        MoreLink.Advanced -> Res.string.more_advanced
        MoreLink.Diagnostics -> Res.string.more_diagnostics
        MoreLink.ICloud -> Res.string.more_icloud
        MoreLink.Language -> Res.string.more_language
    }

/** Test tags of the More hub. */
public object MoreTags {
    public const val SCREEN: String = "more_screen"
    public const val LIST: String = "more_list"
    public const val SEARCH: String = "more_search"

    public fun link(link: MoreLink): String = "more_link_${link.name}"
}

private const val CONTENT_MAX_DP = 760
private const val TITLE_FADE_MS = 180
private val ActionInset = 6.dp

/**
 * The More tab in the Mint look: an index of the app's pages under numbered sections, the way a book's contents read. Each line is a
 * page's name in the display face with an arrow; a tap sends [onOpen]. [offered] is what this platform has; [version] stands at the
 * foot. [onSearch] puts Search in the bar; [notes] are short mono words at the end of a line, such as an update found.
 * [contentPadding] carries the insets, [animate] turns motion off.
 */
@Composable
public fun MoreScreen(
    offered: Set<MoreLink>,
    onOpen: (MoreLink) -> Unit,
    version: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    notes: Map<MoreLink, String> = emptyMap(),
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
) {
    val direction = LocalLayoutDirection.current
    val groups = remember(offered) { MoreRules.shown(offered) }
    val gonePx = with(LocalDensity.current) { HeroRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val compact = LocalCompactTops.current
    val titleShown by remember(listState, gonePx, compact) {
        derivedStateOf {
            compact ||
                ScrollRules.titleShown(true, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, gonePx)
        }
    }
    val entrances = rememberEntrances()
    val desktop = LocalMintDesktop.current
    BoxWithConstraints(
        modifier.fillMaxSize().background(MintColors.Page).testTag(MoreTags.SCREEN),
        contentAlignment = Alignment.TopCenter,
    ) {
        val columns = wideColumns(maxWidth, desktop)
        Column(
            Modifier
                .then(if (columns > 1) Modifier.widePadding(true) else Modifier.widthIn(max = CONTENT_MAX_DP.dp))
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            val fade by animateFloatAsState(if (titleShown) 1f else 0f, tween(TITLE_FADE_MS), label = "moreBarTitle")
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(MintMetrics.BarHeight)
                    .padding(horizontal = MintMetrics.Gutter),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .graphicsLayer { alpha = fade }
                        .then(if (titleShown) Modifier else Modifier.clearAndSetSemantics {}),
                ) { MonoLabel(stringResource(Res.string.more_title), Modifier.semantics { heading() }, MintColors.Bone) }
                if (onSearch != null) {
                    MintTextAction(
                        stringResource(Res.string.more_search),
                        onSearch,
                        Modifier.align(Alignment.CenterEnd).offset(x = ActionInset).testTag(MoreTags.SEARCH),
                    )
                }
            }
            LazyColumn(
                Modifier.fillMaxSize().testTag(MoreTags.LIST),
                state = listState,
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 32.dp),
            ) {
                item(key = "headline") {
                    if (compact) {
                        Spacer(Modifier.height(8.dp))
                    } else {
                        FittedHeadline(
                            stringResource(Res.string.more_title),
                            Modifier.fillMaxWidth().padding(
                                start = MintMetrics.Gutter,
                                end = MintMetrics.Gutter,
                                top = 4.dp,
                                bottom = 8.dp,
                            ),
                            largest = HeroRecipes.HEADLINE_LARGEST_SP.sp,
                            animate = animate,
                        )
                    }
                }
                if (columns > 1) {
                    // Sections in columns that read down like a book's contents, each column about as tall as the others.
                    item(key = "columns") {
                        val parts = remember(groups, columns) { MoreRules.columnsOf(groups, columns) }
                        WideCells(columns, parts.size) { cell ->
                            Column(Modifier.fillMaxWidth()) {
                                parts[cell].forEach { (index, group) ->
                                    Section(
                                        index + 1,
                                        stringResource(group.title),
                                        Modifier.fadeUp(entrances, group.title.key, index, animate),
                                    ) {
                                        group.links.forEachIndexed { at, link ->
                                            LinkRow(link, notes[link], at == group.links.lastIndex, onOpen)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    groups.forEachIndexed { index, group ->
                        item(key = "group:${group.title.key}") {
                            Section(index + 1, stringResource(group.title), Modifier.fadeUp(entrances, group.title.key, index, animate)) {
                                group.links.forEachIndexed { at, link -> LinkRow(link, notes[link], at == group.links.lastIndex, onOpen) }
                            }
                        }
                    }
                }
                item(key = "version") {
                    MonoLabel(
                        stringResource(Res.string.more_version, version),
                        Modifier.padding(start = MintMetrics.Gutter, top = 36.dp),
                    )
                }
            }
        }
    }
}

/** A numbered section: the number in the accent and the name in mono, then its lines. */
@Composable
private fun Section(
    number: Int,
    name: String,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = 30.dp)) {
        Row(
            Modifier.padding(horizontal = MintMetrics.Gutter).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoLabel(number.toString().padStart(2, '0'), color = LocalMintAccent.current)
            MonoLabel(name, Modifier.semantics { heading() }, MintColors.Bone)
        }
        Hairline(Modifier.padding(horizontal = MintMetrics.Gutter))
        content()
    }
}

@Composable
private fun LinkRow(
    link: MoreLink,
    note: String?,
    last: Boolean,
    onOpen: (MoreLink) -> Unit,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onOpen(link) }
                .padding(horizontal = MintMetrics.Gutter, vertical = 15.dp)
                .testTag(MoreTags.link(link)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                stringResource(link.words()),
                Modifier.weight(1f),
                style = MintType.title(fonts).copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold),
                maxLines = 1,
            )
            if (note != null) MonoLabel(note, Modifier.padding(start = 12.dp, end = 12.dp), LocalMintAccent.current)
            Arrow(MintColors.Dim, Modifier.size(12.dp))
        }
        if (!last) Hairline(Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter))
    }
}
