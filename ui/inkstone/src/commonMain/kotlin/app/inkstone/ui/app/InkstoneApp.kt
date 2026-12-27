package app.inkstone.ui.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.pages.CatalogPage
import app.inkstone.ui.app.pages.DiscoverPage
import app.inkstone.ui.app.pages.ExtensionsPage
import app.inkstone.ui.app.pages.HistoryPage
import app.inkstone.ui.app.pages.LibraryPage
import app.inkstone.ui.app.pages.LocalBrowseSource
import app.inkstone.ui.app.pages.SearchPage
import app.inkstone.ui.app.pages.SeriesPage
import app.inkstone.ui.app.pages.SourcePage
import app.inkstone.ui.app.pages.YouPage
import app.inkstone.ui.app.update.UpdateReadyCard
import app.inkstone.ui.app.watch.WatchScreen
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMark
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.InkTheme
import app.inkstone.ui.ink.inkClickable
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppForeground
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.state.InstalledSourceRepository
import org.koin.compose.koinInject

/** The Inkstone app: its own theme, shell and pages over the shared engine. [host] gives the platform pieces. */
@Composable
public fun InkstoneApp(
    host: InkstoneHost,
    dark: Boolean,
) {
    val nav = remember { InkNavigator() }
    // Where the faces sit on covers seen before, kept on the device so they open framed.
    val files = koinInject<moe.boundless.core.preferences.AppFiles>()
    remember(files) {
        app.inkstone.ui.ink.face.InkFaces.keepIn(
            object : app.inkstone.ui.ink.face.FaceSpotStore {
                override fun load() = files.read(FACE_SPOTS)

                override fun save(bytes: ByteArray) = files.write(FACE_SPOTS, bytes)
            },
        )
    }
    // The saved mode wins; System follows [dark], which the platform reads from the device.
    val appearance =
        org.koin.compose.viewmodel
            .koinViewModel<moe.boundless.feature.settings.appearance.AppearanceViewModel>()
    val mode by appearance.state.collectAsState()
    val chosen = mode.settings.mode
    val isDark =
        when (chosen) {
            moe.boundless.core.model.design.AppearanceMode.System -> dark
            moe.boundless.core.model.design.AppearanceMode.Light -> false
            else -> true
        }
    InkTheme(isDark, black = chosen == moe.boundless.core.model.design.AppearanceMode.Amoled) {
        CompositionLocalProvider(LocalInkstoneHost provides host) {
            host.BackHandler(enabled = nav.top != null || nav.tab != InkTab.Library) { nav.back() }
            LinkInbox(nav)
            Box(Modifier.fillMaxSize().background(Ink.colors.paper)) {
                val top = nav.top
                if (top is InkPage.Reader) {
                    OpenChapter(top.chapter, host, onSettings = { nav.push(InkPage.Settings(it.inkSection())) }) { nav.back() }
                } else {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        if (maxWidth >= 840.dp) WideShell(nav) else PhoneShell(nav)
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneShell(nav: InkNavigator) {
    Column(Modifier.fillMaxSize()) {
        // Each page keeps clear of the status bar itself, so a title page can run its cover up under the notch.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Body(nav)
            // Over the tabs only, never over a pushed page.
            if (nav.top == null) UpdateCard(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp))
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = nav.top == null,
            enter = expandVertically(tween(InkMotion.MEDIUM, easing = InkMotion.Standard)) + fadeIn(tween(InkMotion.MEDIUM)),
            exit = shrinkVertically(tween(InkMotion.MEDIUM, easing = InkMotion.Standard)) + fadeOut(tween(InkMotion.SHORT)),
        ) { TabBar(nav) }
    }
}

@Composable
private fun WideShell(nav: InkNavigator) {
    Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Sidebar(nav)
        Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.colors.hairline))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            CompositionLocalProvider(LocalWide provides true) { Body(nav) }
            UpdateCard(Modifier.align(Alignment.BottomEnd).padding(24.dp))
        }
    }
}

/** True beside the sidebar, where every tab is already one click away, so pages leave out their own shortcuts to them. */
internal val LocalWide = staticCompositionLocalOf { false }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Body(nav: InkNavigator) {
    val key: Any = nav.top ?: nav.tab
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The shared layout lets a title's cover fly from its card to its page and back.
    SharedTransitionLayout { CompositionLocalProvider(LocalSharedCovers provides this) { PageSwitch(nav, key, density) } }
}

@Composable
private fun PageSwitch(
    nav: InkNavigator,
    key: Any,
    density: androidx.compose.ui.unit.Density,
) {
    AnimatedContent(
        key,
        transitionSpec = {
            // A shared axis: the old page drifts a little and is gone before the new one drifts in, so the two never show at once.
            val drift = tween<IntOffset>(InkMotion.LONG, easing = InkMotion.Standard)
            val gone = tween<Float>(110, easing = InkMotion.Exit)
            val arrive = tween<Float>(250, delayMillis = 90, easing = InkMotion.Standard)
            val step = with(density) { 36.dp.roundToPx() }
            when (nav.move) {
                InkMove.Push -> {
                    (slideInHorizontally(drift) { step } + fadeIn(arrive)) togetherWith
                        (slideOutHorizontally(drift) { -step } + fadeOut(gone))
                }

                InkMove.Pop -> {
                    (slideInHorizontally(drift) { -step } + fadeIn(arrive)) togetherWith
                        (slideOutHorizontally(drift) { step } + fadeOut(gone))
                }

                // A tab rises into place: a short lift, a fade and the faintest grow.
                InkMove.Tab -> {
                    (
                        slideInVertically(tween(InkMotion.LONG, easing = InkMotion.Enter)) { step / 2 } + fadeIn(arrive) +
                            scaleIn(tween(InkMotion.LONG, easing = InkMotion.Enter), initialScale = 0.985f)
                    ) togetherWith fadeOut(gone)
                }
            }.using(SizeTransform(clip = false))
        },
        label = "page",
    ) { shown ->
        val clear = if (shown is InkPage.Series) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars)
        CompositionLocalProvider(LocalPageScope provides this) {
            Box(Modifier.fillMaxSize().background(Ink.colors.paper).then(clear)) { Page(shown, nav) }
        }
    }
}

@Composable
private fun Page(
    shown: Any,
    nav: InkNavigator,
) {
    run {
        when (shown) {
            InkTab.Library -> {
                LibraryPage(nav)
            }

            InkTab.Discover -> {
                DiscoverPage(nav)
            }

            InkTab.Search -> {
                SearchPage(nav)
            }

            InkTab.Extensions -> {
                ExtensionsPage(nav)
            }

            InkTab.You -> {
                YouPage(nav)
            }

            InkTab.Updates -> {
                app.inkstone.ui.app.pages
                    .UpdatesPage(nav)
            }

            InkTab.Upcoming -> {
                app.inkstone.ui.app.pages
                    .UpcomingPage(nav)
            }

            InkTab.History -> {
                HistoryPage(nav, asTab = true)
            }

            is InkPage.Source -> {
                CompositionLocalProvider(
                    LocalBrowseSource provides shown.sourceId,
                ) { SourcePage(shown.sourceId, nav, shown.genre, shown.person) }
            }

            is InkPage.SourceSettings -> {
                app.inkstone.ui.app.pages
                    .SourceSettingsPage(shown.sourceId, nav)
            }

            is InkPage.Series -> {
                SeriesPage(shown.series, nav)
            }

            is InkPage.Catalog -> {
                CatalogPage(shown.repoUrl, nav)
            }

            is InkPage.History -> {
                HistoryPage(nav)
            }

            is InkPage.Settings -> {
                app.inkstone.ui.app.settings
                    .SettingsPage(shown.section, nav)
            }

            is InkPage.Legal -> {
                app.inkstone.ui.app.pages
                    .LegalPage(shown.doc, nav)
            }

            else -> {}
        }
    }
}

/** The phone tab bar: a hairline on top, each tab an icon over its name, the current one in the seal with a seal dot above. */
@Composable
private fun TabBar(nav: InkNavigator) {
    val c = Ink.colors
    Column(Modifier.fillMaxWidth().background(c.paper).windowInsetsPadding(WindowInsets.navigationBars)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(Modifier.fillMaxWidth().height(64.dp)) {
            InkTab.entries.filter { it.onPhoneBar }.forEach { tab ->
                val on = nav.tab == tab
                val tint by animateColorAsState(if (on) c.seal else c.muted, InkMotion.standard(), label = "tabTint")
                val words by animateColorAsState(if (on) c.ink else c.muted, InkMotion.standard(), label = "tabWords")
                val dot by animateDpAsState(if (on) 4.dp else 0.dp, InkMotion.press(), label = "tabDot")
                val lift by animateDpAsState(if (on) (-1).dp else 0.dp, InkMotion.press(), label = "tabLift")
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .inkClickable(role = Role.Tab, scale = 0.9f) { nav.select(tab) }
                        .semantics { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(4.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(dot).clip(CircleShape).background(c.seal))
                    }
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.offset(y = lift)) { InkIcon(tab.icon, tint = tint, size = 22.dp) }
                    Spacer(Modifier.height(3.dp))
                    BasicText(tab.label, style = InkText.small().copy(color = words, fontSize = InkText.kicker().fontSize))
                }
            }
        }
    }
}

/**
 * The desktop and tablet sidebar, after the website's: the mark, a card for the user's sources, groups on a hairline rail with
 * icon tiles and a seal marker, and a quiet footer of links.
 */
@Composable
private fun Sidebar(nav: InkNavigator) {
    val host = LocalInkstoneHost.current
    val installed by koinInject<InstalledSourceRepository>().installed.collectAsState(emptyList())
    // A short window scrolls the sidebar rather than cutting its foot off; a tall one keeps the footer at the bottom.
    BoxWithConstraints(Modifier.width(256.dp).fillMaxHeight()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp)) {
                    InkMark(size = 26.dp)
                    Spacer(Modifier.width(10.dp))
                    BasicText("Inkstone", style = InkText.heading(26))
                }
                Spacer(Modifier.height(22.dp))
                TopCard(nav, installed.size)
                Spacer(Modifier.height(22.dp))
                SideGroup("Read", listOf(InkTab.Library, InkTab.Discover, InkTab.Search), nav, installed.size)
                Spacer(Modifier.height(14.dp))
                SideGroup("Follow", listOf(InkTab.Updates, InkTab.Upcoming, InkTab.History), nav, installed.size)
                Spacer(Modifier.height(14.dp))
                SideGroup("Yours", listOf(InkTab.Extensions, InkTab.You), nav, installed.size)
                Spacer(Modifier.height(20.dp))
            }
            Column {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.colors.hairline))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SideLink("Website") { host.openUrl(InkLinks.WEBSITE) }
                    SideLink("Source") { host.openUrl(InkLinks.SOURCE_CODE) }
                    SideLink("Legal") { nav.push(InkPage.Legal(InkLegal.entries.first())) }
                }
                Spacer(Modifier.height(4.dp))
                BasicText("OPEN SOURCE · GPL-3.0", style = InkText.kicker(), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/**
 * The card at the top follows what is going on: the title read last, to pick it up again; with nothing read yet, the next step
 * (adding a repository, or finding something in Discover). A seal glow sits in its far corner.
 */
@Composable
private fun TopCard(
    nav: InkNavigator,
    installed: Int,
) {
    val c = Ink.colors
    val history = koinInject<ReadingHistory>()
    // The sidebar is always on screen, so an adult title read last is never named here.
    val last by remember(history) {
        history.records.map { rows -> rows.firstOrNull { it.contentRating != ContentRating.Restricted } }
    }.collectAsState(null)
    val shown = last
    val host = LocalInkstoneHost.current
    Box(
        Modifier
            .fillMaxWidth()
            .clip(InkShapes.Card)
            .background(c.tile)
            .inkClickable(role = Role.Button, scale = 0.98f) {
                when {
                    shown != null -> nav.push(InkPage.Series(shown.series))
                    installed == 0 -> nav.select(InkTab.Extensions)
                    else -> nav.select(InkTab.Discover)
                }
            },
    ) {
        val cover = shown?.coverUrl?.let { ImageRef(it, sourceId = shown.series.sourceId) }
        if (cover != null) {
            // The title's own cover fills the card, cropped on the faces, under a shade that keeps the words readable.
            host.FaceCover(cover, false, Modifier.matchParentSize(), showWhole = false)
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        // Enough paper at the top that the kicker reads over a busy cover.
                        0f to c.paper.copy(alpha = 0.7f),
                        0.4f to c.paper.copy(alpha = 0.56f),
                        0.75f to c.paper.copy(alpha = 0.82f),
                        1f to c.paper.copy(alpha = 0.92f),
                    ),
                ),
            )
        } else {
            Box(
                Modifier.matchParentSize().background(
                    Brush.radialGradient(
                        listOf(c.seal.copy(alpha = 0.22f), c.seal.copy(alpha = 0f)),
                        center = Offset(Float.POSITIVE_INFINITY, 0f),
                        radius = 420f,
                    ),
                ),
            )
        }
        Box(Modifier.matchParentSize().border(1.dp, c.hairline, InkShapes.Card))
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            if (shown != null) {
                InkKicker("Pick up again", color = if (cover != null) c.ink else c.muted)
                Spacer(Modifier.height(if (cover != null) 34.dp else 6.dp))
                BasicText(shown.title, style = InkText.title(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                BasicText(shown.chapterLabel, style = InkText.small().copy(color = c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(InkShapes.Pill)
                        .background(c.hairline),
                ) {
                    Box(Modifier.fillMaxWidth(shown.progressFraction.toFloat().coerceIn(0.04f, 1f)).fillMaxHeight().background(c.seal))
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkIcon(if (installed == 0) InkIcons.Plus else InkIcons.Discover, tint = c.seal, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    BasicText(if (installed == 0) "Add a repository" else "Find something to read", style = InkText.title())
                }
            }
        }
    }
}

/** A group: a mono label, then its tabs on a hairline rail. */
@Composable
private fun SideGroup(
    title: String,
    tabs: List<InkTab>,
    nav: InkNavigator,
    installed: Int,
) {
    InkKicker(title, Modifier.padding(start = 4.dp, bottom = 6.dp))
    val rail = Ink.colors.hairline
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp)
            .drawBehind { drawLine(rail, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 1.dp.toPx()) },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        tabs.forEach { tab -> SideItem(tab, nav, count = if (tab == InkTab.Extensions && installed > 0) installed else null) }
    }
}

private val SideItemShape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)

/**
 * One tab on the rail. The current one gets a seal mark on the rail, a wash that fades to the right and a seal icon tile;
 * the tile tilts a little under the pointer.
 */
@Composable
private fun SideItem(
    tab: InkTab,
    nav: InkNavigator,
    count: Int?,
) {
    val c = Ink.colors
    val on = nav.tab == tab
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val mark by animateFloatAsState(if (on) 1f else 0f, InkMotion.standard(), label = "sideMark")
    val tilt by animateFloatAsState(if (hovered && !on) -6f else 0f, InkMotion.standard(), label = "sideTilt")
    val wash by animateColorAsState(if (hovered && !on) c.wash else c.wash.copy(alpha = 0f), InkMotion.standard(), label = "sideWash")
    val seal = c.seal
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .drawBehind {
                val h = (size.height - 16.dp.toPx()) * mark
                if (h > 0f) {
                    drawLine(
                        seal,
                        Offset(0f, (size.height - h) / 2f),
                        Offset(0f, (size.height + h) / 2f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }.padding(start = 1.dp)
            .clip(SideItemShape)
            .background(wash)
            .background(Brush.horizontalGradient(listOf(seal.copy(alpha = 0.12f * mark), seal.copy(alpha = 0f))))
            .hoverable(source)
            .clickable(source, LocalIndication.current, role = Role.Tab) { nav.select(tab) }
            .semantics { selected = on }
            .padding(start = 11.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .graphicsLayer { rotationZ = tilt }
                .clip(RoundedCornerShape(8.dp))
                .background(if (on) seal.copy(alpha = 0.10f) else c.wash)
                .border(1.dp, if (on) seal.copy(alpha = 0.45f) else c.hairline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            InkIcon(
                tab.icon,
                tint =
                    if (on) {
                        seal
                    } else if (hovered) {
                        c.ink
                    } else {
                        c.muted
                    },
                size = 16.dp,
            )
        }
        Spacer(Modifier.width(12.dp))
        BasicText(
            tab.label,
            style =
                InkText.title().copy(
                    color =
                        if (on ||
                            hovered
                        ) {
                            c.ink
                        } else {
                            c.text
                        },
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                ),
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            BasicText(
                count.toString(),
                style = InkText.small().copy(color = if (on) seal else c.text, fontWeight = FontWeight.SemiBold),
                modifier =
                    Modifier
                        .clip(InkShapes.Pill)
                        .background(c.wash)
                        .border(1.dp, if (on) seal.copy(alpha = 0.35f) else c.hairline, InkShapes.Pill)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** A quiet word link in the footer, inked under the pointer, as on the website's footer. */
@Composable
private fun SideLink(
    label: String,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val words by animateColorAsState(if (hovered) c.ink else c.text, InkMotion.standard(InkMotion.SHORT), label = "sideLink")
    BasicText(
        label,
        Modifier
            .clip(InkShapes.Pill)
            .hoverable(source)
            .clickable(source, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        style = InkText.small().copy(color = words),
    )
}

/** The card that says an update of Inkstone is ready, where the platform updates the app itself. */
@Composable
private fun UpdateCard(modifier: Modifier) {
    val host = LocalInkstoneHost.current
    val updates = remember(host) { host.appUpdates() } ?: return
    UpdateReadyCard(updates, modifier)
}

/**
 * A chapter opens in the reader, and an episode of a video source in the player, wherever it was opened from (the title's page,
 * History, Continue in the Library). The source's kind is read once; nothing is drawn for the moment that takes.
 */
@Composable
private fun OpenChapter(
    chapter: ChapterRef,
    host: InkstoneHost,
    onSettings: (moe.boundless.feature.reader.settings.ReadingSettingsKind) -> Unit,
    onClose: () -> Unit,
) {
    val installed = koinInject<InstalledSourceRepository>()
    // The catalogue's background crawl loads source after source, so it waits until the reader or the player closes.
    val app = koinInject<AppForeground>()
    DisposableEffect(app) {
        app.absorbed()
        onDispose { app.released() }
    }
    val medium by produceState<SourceMedium?>(null, chapter.series.sourceId) {
        value = installed.get(chapter.series.sourceId)?.medium ?: SourceMedium.Comics
    }
    when (medium) {
        null -> Box(Modifier.fillMaxSize().background(Ink.colors.paper))
        SourceMedium.Video -> WatchScreen(chapter, onClose)
        else -> host.Reader(chapter, onClose, onSettings)
    }
}

/** The Settings page that holds the reader's settings of [this] kind. */
private fun moe.boundless.feature.reader.settings.ReadingSettingsKind.inkSection(): InkSettings =
    when (this) {
        moe.boundless.feature.reader.settings.ReadingSettingsKind.Comics -> InkSettings.Comics
        moe.boundless.feature.reader.settings.ReadingSettingsKind.Novels -> InkSettings.Novels
        moe.boundless.feature.reader.settings.ReadingSettingsKind.General -> InkSettings.General
    }

private const val FACE_SPOTS = "face_spots.bin"
