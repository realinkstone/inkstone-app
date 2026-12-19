package moe.boundless.kmp.reader.novel

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.tracing.Tracer
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.platform.ReaderDevice

/** Everything the composable hands the renderer on each composition. */
internal class NovelInput(
    val text: NovelText,
    val settings: NovelReaderSettings,
    val command: ReaderCommandRequest?,
    val autoScroll: ReaderAutoScroll,
    val chromeVisible: Boolean,
    /** The chapter navigation of the comic settings, which both readers share: it decides the pull and the short text drag. */
    val navigation: ChapterNavigationSettings,
    /** Whether the app is in its dark appearance, which Auto Dark Page follows. */
    val appIsDark: Boolean,
    /** Show Controls on Scroll Up, which the comic settings own and both readers share. */
    val scrollReveal: Boolean = false,
    /** The sentence Read Aloud is on, or null. */
    val reading: ReadingRange? = null,
    /** Where a renderer made again over an open reader lands when the text has no landing (`ResumeLanding`). */
    val resume: ReaderLanding? = null,
) {
    /** The page in force: the dark choice while Auto Dark Page is on and the app is dark, else the chosen page. */
    val page: TextBackground get() = settings.effectiveBackground(appIsDark)
}

/** What the renderer needs from the app's graph, resolved once. */
internal class NovelDeps(
    val device: ReaderDevice,
    val dispatchers: DispatcherProvider,
    val tracer: Tracer,
)

/**
 * The parts of the novel that Compose draws over the views: the pull hint, the loading state and the two editors. The renderer writes
 * them, and only the small composables that read them recompose, so a pull never recomposes the screen.
 */
@Stable
internal class NovelUiState {
    /** The pull hint to draw, or null. */
    var pull: ChapterPullState? by mutableStateOf(null)

    /** The chapter the pull opens, or null for the generic words. */
    var pullLabel: String? by mutableStateOf(null)

    /** Whether the pull comes from the top or bottom edge, and whether the horizontal edges are swapped. */
    var pullVertical: Boolean by mutableStateOf(true)
    var pullReverse: Boolean by mutableStateOf(false)

    /** True while the first pagination of a chapter runs and there is no page to show yet. */
    var loading: Boolean by mutableStateOf(false)

    /** The quoted text of the note being written for the selection, or null when the note editor is closed. */
    var noteQuote: String? by mutableStateOf(null)

    /** The mark being edited, or null when the mark editor is closed. */
    var editMarkId: String? by mutableStateOf(null)

    /** How far the break card has come up, 0 to 1, as the scrolling chapter is scrolled to its end ([NovelBreakGeometry.reveal]). */
    var reveal: Float by mutableFloatStateOf(0f)

    /**
     * Where the room under the last line starts, in dp from the top of the reader, while it is on screen: the break card sits there,
     * so it scrolls in under the text as a line would and never covers one. Null while the room is below the screen.
     */
    var roomTop: Float? by mutableStateOf(null)
}
