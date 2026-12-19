package moe.boundless.kmp.reader.novel

import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.tracing.Tracer
import moe.boundless.feature.reader.ChapterDwell
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.reader.common.ChapterPullOverlay
import moe.boundless.kmp.reader.common.ChromeTone
import moe.boundless.kmp.reader.common.ReaderPalette
import moe.boundless.kmp.reader.common.ReaderTags
import moe.boundless.kmp.reader.common.readerTag
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.reader.MintMarkEditor
import moe.boundless.ui.app.reader.MintReaderWaiting
import moe.boundless.ui.app.reader.MintSelectionNote
import org.koin.mp.KoinPlatform

/**
 * The novel body (design 17.8): the text of a chapter laid out by the platform's text engine and paginated by the shared rules, as a
 * scrolling list of paragraphs or a pager of pages (ADR 0017). The views draw and scroll; the holder decides. The body sends what the
 * views measure (`NovelViewport`, `Tap`, `Selection`, `PullReleased`, `PagedOverscroll`, `TouchingPages`) and performs each command
 * once, answering with `CommandHandled`. The pull hint, the loading state and the note and mark editors are Compose over the views.
 *
 * [autoScroll] is what the holder says about auto scroll in a scrolling text (design 17.8 lists no such parameter for the novel body,
 * yet the renderer is the one that scrolls); it defaults to idle, so a caller that does not pass it only loses auto scroll.
 */
@Composable
internal fun NovelReaderBody(
    text: NovelText,
    settings: NovelReaderSettings,
    command: ReaderCommandRequest?,
    chromeVisible: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
    autoScroll: ReaderAutoScroll = ReaderAutoScroll(),
    chapter: ReaderChapter? = null,
    dwell: ChapterDwell? = null,
    frozen: Boolean = false,
    rootHolder: Array<View?>? = null,
    reading: ReadingRange? = null,
    resume: ReaderLanding? = null,
) {
    val context = LocalContext.current
    val deps =
        remember {
            val koin = KoinPlatform.getKoin()
            NovelDeps(device = koin.get<ReaderDevice>(), dispatchers = koin.get<DispatcherProvider>(), tracer = koin.get<Tracer>())
        }
    val navigation by rememberNavigation()
    val scrollReveal by rememberScrollReveal()
    val dark = isSystemInDarkTheme()
    val latestEvent by rememberUpdatedState(onEvent)
    val latestFrozen by rememberUpdatedState(frozen)
    val ui = remember { NovelUiState() }
    // While the next chapter loads the page stays as it is, so a frozen renderer sends nothing: the old page has no say any more.
    val renderer = remember(deps) { NovelRenderer(context, deps, ui) { event -> if (!latestFrozen) latestEvent(event) } }
    // The screen takes a picture of the page from this view when the chapter changes, before the new text is laid out.
    rootHolder?.set(0, renderer.root)
    DisposableEffect(renderer) { onDispose { renderer.release() } }
    val page = settings.effectiveBackground(dark)
    val ink = Color(page.foreground)
    Box(modifier.fillMaxSize().readerTag(ReaderTags.NOVEL)) {
        AndroidView(
            factory = { renderer.root },
            update = {
                renderer.update(
                    NovelInput(text, settings, command, autoScroll, chromeVisible, navigation, dark, scrollReveal, reading, resume),
                )
            },
            modifier = Modifier.fillMaxSize().readerTag(ReaderTags.NOVEL_VIEWPORT),
        )
        val tone = ReaderPalette.toneOver(page.background)
        PullHint(ui, text, tone = tone)
        NovelBreakCard(
            chapter = chapter,
            navigation = navigation,
            dwell = dwell,
            colors = ReaderPalette.colors(tone),
            reveal = { if (settings.readingMode.isPaged) 0f else ui.reveal },
            roomTop = { if (settings.readingMode.isPaged) null else ui.roomTop },
            pulling = { ui.pull != null },
            onEvent = { event -> latestEvent(event) },
            modifier = Modifier.readerTag(NovelTags.BREAK),
        )
        if (ui.loading) {
            MintHost {
                MintReaderWaiting(
                    eyebrow = stringResource(R.string.reader_chrome_loading),
                    name = text.title.takeIf { it.isNotBlank() },
                    ink = ink,
                    modifier = Modifier.align(Alignment.Center).readerTag(NovelTags.LOADING),
                )
            }
        }
        EditorHost(ui, text, renderer, onEvent = { event -> latestEvent(event) })
        if (frozen) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                },
            )
        }
    }
}

// The navigation the novel shares with the comic: the comic settings own it, so it is read from the preferences.
@Composable
private fun rememberNavigation(): State<ChapterNavigationSettings> {
    val preferences = remember { KoinPlatform.getKoin().get<ReaderPreferences>() }
    val flow = remember(preferences) { preferences.settings.map { it.comics.chapterNavigation }.distinctUntilChanged() }
    return flow.collectAsState(initial = ChapterNavigationSettings())
}

// Show Controls on Scroll Up is a comic setting that General writes for both readers.
@Composable
private fun rememberScrollReveal(): State<Boolean> {
    val preferences = remember { KoinPlatform.getKoin().get<ReaderPreferences>() }
    val flow = remember(preferences) { preferences.settings.map { it.comics.showControlsOnScrollUp }.distinctUntilChanged() }
    return flow.collectAsState(initial = false)
}

// The pill is drawn from state the renderer writes while the finger moves, and only this function reads it.
@Composable
private fun PullHint(
    ui: NovelUiState,
    text: NovelText,
    tone: ChromeTone,
) {
    val pull = ui.pull
    ChapterPullOverlay(
        state = pull,
        vertical = ui.pullVertical,
        reverse = ui.pullReverse,
        chapterLabel = ui.pullLabel ?: pull?.let { if (it.direction == PullDirection.Next) text.nextLabel else text.previousLabel },
        colors = ReaderPalette.colors(tone),
    )
}

// The note editor of the selection menu and the mark editor of a tap on a mark.
@Composable
private fun EditorHost(
    ui: NovelUiState,
    text: NovelText,
    renderer: NovelRenderer,
    onEvent: (ReaderEvent) -> Unit,
) {
    val quote = ui.noteQuote
    if (quote != null) {
        MintHost { MintSelectionNote(quote, renderer::noteSaved, renderer::noteCancelled, animate = !rememberReduceMotion()) }
    }
    val editing = ui.editMarkId
    if (editing != null) {
        MintHost {
            MintMarkEditor(
                mark = text.marks.firstOrNull { it.id == editing },
                onEvent = onEvent,
                onClose = { ui.editMarkId = null },
                animate = !rememberReduceMotion(),
            )
        }
    }
}
