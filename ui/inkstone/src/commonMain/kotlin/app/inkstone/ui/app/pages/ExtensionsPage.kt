package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkLinks
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.app.PendingRepoLink
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkCard
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkHeadline
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkInitials
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMark
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkSearchField
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkSwitch
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.settings.ContentSection
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.LanguageOrder
import moe.boundless.feature.sources.catalog.ListingInstallStatus
import moe.boundless.feature.sources.catalog.ListingRow
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogViewModel
import moe.boundless.feature.sources.home.PendingRepoItem
import moe.boundless.feature.sources.home.RepoTerms
import moe.boundless.feature.sources.home.SourcesDestination
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val MEDIUMS = listOf(MediumFilter.All, MediumFilter.Comics, MediumFilter.Novels, MediumFilter.Video)
private val MEDIUM_NAMES = listOf("All", "Comics", "Novels", "Video")

internal fun mediumWord(medium: SourceMedium): String =
    when (medium) {
        SourceMedium.Comics -> "Comics"
        SourceMedium.Novel -> "Novels"
        SourceMedium.Both -> "Comics and novels"
        SourceMedium.Video -> "Video"
    }

/** A source's round icon, or its initials. */
@Composable
internal fun SourceIcon(
    icon: ImageRef?,
    name: String,
    size: Int = 40,
) {
    val m = Modifier.size(size.dp).clip(CircleShape)
    if (icon != null) InkImage(icon, m) else InkInitials(name, m)
}

@Composable
internal fun ExtensionsPage(nav: InkNavigator) {
    val vm = koinViewModel<SourcesHomeViewModel>()
    val state by vm.state.collectAsState()
    NavEffect(state.navRequest, { vm.onEvent(SourcesHomeEvent.NavHandled(it)) }) { d ->
        when (d) {
            is SourcesDestination.RepoCatalog -> nav.push(InkPage.Catalog(d.repoUrl))
            else -> Unit
        }
    }
    val settingsVm = koinViewModel<SettingsViewModel>()
    val settings by settingsVm.state.collectAsState()
    // A repository address that came in a link (the website's Add to Inkstone button) is asked about here, never added silently.
    val linked by PendingRepoLink.url.collectAsState()
    LaunchedEffect(linked) {
        val url = PendingRepoLink.take() ?: return@LaunchedEffect
        vm.onEvent(SourcesHomeEvent.AddRepoUrlChanged(url))
        vm.onEvent(SourcesHomeEvent.AddRepo)
    }
    val host = LocalInkstoneHost.current
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                InkPageHead(
                    kicker = "${state.installedCount} installed",
                    lead = "Your sources,",
                    seal = "your choice.",
                    note = "Inkstone comes with no extensions. Add a repository you trust, then install the sources you want from it.",
                    modifier = Modifier.padding(top = 20.dp, bottom = 20.dp),
                ) {
                    InkIconButton(InkIcons.Refresh, "Check for updates", { vm.onEvent(SourcesHomeEvent.CheckForUpdates) })
                }
            }
            item { InkKicker("Repositories", Modifier.padding(start = InkSpace.Gutter, bottom = 10.dp)) }
            items(state.repos, key = { "repo-" + it.url }) { repo ->
                InkCard(
                    Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 5.dp),
                    onClick = { nav.push(InkPage.Catalog(repo.url)) },
                    padding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RepoIcon(repo.url, repo.name)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val address = repo.url.removePrefix("https://").trimEnd('/')
                            BasicText(repo.name, style = InkText.title(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText(
                                if (address.equals(repo.name, ignoreCase = true)) "Repository" else address,
                                style = InkText.small(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        InkButton("Browse", { nav.push(InkPage.Catalog(repo.url)) }, kind = InkButtonKind.Ghost)
                        InkIconButton(
                            InkIcons.Close,
                            "Remove ${repo.name}",
                            { vm.onEvent(SourcesHomeEvent.RemoveRepo(repo.url)) },
                            tint = Ink.colors.muted,
                        )
                    }
                }
            }
            item(key = "add-repo") {
                Column(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InkSearchField(
                            state.addRepoUrl,
                            { vm.onEvent(SourcesHomeEvent.AddRepoUrlChanged(it)) },
                            "Repository address",
                            Modifier.weight(1f),
                            onSearch = { if (it.isNotBlank()) vm.onEvent(SourcesHomeEvent.AddRepo) },
                            icon = InkIcons.Globe,
                        )
                        Spacer(Modifier.width(10.dp))
                        InkButton(
                            "Add",
                            { vm.onEvent(SourcesHomeEvent.AddRepo) },
                            icon = InkIcons.Plus,
                            enabled = state.addRepoUrl.isNotBlank(),
                        )
                    }
                    state.addRepoError?.let {
                        Spacer(Modifier.height(6.dp))
                        BasicText(it, style = InkText.small().copy(color = Ink.colors.danger))
                    }
                }
            }
            state.pendingRepo?.let { pending ->
                item(key = "pending-" + pending.url) {
                    PendingRepoCard(
                        pending,
                        onAdd = { vm.onEvent(SourcesHomeEvent.ConfirmAddRepo) },
                        onCancel = { vm.onEvent(SourcesHomeEvent.CancelAddRepo) },
                    )
                }
            }
            if (state.isLoaded && state.repos.isEmpty() && state.pendingRepo == null) {
                item(key = "where") { WhereToFind { host.openUrl(InkLinks.WEBSITE) } }
            }
            item {
                Column(Modifier.padding(top = 28.dp, bottom = 8.dp)) {
                    InkKicker("Installed", Modifier.padding(start = InkSpace.Gutter, bottom = 10.dp))
                    InkPillTabs(
                        MEDIUM_NAMES,
                        MEDIUMS.indexOf(state.mediumFilter),
                        { vm.onEvent(SourcesHomeEvent.MediumFilterChanged(MEDIUMS[it])) },
                    )
                }
            }
            if (state.isLoaded && state.installed.isEmpty()) {
                item {
                    if (state.repos.isEmpty()) {
                        InkEmpty("Nothing installed", "Add a repository first, then pick the sources you want from it.")
                    } else {
                        InkEmpty(
                            "Nothing installed",
                            "Open a repository and install the sources you want.",
                            action = "Browse ${state.repos.first().name}",
                            onAction = { nav.push(InkPage.Catalog(state.repos.first().url)) },
                        )
                    }
                }
            }
            items(state.installed, key = { it.id }) { source ->
                InkRow(
                    title = source.name,
                    subtitle =
                        listOfNotNull(source.language?.uppercase(), mediumWord(source.medium), "v${source.version}").joinToString(" · "),
                    onClick = { nav.push(InkPage.Source(source.id)) },
                    leading = { SourceIcon(source.icon, source.name) },
                    trailing = {
                        Row {
                            InkIconButton(
                                InkIcons.Settings,
                                "${source.name} settings",
                                { nav.push(InkPage.SourceSettings(source.id)) },
                                tint = Ink.colors.muted,
                            )
                            InkIconButton(
                                InkIcons.Close,
                                "Remove ${source.name}",
                                { vm.onEvent(SourcesHomeEvent.RemoveSource(source.id)) },
                                tint = Ink.colors.muted,
                            )
                        }
                    },
                )
            }
            // The content choices sit under the installed list, so the sources come first.
            item(key = "choices") { ContentChoices(settings.content, settings.sources.autoUpdateOnLaunch, settingsVm::onEvent) }
        }
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { vm.onEvent(SourcesHomeEvent.MessageShown(it)) }
    }
}

/** A repository's catalog: search, a medium filter and every source with its install state. */
@Composable
internal fun CatalogPage(
    repoUrl: String,
    nav: InkNavigator,
) {
    val vm = koinViewModel<RepoCatalogViewModel>(key = repoUrl, parameters = { parametersOf(repoUrl) })
    val state by vm.state.collectAsState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Row(Modifier.padding(start = 8.dp, top = 8.dp)) { InkIconButton(InkIcons.Back, "Back", { nav.back() }) }
                Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
                    InkKicker(if (state.totalListed > 0) "${state.totalListed} extensions" else "Catalog")
                    Spacer(Modifier.height(8.dp))
                    InkHeadline(state.repoName.ifEmpty { "Catalog" }, "")
                    Spacer(Modifier.height(16.dp))
                    InkSearchField(
                        state.query,
                        { vm.onEvent(RepoCatalogEvent.QueryChanged(it)) },
                        "Search extensions",
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                InkPillTabs(
                    MEDIUM_NAMES,
                    MEDIUMS.indexOf(state.mediumFilter),
                    { vm.onEvent(RepoCatalogEvent.MediumFilterChanged(MEDIUMS[it])) },
                )
                Spacer(Modifier.height(8.dp))
                // Grouped under language headings: English and Multi first, then the rest A to Z or by how many each has.
                InkPillTabs(
                    ORDER_NAMES,
                    ORDERS.indexOf(state.languageOrder),
                    { vm.onEvent(RepoCatalogEvent.LanguageOrderChanged(ORDERS[it])) },
                )
                Spacer(Modifier.height(12.dp))
            }
            when (state.phase) {
                CatalogPhase.Loading -> {
                    items(6, key = { "wait-$it" }) { CatalogRowSkeleton() }
                }

                CatalogPhase.Failed -> {
                    item {
                        InkEmpty(
                            "Could not read it",
                            state.error?.message?.takeIf { it.isNotBlank() }
                                ?: "The repository did not answer. Check the address and try again.",
                            modifier = Modifier.padding(top = 24.dp),
                            action = "Try again",
                            onAction = { vm.onEvent(RepoCatalogEvent.Refresh) },
                        )
                    }
                }

                CatalogPhase.Ready -> {
                    items(state.rows, key = { it.id }) { row ->
                        Column {
                            row.groupTitle?.let { title ->
                                InkKicker(
                                    "$title · ${row.groupCount}",
                                    Modifier.padding(start = InkSpace.Gutter, top = 18.dp, bottom = 6.dp),
                                )
                            }
                            CatalogRow(row) { vm.onEvent(RepoCatalogEvent.Install(row.id)) }
                        }
                    }
                }
            }
            if (state.hiddenRestricted > 0) {
                item {
                    BasicText(
                        if (state.hiddenRestricted == 1) {
                            "1 restricted extension is hidden by your content settings."
                        } else {
                            "${state.hiddenRestricted} restricted extensions are hidden by your content settings."
                        },
                        style = InkText.small(),
                        modifier = Modifier.padding(InkSpace.Gutter),
                    )
                }
            }
        }
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { vm.onEvent(RepoCatalogEvent.MessageShown(it)) }
    }
}

/** A catalog card's shape while the catalog is read. */
@Composable
private fun CatalogRowSkeleton() {
    val phase = rememberShimmer()
    InkCard(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 5.dp), padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).inkShimmer(phase))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier
                        .fillMaxWidth(0.45f)
                        .height(12.dp)
                        .clip(CircleShape)
                        .inkShimmer(phase),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.3f)
                        .height(10.dp)
                        .clip(CircleShape)
                        .inkShimmer(phase),
                )
            }
            Box(Modifier.size(width = 84.dp, height = 46.dp).clip(InkShapes.Pill).inkShimmer(phase))
        }
    }
}

@Composable
private fun CatalogRow(
    row: ListingRow,
    onInstall: () -> Unit,
) {
    InkCard(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 5.dp), padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SourceIcon(row.icon, row.name, 44)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(row.name, style = InkText.title(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(
                    listOfNotNull(row.language?.uppercase(), mediumWord(row.medium), "v${row.version}").joinToString(" · "),
                    style = InkText.small(),
                    maxLines = 1,
                )
                row.description?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                    BasicText(it, style = InkText.small(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(10.dp))
            when (row.status) {
                // A catalog lists hundreds, so Install is quiet and the seal is kept for an update.
                ListingInstallStatus.NotInstalled -> {
                    InkButton("Install", onInstall, kind = InkButtonKind.Ghost)
                }

                ListingInstallStatus.UpdateAvailable -> {
                    InkButton("Update", onInstall)
                }

                ListingInstallStatus.Installing -> {
                    InkButton("Installing", {}, kind = InkButtonKind.Ghost, enabled = false)
                }

                ListingInstallStatus.Installed -> {
                    InkButton(
                        "Installed",
                        {},
                        kind = InkButtonKind.Quiet,
                        icon = InkIcons.Check,
                        enabled = false,
                    )
                }
            }
        }
    }
}

private val ORDERS = listOf(LanguageOrder.Off, LanguageOrder.Alphabetical, LanguageOrder.ByCount)
private val ORDER_NAMES = listOf("All together", "By language", "Most first")

private val ACTIONS = listOf(ContentAction.Show, ContentAction.Blur, ContentAction.Hide)
private val ACTION_NAMES = listOf("Show", "Blur", "Hide")

/** What the reader sees: plain choices, none of them behind an account or an unlock. */
@Composable
private fun ContentChoices(
    content: ContentSection,
    autoUpdate: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(Modifier.padding(top = 28.dp, bottom = 12.dp)) {
        InkKicker("What you see", Modifier.padding(start = InkSpace.Gutter, bottom = 4.dp))
        InkRow(
            title = "Show restricted sources",
            subtitle = "Adult extensions in the catalog, Discover and Search",
            onClick = { onEvent(SettingsEvent.SetShowAdultSources(!content.showAdultSources)) },
            trailing = { InkSwitch(content.showAdultSources, { onEvent(SettingsEvent.SetShowAdultSources(it)) }) },
        )
        RatingChoice("Mature titles", "Suggestive covers and themes", content.matureAction) {
            onEvent(SettingsEvent.SetRatingAction(ContentRating.Mature, it))
        }
        RatingChoice("Restricted titles", "Explicit works", content.restrictedAction) {
            onEvent(SettingsEvent.SetRatingAction(ContentRating.Restricted, it))
        }
        RatingChoice("Unrated titles", "Titles a source gave no rating", content.unknownAction) {
            onEvent(SettingsEvent.SetRatingAction(ContentRating.Unknown, it))
        }
        InkRow(
            title = "Update extensions on launch",
            subtitle = "Fetch new versions from their repositories when Inkstone opens",
            onClick = { onEvent(SettingsEvent.SetAutoUpdateOnLaunch(!autoUpdate)) },
            trailing = { InkSwitch(autoUpdate, { onEvent(SettingsEvent.SetAutoUpdateOnLaunch(it)) }) },
        )
    }
}

@Composable
private fun RatingChoice(
    title: String,
    subtitle: String,
    action: ContentAction,
    onPick: (ContentAction) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(Modifier.padding(horizontal = InkSpace.Gutter), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = InkText.title())
                BasicText(subtitle, style = InkText.small())
            }
        }
        Spacer(Modifier.height(8.dp))
        InkPillTabs(ACTION_NAMES, ACTIONS.indexOf(action), { onPick(ACTIONS[it]) })
    }
}

/** The terms a repository is added under, ticked one by one. The add button wakes only when all are ticked. */
@Composable
private fun PendingRepoCard(
    pending: PendingRepoItem,
    onAdd: () -> Unit,
    onCancel: () -> Unit,
) {
    val ticked = remember(pending.url) { mutableStateListOf(*Array(pending.terms.size) { false }) }
    InkCard(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 8.dp)) {
        Column {
            InkKicker("Add this repository?")
            Spacer(Modifier.height(8.dp))
            BasicText(pending.name, style = InkText.heading(24), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(pending.url, style = InkText.small(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            pending.terms.forEachIndexed { i, term ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(InkShapes.Tile)
                        .inkClickable(role = Role.Checkbox, scale = 1f) { ticked[i] = !ticked[i] }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    TickBox(ticked[i])
                    Spacer(Modifier.width(12.dp))
                    BasicText(term, style = InkText.small().copy(color = Ink.colors.text), modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InkButton(RepoTerms.ADD_LABEL, onAdd, enabled = ticked.all { it })
                Spacer(Modifier.width(10.dp))
                InkButton("Cancel", onCancel, kind = InkButtonKind.Quiet)
            }
        }
    }
}

@Composable
private fun TickBox(on: Boolean) {
    val c = Ink.colors
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .size(22.dp)
            .clip(shape)
            .background(if (on) c.seal else c.tile)
            .border(1.dp, if (on) c.seal else c.hairline, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) InkIcon(InkIcons.Check, tint = c.onSeal, size = 16.dp)
    }
}

/** Shown while no repository is added: where extensions come from, without adding any. */
@Composable
private fun WhereToFind(onVisit: () -> Unit) {
    InkCard(Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 8.dp)) {
        Column {
            InkKicker("Where to find extensions")
            Spacer(Modifier.height(8.dp))
            BasicText("Repositories live on the web.", style = InkText.heading(24))
            Spacer(Modifier.height(8.dp))
            BasicText(
                "Open a repository's website and tap Add to Inkstone, or paste its address above. " +
                    "The Inkstone project keeps a list of community extensions at inkstone.web.app.",
                style = InkText.body(),
            )
            Spacer(Modifier.height(14.dp))
            InkButton("Visit inkstone.web.app", onVisit, kind = InkButtonKind.Ghost, icon = InkIcons.Globe)
        }
    }
}

/**
 * A repository's icon: the site's own touch icon (apple-touch-icon.png at its address, which most sites publish), over its
 * initials, which show while it loads and when the site has none.
 */
@Composable
private fun RepoIcon(
    url: String,
    name: String,
) {
    val m = Modifier.size(40.dp).clip(CircleShape)
    val icon = remember(url) { repoIconOf(url) }
    Box(m) {
        InkInitials(name, Modifier.fillMaxSize())
        if (icon != null) LocalInkstoneHost.current.Logo(icon, Modifier.fillMaxSize())
    }
}

internal fun repoIconOf(url: String): ImageRef? {
    val origin = Regex("^(https?://[^/?#]+)").find(url.trim())?.value ?: return null
    return ImageRef(url = "$origin/apple-touch-icon.png")
}
