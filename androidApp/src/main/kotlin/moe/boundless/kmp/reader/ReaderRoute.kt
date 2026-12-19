package moe.boundless.kmp.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.ReaderViewModel
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.kmp.reader.platform.LocalReaderImageLoader
import moe.boundless.kmp.reader.wiring.ReaderLifecycleBridge
import moe.boundless.kmp.reader.wiring.ReaderNavigation
import moe.boundless.kmp.reader.wiring.ReaderSavedChapter
import moe.boundless.kmp.reader.wiring.rememberReaderLoader
import moe.boundless.kmp.tts.ReadAloudMedia
import moe.boundless.kmp.ui.components.NavRequestEffect
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.mp.KoinPlatform

/**
 * The reader of one chapter: connects the shared [ReaderViewModel] to the stateless [ReaderScreen] (design 17.8). [chapter] is the
 * one the route opened on, [saved] the entry's saved state, which keeps the chapter reached by stepping so a process death
 * returns to it, and [navigation] performs what the holder asks for. The route leases the reader's image loader while it is in the
 * composition and provides it to the pages and the sheets, sends `ScreenStarted` on resume and `ScreenStopped` on pause, performs
 * the holder's navigation requests, and applies the window plan.
 */
@Composable
internal fun ReaderRoute(
    chapter: ChapterRef,
    saved: ReaderSavedChapter,
    navigation: ReaderNavigation,
) {
    // Read once, when the holder is made: a step after that is the holder's own, and only a restore needs the saved chapter.
    val opening = remember(chapter, saved) { saved.chapterToOpen(chapter) }
    val viewModel = koinViewModel<ReaderViewModel>(parameters = { parametersOf(opening) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (ReaderEvent) -> Unit = remember(viewModel) { viewModel::onEvent }

    val shown = state.chapter?.id
    LaunchedEffect(shown) { saved.remember(chapter, shown) }
    ReaderLifecycleEffect(onEvent)
    ReadAloudFollowEffect(viewModel.state)
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(ReaderEvent.NavHandled(id)) },
        perform = navigation::perform,
    )

    val loader = rememberReaderLoader()
    val device = remember { KoinPlatform.getKoin().get<ReaderDevice>() }
    CompositionLocalProvider(LocalReaderImageLoader provides loader) {
        ReaderScreen(state = state, plan = WindowPlan.of(state, device), comicReady = loader != null, onEvent = onEvent)
    }
}

// The resume and pause of the entry's own lifecycle, which a page pushed over this one moves; the activity's follows it.
@Composable
private fun ReaderLifecycleEffect(onEvent: (ReaderEvent) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onEvent)
    DisposableEffect(owner) {
        val bridge = ReaderLifecycleBridge { event -> latest(event) }
        owner.lifecycle.addObserver(bridge)
        onDispose {
            owner.lifecycle.removeObserver(bridge)
            bridge.release()
        }
    }
}

/**
 * Keeps the lock screen player on where the voice is. Read Aloud reads on with the screen off, and the state the screen draws is
 * collected only while it is started, so the player follows the holder's own state: a pause, a stop or the next chapter from the lock
 * screen shows there at once.
 */
@Composable
private fun ReadAloudFollowEffect(state: StateFlow<ReaderUiState>) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(state) {
        state
            .distinctUntilChangedBy {
                listOf(
                    it.listen.available,
                    it.listen.status,
                    it.listen.index,
                    it.listen.count,
                    it.chapter?.label,
                    it.title?.title,
                    it.title?.cover,
                )
            }.collect { ReadAloudMedia.update(context, it.listen, it.chapter?.label.orEmpty(), it.title?.title.orEmpty(), it.title?.cover) }
    }
}
