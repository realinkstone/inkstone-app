package app.inkstone.ui.app.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkPageHead
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import kotlinx.coroutines.delay
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesDestination
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesViewModel
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Saved titles that gained chapters, newest first, by day. Check now looks again. */
@Composable
internal fun UpdatesPage(nav: InkNavigator) {
    val vm = koinViewModel<UpdatesViewModel>()
    val state by vm.state.collectAsState()
    DisposableEffect(vm) {
        vm.onEvent(UpdatesEvent.ScreenStarted)
        onDispose { vm.onEvent(UpdatesEvent.ScreenStopped) }
    }
    NavEffect(state.navRequest, { vm.onEvent(UpdatesEvent.NavHandled(it)) }) { d ->
        when (d) {
            is UpdatesDestination.OpenSeries -> nav.push(InkPage.Series(d.series))
        }
    }
    val shimmer = rememberShimmer()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                InkPageHead(
                    kicker = updatesKicker(state.total, state.isChecking, state.lastCheckedAtEpochMillis),
                    lead = "What's",
                    seal = "new.",
                    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
                ) {
                    if (state.total > 0) {
                        InkButton("Clear", { vm.onEvent(UpdatesEvent.ClearFeed(alsoBadges = false)) }, kind = InkButtonKind.Ghost)
                    }
                    InkIconButton(InkIcons.Refresh, "Check for new chapters", { vm.onEvent(UpdatesEvent.CheckNow) })
                }
            }
            state.undo?.let { undo ->
                item(key = "undo") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText("The list was cleared.", style = InkText.small(), modifier = Modifier.weight(1f))
                        InkButton("Undo", { vm.onEvent(UpdatesEvent.UndoClear(undo.id)) }, kind = InkButtonKind.Ghost)
                    }
                }
            }
            if (!state.isLoaded) {
                item { Spacer(Modifier.height(12.dp)) }
                items(5, key = { "wait-$it" }) { ListRowSkeleton(shimmer) }
            }
            if (state.isLoaded && state.groups.isEmpty()) {
                item {
                    InkEmpty(
                        "Nothing new yet",
                        "When a saved title gets new chapters it shows up here. Inkstone checks by itself, or look now.",
                        Modifier.padding(top = 32.dp),
                        action = if (state.isChecking) null else "Check now",
                        onAction = { vm.onEvent(UpdatesEvent.CheckNow) },
                    )
                }
            }
            state.groups.forEach { group ->
                group.day?.let { day ->
                    item(
                        key = "day-$day",
                    ) { InkKicker(dayName(day), Modifier.padding(start = InkSpace.Gutter, top = 18.dp, bottom = 4.dp)) }
                }
                items(group.rows, key = { "row-${it.key}" }) { row ->
                    UpdateRow(row) { vm.onEvent(UpdatesEvent.OpenTitle(row.series)) }
                }
            }
        }
        PageNote(state.message, Modifier.align(Alignment.BottomCenter)) { vm.onEvent(UpdatesEvent.MessageShown(it)) }
    }
}

@Composable
private fun UpdateRow(
    row: LibraryRow,
    onOpen: () -> Unit,
) {
    val fresh = row.newChapterCount
    InkRow(
        title = row.title,
        subtitle =
            buildString {
                append(if (fresh == 1) "1 new chapter" else "$fresh new chapters")
                append(" · ")
                append(row.sourceLabel)
            },
        onClick = onOpen,
        leading = { RowCover(row.coverUrl, row.series.sourceId, row.coverHeaders, row.contentRating == ContentRating.Restricted) },
        trailing = { if (fresh > 0) NewDot() },
    )
}

/** A small cover for a list row, with a hairline. */
@Composable
internal fun RowCover(
    url: String?,
    sourceId: String,
    headers: Map<String, String>?,
    blurred: Boolean,
) {
    InkImage(
        url?.let { ImageRef(it, sourceId, headers) },
        Modifier.size(44.dp, 64.dp).clip(InkShapes.Tile).border(1.dp, Ink.colors.hairline, InkShapes.Tile),
        blurred,
    )
}

@Composable
private fun NewDot() {
    Box(
        Modifier
            .padding(end = 8.dp)
            .size(8.dp)
            .clip(CircleShape)
            .background(Ink.colors.seal),
    )
}

/** A message from the page at its foot, in a pill, gone after a few seconds. */
@Composable
internal fun PageNote(
    message: UserMessage?,
    modifier: Modifier = Modifier,
    onShown: (Long) -> Unit,
) {
    LaunchedEffect(message?.id) {
        val m = message ?: return@LaunchedEffect
        delay(NOTE_MILLIS)
        onShown(m.id)
    }
    // The last message stays drawn while the pill fades, so it does not shrink to a dot on the way out.
    var last by remember { mutableStateOf(message) }
    if (message != null) last = message
    AnimatedVisibility(message != null, modifier.padding(20.dp), enter = fadeIn(), exit = fadeOut()) {
        val c = Ink.colors
        Row(
            Modifier
                .clip(InkShapes.Pill)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Pill)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (last?.isError == true) c.danger else c.seal))
            Spacer(Modifier.width(10.dp))
            BasicText(last?.text.orEmpty(), style = InkText.small().copy(color = c.ink))
        }
    }
}

private const val NOTE_MILLIS = 4_000L

/** A removal that can be taken back: the note at the foot with Undo beside it, gone after a while if it is not taken. */
@Composable
internal fun UndoNote(
    id: Long?,
    text: String,
    onUndo: (Long) -> Unit,
    onGone: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(id) {
        val shown = id ?: return@LaunchedEffect
        delay(UNDO_MILLIS)
        onGone(shown)
    }
    var words by remember { mutableStateOf(text) }
    if (id != null) words = text
    AnimatedVisibility(id != null, modifier.padding(20.dp), enter = fadeIn(), exit = fadeOut()) {
        val c = Ink.colors
        Row(
            Modifier
                .clip(InkShapes.Pill)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Pill)
                .padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(words, style = InkText.small().copy(color = c.ink))
            Spacer(Modifier.width(6.dp))
            BasicText(
                "Undo",
                Modifier
                    .clip(InkShapes.Pill)
                    .clickable(role = Role.Button) { id?.let(onUndo) }
                    .padding(horizontal = 12.dp, vertical = 13.dp),
                style = InkText.small().copy(color = c.seal, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

private const val UNDO_MILLIS = 6_000L

private fun dayName(day: UpdatesDay): String =
    when (day) {
        UpdatesDay.Today -> "Today"
        UpdatesDay.Yesterday -> "Yesterday"
        UpdatesDay.ThisWeek -> "This week"
        UpdatesDay.Earlier -> "Earlier"
    }

@OptIn(ExperimentalTime::class)
private fun updatesKicker(
    total: Int,
    checking: Boolean,
    lastChecked: Long?,
): String {
    val count = if (total == 1) "1 title" else "$total titles"
    val check =
        when {
            checking -> "checking now"
            lastChecked == null -> "not checked yet"
            else -> "checked " + ago(Clock.System.now().toEpochMilliseconds() - lastChecked)
        }
    return "$count · $check"
}

private fun ago(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 60 * 24 -> "${minutes / 60} h ago"
        else -> "${minutes / (60 * 24)} d ago"
    }
}
