package app.inkstone.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.inkstone.ios.reader.ArrivalCard
import app.inkstone.ios.reader.ComicPaged
import app.inkstone.ios.reader.ComicStrip
import app.inkstone.ios.reader.IncognitoQuestion
import app.inkstone.ios.reader.LocalNotice
import app.inkstone.ios.reader.NovelReader
import app.inkstone.ios.reader.PageDimmer
import app.inkstone.ios.reader.ReaderMessageHost
import app.inkstone.ios.reader.ReaderSheetHost
import app.inkstone.ios.reader.ReaderStateScreen
import app.inkstone.ios.reader.ReaderToastHost
import app.inkstone.ios.reader.ReaderWindowEffect
import app.inkstone.ios.reader.TranslationPromptCard
import app.inkstone.ios.reader.pageColorsOf
import app.inkstone.ios.reader.pageFilterOf
import app.inkstone.ui.app.reader.InkReaderChrome
import app.inkstone.ui.ink.Ink
import kotlinx.coroutines.delay
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.ReaderViewModel
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.NovelSelection
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.translation.TranslationPrompt
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The iPhone reader: the engine's reader state, the pages drawn here in Compose and Inkstone's own controls over them. Comics read as a
 * long strip or as pages (left to right, right to left, top to bottom, two at a time where there is room); novels scroll or turn. The
 * holder decides what a tap, a pull or a key does; this view draws, measures and reports.
 */
@Composable
internal fun IosReader(
    chapter: ChapterRef,
    onClose: () -> Unit,
    onSettings: (ReadingSettingsKind) -> Unit,
) {
    val vm =
        koinViewModel<ReaderViewModel>(
            key = "reader:${chapter.series.sourceId}:${chapter.series.mangaId}:${chapter.chapterId}",
            parameters = { parametersOf(chapter) },
        )
    val state by vm.state.collectAsState()
    val send = vm::onEvent
    val device = koinInject<ReaderDevice>()

    DisposableEffect(vm) {
        send(ReaderEvent.ScreenStarted)
        onDispose { send(ReaderEvent.ScreenStopped) }
    }
    LaunchedEffect(state.navRequest) {
        val request = state.navRequest ?: return@LaunchedEffect
        send(ReaderEvent.NavHandled(request.id))
        when (val destination = request.destination) {
            ReaderDestination.Close -> {
                onClose()
            }

            is ReaderDestination.ReadingSettings -> {
                onSettings(destination.kind)
            }

            // The text replacement rules live with the novel reading settings.
            ReaderDestination.TextReplace -> {
                onSettings(ReadingSettingsKind.Novels)
            }

            is ReaderDestination.OpenSeries -> {
                onClose()
            }

            is ReaderDestination.OpenComments -> {}
        }
    }
    ReaderWindowEffect(WindowPlan.of(state, device))

    // While a sheet or a question is in front the controls stay up.
    val front = state.sheet != null || state.incognitoAsk != null || state.translation.prompt is TranslationPrompt.Download
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(front) {
        if (front != held) {
            held = front
            send(ReaderEvent.HoldChrome(front))
        }
    }

    var notice by remember { mutableStateOf<String?>(null) }
    var flash by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(state.command?.id) {
        if (state.command?.command != ReaderCommand.Flash) return@LaunchedEffect
        val novel = state.kind == ReaderKind.Novel
        flash = Color(if (novel) state.novelSettings.flashColor.argb else state.comicSettings.flashColor.argb)
        delay((if (novel) state.novelSettings.flashDurationMs else state.comicSettings.flashDurationMs).toLong())
        flash = null
    }

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val (pageColor, pageInk) = pageColorsOf(state.comicSettings, Ink.colors.paper, Ink.colors.ink)
    Box(
        Modifier
            .fillMaxSize()
            .background(if (state.body is ReaderBody.Comic) pageColor else Ink.colors.paper),
    ) {
        val body = state.body
        when {
            state.phase == ReaderPhase.Ready && body is ReaderBody.Comic -> ComicBody(state, body, pageColor, pageInk, device, insets, send)
            state.phase == ReaderPhase.Ready && body is ReaderBody.Novel -> NovelBody(state, body, device, insets, send)
            else -> ReaderStateScreen(state, insets, send)
        }
        flash?.let { Box(Modifier.fillMaxSize().background(it)) }
        InkReaderChrome(state = state, onEvent = send, contentPadding = insets)
        val chromeUp = state.chrome.visible
        ReaderToastHost(state.toast, chromeUp, insets) { send(ReaderEvent.ToastShown(it)) }
        ReaderMessageHost(state.message, chromeUp, insets) { send(ReaderEvent.MessageShown(it)) }
        ArrivalCard(state.arrival, chromeUp, insets) { send(ReaderEvent.ArrivalShown(it)) }
        ReaderSheetHost(state, insets, send) { notice = it }
        state.translation.prompt?.let { TranslationPromptCard(it, insets, send) }
        state.incognitoAsk?.let { ask -> IncognitoQuestion(ask.safetyLabel, insets) { send(ReaderEvent.AnswerIncognitoAsk(it)) } }
        LocalNotice(notice, insets) { notice = null }
    }
}

@Composable
private fun ComicBody(
    state: ReaderUiState,
    body: ReaderBody.Comic,
    pageColor: Color,
    pageInk: Color,
    device: ReaderDevice,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val settings = state.comicSettings
    val strip = settings.readingMode.isLongStrip
    val filter = remember(settings) { pageFilterOf(settings) }
    // A renderer made again over an open reader (the reading mode changed) starts where the reader last was.
    val resume = remember(strip, settings.readingMode) { resumeOf(state) }
    val canPrevious = state.chapter?.hasPrevious == true
    Box(Modifier.fillMaxSize().background(pageColor)) {
        if (strip) {
            ComicStrip(body.book, settings, state.command, state.autoScroll, resume, canPrevious, send, insets, pageInk, filter)
        } else {
            ComicPaged(body.book, settings, state.command, resume, state.chapter?.id, canPrevious, device, send, insets, pageInk, filter)
        }
        PageDimmer(settings, Modifier.fillMaxSize())
    }
}

@Composable
private fun NovelBody(
    state: ReaderUiState,
    body: ReaderBody.Novel,
    device: ReaderDevice,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val settings = state.novelSettings
    val resume = remember(settings.readingMode.isPaged) { resumeOf(state) }
    NovelReader(
        text = body.text,
        settings = settings,
        navigation = state.comicSettings.chapterNavigation,
        appIsDark = Ink.colors.isDark,
        selectable = NovelSelection.selectable(settings, device),
        command = state.command,
        autoScroll = state.autoScroll,
        resume = resume,
        canPrevious = state.chapter?.hasPrevious == true,
        progress = state.progress.fraction,
        send = send,
        insets = insets,
    )
}

// The place the reader last reported, as a landing the holder never issued: a page for a paged comic, a share otherwise.
private fun resumeOf(state: ReaderUiState): ReaderLanding? {
    val chapter = state.chapter?.id ?: return null
    val progress = state.progress
    if (progress.page < 0 && progress.fraction <= 0.0) return null
    return if (progress.cellCount > 0) {
        ReaderLanding(RESUME_ID, chapter, page = progress.page, fraction = null)
    } else {
        ReaderLanding(RESUME_ID, chapter, page = null, fraction = progress.fraction)
    }
}

private const val RESUME_ID = -2L
