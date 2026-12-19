package moe.boundless.kmp.reader

import android.animation.ValueAnimator
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.reader.chrome.BottomInsets
import moe.boundless.kmp.reader.chrome.ReaderChrome
import moe.boundless.kmp.reader.chrome.rememberChromeDeps
import moe.boundless.kmp.reader.comic.ComicReaderBody
import moe.boundless.kmp.reader.common.ChapterPop
import moe.boundless.kmp.reader.common.ChapterPush
import moe.boundless.kmp.reader.common.Departure
import moe.boundless.kmp.reader.common.ReaderTags
import moe.boundless.kmp.reader.common.readerTag
import moe.boundless.kmp.reader.novel.NovelReaderBody
import moe.boundless.kmp.reader.novel.ShareCardHost
import moe.boundless.kmp.reader.platform.ReaderWindowEffect
import moe.boundless.kmp.reader.sheets.ReaderSheetHost
import moe.boundless.kmp.reader.wiring.ReaderBack
import moe.boundless.kmp.reader.wiring.ResumeLanding
import moe.boundless.kmp.tts.ReadAloudMedia
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.MessageHost
import moe.boundless.ui.app.reader.MintIncognitoAsk
import moe.boundless.ui.app.reader.MintReaderState
import moe.boundless.ui.app.reader.MintTranslationPrompt

/**
 * Gives Read Aloud its lock screen player while this reader is open: the buttons of the notification send their events here. It goes
 * when the reader goes. The route keeps the player on where the voice is (ReadAloudFollowEffect), also while the screen is off.
 */
@Composable
private fun ReadAloudMediaEffect(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val latest by androidx.compose.runtime.rememberUpdatedState(onEvent)
    androidx.compose.runtime.DisposableEffect(Unit) {
        ReadAloudMedia.controls = { latest(it) }
        onDispose {
            ReadAloudMedia.controls = null
            ReadAloudMedia.update(context, moe.boundless.feature.reader.listen.ListenUi.None, "", "")
        }
    }
    // The lock screen player is a notification: Android 13 and later keep it hidden until the reader allows notifications, so the first
    // time reading starts the reader is asked once.
    val ask =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .RequestPermission(),
        ) {
        }
    LaunchedEffect(state.listen.active) {
        if (state.listen.active && android.os.Build.VERSION.SDK_INT >= 33) {
            val prefs = context.getSharedPreferences("read_aloud_media", android.content.Context.MODE_PRIVATE)
            val granted =
                androidx.core.content.ContextCompat
                    .checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted && !prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/** How far above the bottom edge a message sits, which clears the dock and the toast. */
private val MESSAGE_CLEARANCE = 96.dp

/**
 * The reader screen (design 17.8): the body switch, the controls over it, the sheets, the message, the keys, the back gesture and
 * the window. Stateless: it shows [state], sends [onEvent], and applies [plan] to the window. [comicReady] is false until the route
 * has the reader's own image loader, so a comic never decodes its first pages on the app's loader and then on another.
 */
@Composable
internal fun ReaderScreen(
    state: ReaderUiState,
    plan: WindowPlan?,
    comicReady: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val sheetClosed = state.sheet == null
    // Keys need a focused node under them; asked again when a sheet closes and takes its own focus with it.
    LaunchedEffect(sheetClosed) { if (sheetClosed) focus.requestFocus() }
    BackHandler { onEvent(ReaderBack.eventFor(state)) }
    if (plan != null) ReaderWindowEffect(plan)
    ReadAloudMediaEffect(state, onEvent)

    Box(
        modifier
            .fillMaxSize()
            .readerTag(ReaderTags.SCREEN)
            .readerKeys(volumeOn = ReaderKeys.volumeOn(state), active = sheetClosed, onEvent = onEvent)
            .focusRequester(focus)
            .focusable(),
    ) {
        // After a page has been shown, a chapter change is carried by the old page leaving, so the loading screen waits to show.
        var hadPage by remember { mutableStateOf(false) }
        val onPage = state.body is ReaderBody.Comic || state.body is ReaderBody.Novel
        LaunchedEffect(onPage) { if (onPage) hadPage = true }
        ReaderPages(state = state, comicReady = comicReady, intoCutout = plan?.contentInCutout == true, onEvent = onEvent)
        // Over the pages, so the loading screen of a slow chapter change comes over the frozen old page.
        val reduceMotion = rememberReduceMotion()
        MintHost { MintReaderState(state = state, onEvent = onEvent, deferLoading = hadPage, reduceMotion = reduceMotion) }
        ReaderChrome(state = state, onEvent = onEvent)
        ReaderSheetHost(state = state, onEvent = onEvent)
        val sheet = state.sheet
        if (sheet is ReaderSheet.ShareCard) {
            ShareCardHost(request = sheet.request, settings = state.novelSettings, onClose = { onEvent(ReaderEvent.CloseSheet) })
        }
        state.incognitoAsk?.let { ask -> MintHost { MintIncognitoAsk(ask, onEvent, animate = !reduceMotion) } }
        state.translation.prompt?.let { prompt -> MintHost { MintTranslationPrompt(prompt, onEvent, animate = !reduceMotion) } }
        MessageHost(
            message = state.message,
            onShown = { id -> onEvent(ReaderEvent.MessageShown(id)) },
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(BottomInsets).padding(bottom = MESSAGE_CLEARANCE),
        )
    }
}

// The renderer of the chapter on screen, or nothing while a state screen stands in for it. Each is given the chrome's visibility.
@Composable
private fun ReaderPages(
    state: ReaderUiState,
    comicReady: Boolean,
    intoCutout: Boolean,
    onEvent: (ReaderEvent) -> Unit,
) {
    val token = ChapterPop.token(state)
    val pop = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(false) }
    val novel = state.kind == ReaderKind.Novel
    // The picture of the page just left, taken from the live view in the pass that brings the new chapter, so it is drawn the very
    // frame the new text lands. Plain holders: they are read in this composition, and the tick says when it is done.
    val novelRoot = remember { arrayOfNulls<View>(1) }
    val leaving = remember { arrayOfNulls<Departure>(1) }
    val lastToken = remember { arrayOfNulls<String>(1) }
    var doneTick by remember { mutableIntStateOf(0) }
    // The place of the chapter before and the one now, so the way the reader went is known when the old page is let go.
    val places = remember { intArrayOf(-1, -1) }
    val here = state.chapter?.position ?: -1
    if (here != places[1]) {
        places[0] = places[1]
        places[1] = here
    }
    val einkMode = if (state.kind == ReaderKind.Novel) state.novelSettings.einkMode else state.comicSettings.einkMode
    val animate = ValueAnimator.areAnimatorsEnabled() && !EinkRefresh.active(einkMode, rememberChromeDeps().device.supportsEink)
    LaunchedEffect(token) {
        if (token == null) return@LaunchedEffect
        if (seen && animate) {
            pop.snapTo(0f)
            if (novel) delay(ChapterPush.ARRIVE_DELAY_MILLIS)
            pop.animateTo(1f, spring(dampingRatio = ChapterPop.DAMPING, stiffness = Spring.StiffnessMediumLow))
        }
        seen = true
    }
    if (state.phase != ReaderPhase.Ready) return
    if (token != null) {
        val before = lastToken[0]
        if (novel && animate && before != null && before != token) {
            novelRoot[0]?.let { view -> ChapterPush.snapshot(view)?.let { leaving[0] = Departure(it, places[1] >= places[0]) } }
        }
        lastToken[0] = token
    }
    val pageColor = if (novel) Color(state.novelSettings.effectiveBackground(isSystemInDarkTheme()).background) else Color.Transparent
    Box(Modifier.fillMaxSize().background(pageColor)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val share = pop.value
                alpha = share.coerceIn(0f, 1f)
                if (novel) {
                    translationY = (if (places[1] >= places[0]) 1f else -1f) * (1f - share) * size.height * ChapterPush.ARRIVE_TRAVEL
                } else {
                    val scale = ChapterPop.SCALE + (1f - ChapterPop.SCALE) * share
                    scaleX = scale
                    scaleY = scale
                }
            },
        ) {
            ReaderPageBody(state, comicReady, intoCutout, onEvent, novelRoot)
        }
        doneTick.let { leaving[0] }?.let { page ->
            Leaving(page) {
                leaving[0] = null
                doneTick += 1
            }
        }
    }
}

// The page of the chapter just left, carried off the way the reader went while it fades; the new chapter rises in meanwhile.
@Composable
private fun Leaving(
    departure: Departure,
    onDone: () -> Unit,
) {
    val share = remember(departure) { Animatable(0f) }
    LaunchedEffect(departure) {
        share.animateTo(1f, tween(ChapterPush.LEAVE_MILLIS, easing = FastOutLinearInEasing))
        onDone()
    }
    Image(
        bitmap = departure.image,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier =
            Modifier.fillMaxSize().graphicsLayer {
                translationY = (if (departure.forward) -1f else 1f) * share.value * size.height * ChapterPush.LEAVE_TRAVEL
                alpha = 1f - share.value
            },
    )
}

@Composable
private fun ReaderPageBody(
    state: ReaderUiState,
    comicReady: Boolean,
    intoCutout: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    novelRoot: Array<View?>,
) {
    val body = state.body
    // A novel keeps its renderer through a chapter change, frozen on the page it shows, so the old page can be carried off from the
    // view itself; the loading screen comes over it if the next chapter is slow.
    val last = remember { arrayOfNulls<NovelText>(1) }
    when (body) {
        is ReaderBody.Novel -> last[0] = body.text
        ReaderBody.Loading -> Unit
        else -> last[0] = null
    }
    val novelText = (body as? ReaderBody.Novel)?.text ?: if (body == ReaderBody.Loading) last[0] else null
    when {
        body is ReaderBody.Comic -> {
            if (comicReady) {
                ComicReaderBody(
                    book = body.book,
                    settings = state.comicSettings,
                    command = state.command,
                    autoScroll = state.autoScroll,
                    chromeVisible = state.chrome.visible,
                    onEvent = onEvent,
                    translation = state.translation,
                    intoCutout = intoCutout,
                    resume = ResumeLanding.of(state),
                )
            }
        }

        novelText != null -> {
            NovelReaderBody(
                text = novelText,
                settings = state.novelSettings,
                command = state.command,
                chromeVisible = state.chrome.visible,
                onEvent = onEvent,
                autoScroll = state.autoScroll,
                chapter = state.chapter,
                dwell = state.dwell,
                frozen = body !is ReaderBody.Novel,
                rootHolder = novelRoot,
                reading =
                    state.listen
                        .takeIf { it.paragraph >= 0 && it.rangeEnd > it.rangeStart }
                        ?.let {
                            moe.boundless.kmp.reader.novel
                                .ReadingRange(it.paragraph, it.rangeStart, it.rangeEnd)
                        },
                resume = ResumeLanding.of(state),
            )
        }

        // A state screen stands in for the other bodies.
        else -> {}
    }
}
