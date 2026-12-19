package moe.boundless.feature.reader.session

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.core.preferences.StatisticsPreferences
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.OpenReaderSafety
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.reader.NovelMarks
import moe.boundless.feature.reader.ChapterArrival
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderToast
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.open.ReaderOpener
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.replace.ReaderReplace
import moe.boundless.feature.reader.translation.ReaderTranslation
import kotlin.time.Clock

/**
 * Everything a controller may call outside the holder, built once by the Koin factory so that no task changes the holder's
 * constructor: the opener, the stores the reader writes to, the three platform seams and the seams other slices plug into.
 */
internal class ReaderServices(
    val opener: ReaderOpener,
    val preferences: ReaderPreferences,
    /** The chapter list choices the series page shares: Hide Read, and the thumbnail options of the chapter sheet's Pages tab. */
    val chapterList: ChapterListPreferences,
    val readMarks: ReadMarks,
    val history: ReadingHistory,
    val recorder: ReadingRecorder,
    val incognito: IncognitoSession,
    /** The safety of the titles the open readers hold, for the screenshot policy. */
    val openSafety: OpenReaderSafety,
    /** The Source Safety settings: the incognito rule decides a lease or a question when a title opens. */
    val safety: SourceSafetyPreferences,
    val marks: NovelMarks,
    val warmer: PageWarmer,
    val network: NetworkClassSource,
    val device: ReaderDevice,
    val seams: ReaderSeams,
    val tracer: Tracer,
    val dispatchers: DispatcherProvider,
    /** Where a write the reader could not make is noted. */
    val errorLog: moe.boundless.core.common.ErrorLog = moe.boundless.core.common.NoErrorLog,
    /** Live Translation, or null where a graph has none. */
    val translation: ReaderTranslation? = null,
    /** The text replacement rules, or null where a graph has none. */
    val replace: ReaderReplace? = null,
    /** The Statistics options: with Collect Reading Statistics off no reading time is credited. Null counts it, as before they existed. */
    val statistics: StatisticsPreferences? = null,
    /** Reading a novel aloud, or null where a graph has no engine. */
    val readAloud: moe.boundless.feature.reader.listen.ReadAloudService? = null,
)

/**
 * What a controller of the reader needs from the holder, and nothing else: the state it may change, the lane it runs on, the
 * clock, the ids, the settings in force and the chapter the reader opened. Every controller runs on [lane], one step at a time,
 * so none of them needs a lock between two suspension points. A controller that suspends (a load, a write, a delay) re-checks
 * its generation or the chapter on screen when it resumes: the lane orders the steps, not the calls that span several.
 * The holder owns the host; a controller never reaches past it.
 */
internal class ReaderHost(
    /** The chapter the route carried. */
    val chapter: ChapterRef,
    val services: ReaderServices,
    val scope: CoroutineScope,
    val lane: CoroutineDispatcher,
    private val clock: Clock,
    private val state: MutableStateFlow<ReaderUiState>,
    /** Hands out the ids of commands, landings, toasts, messages and navigation requests. */
    val ids: IdSequence,
) {
    /** The settings in force, replaced by the holder whenever they change. */
    var settings: ReaderSettings = ReaderSettings()

    /** The opened title, its chapter list and the chapter on screen, once opening succeeded. */
    var session: ReaderSession? = null

    /** Chapter changes. The session controller installs the real one when it is built; until then nothing moves. */
    var steps: ChapterSteps = NoChapterSteps

    /** Where movement is reported. The session controller installs the real one. */
    var progress: ProgressSink = NoProgress

    /** The controls' show and hide. The holder installs it, because the holder owns the auto hide countdown. */
    var chrome: ChromeControl = NoChrome

    /** The state now. */
    val current: ReaderUiState get() = state.value

    /** Suspends until the body on screen is not loading. */
    suspend fun awaitLoaded() {
        state.first { it.body !is ReaderBody.Loading }
    }

    /** The wall clock in epoch milliseconds. */
    fun now(): Long = clock.now().toEpochMilliseconds()

    /** Replaces the state with [change] applied to it. Runs on [lane] only. */
    fun update(change: (ReaderUiState) -> ReaderUiState) {
        state.value = change(state.value)
    }

    /** Shows a short notice over the pages, with the symbol the Flutter toast carries when there is one. */
    fun toast(
        text: String,
        icon: ReaderToastIcon? = null,
    ) {
        update { it.copy(toast = ReaderToast(ids.next(), text, icon)) }
    }

    /** Shows the chapter title card for [chapter], reached going [forward] or back. */
    fun arrive(
        chapter: ReaderChapter,
        forward: Boolean,
    ) {
        update { it.copy(arrival = ChapterArrival(ids.next(), chapter.label, chapter.position + 1, chapter.count, forward)) }
    }

    /** Asks the view to move the viewport once. */
    fun command(command: ReaderCommand) {
        update { it.copy(command = ReaderCommandRequest(ids.next(), command)) }
    }

    /** Asks the navigation layer to go to [destination]. */
    fun navigate(destination: ReaderDestination) {
        update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }

    /** Tells the reader something once, in a snackbar or an alert. English text, as every holder's (design section 4). */
    fun message(
        text: String,
        isError: Boolean = false,
    ) {
        update { it.copy(message = UserMessage(ids.next(), text, isError)) }
    }
}

/**
 * What a controller may do to the controls: the middle tap zone and Enter toggle them, and any tap or key the reader makes counts
 * as activity. The visible flag is read from the state; this is only the two verbs the holder keeps to itself.
 */
internal interface ChromeControl {
    /** Shows the controls when they are hidden and hides them when they are shown. */
    fun toggle()

    /** The reader did something: the auto hide countdown starts again. */
    fun activity()
}

/** The state before a holder installs one: the controls do not move. */
internal object NoChrome : ChromeControl {
    override fun toggle() = Unit

    override fun activity() = Unit
}

/** What asked for a chapter step, for the rules that differ by cause. */
internal enum class StepCause {
    Button,
    Key,
    TapZone,
    Pull,
    AutoAdvance,
    InfiniteScroll,
}

/** Chapter changes, which `SessionController` implements and the other controllers ask for. */
internal interface ChapterSteps {
    /**
     * Opens the chapter after ([forward]) or before the open one by the navigation rules, finishing the open one when going on.
     * False when the step was refused (a load in flight, no chapter open or the reader closing), so the caller may ask again; true
     * when it was taken up, even if it ended at the first or last chapter.
     */
    suspend fun step(
        forward: Boolean,
        cause: StepCause,
    ): Boolean

    /** Opens [chapterId] of the reader's list, on [page] when given (the chapter sheet, a mark, a history entry). */
    suspend fun open(
        chapterId: String,
        page: Int? = null,
    )

    /** Loads the open chapter again from the source, past the cache. */
    suspend fun reload()
}

/** The state before a session exists: nothing moves. */
internal object NoChapterSteps : ChapterSteps {
    override suspend fun step(
        forward: Boolean,
        cause: StepCause,
    ) = false

    override suspend fun open(
        chapterId: String,
        page: Int?,
    ) = Unit

    override suspend fun reload() = Unit
}

/** Where the viewport reports progress and completion; `SessionController` writes them into the history and read marks. */
internal interface ProgressSink {
    /**
     * The viewport is at [fraction] of [chapterId] (and on [page] of a paged comic). Arms the write delay when it moved enough.
     * [chapterRange] is whether a stitched strip's report said where the chapter runs on it, so [fraction] is that chapter's own.
     */
    suspend fun moved(
        chapterId: String,
        fraction: Double,
        page: Int?,
        pageCount: Int? = null,
        chapterRange: Boolean = false,
    )

    /** The view placed the restored position, so the held seed is released. */
    suspend fun landed()

    /** [chapterId] was read to its end: records 1.0 and marks it read (not in incognito). */
    suspend fun finished(chapterId: String)

    /** True while a long strip holds more than one chapter (Infinite Scroll): a report may name another of them. */
    suspend fun stitched(on: Boolean)
}

/** The state before a session exists: progress goes nowhere. */
internal object NoProgress : ProgressSink {
    override suspend fun moved(
        chapterId: String,
        fraction: Double,
        page: Int?,
        pageCount: Int?,
        chapterRange: Boolean,
    ) = Unit

    override suspend fun landed() = Unit

    override suspend fun finished(chapterId: String) = Unit

    override suspend fun stitched(on: Boolean) = Unit
}

/** What the reader knows once a chapter has opened. The stepping state is the session controller's own, in its own files. */
internal class ReaderSession(
    val ready: OpenResult.Ready,
) {
    /** Position of the chapter on screen in `ready.list.chapters`. */
    var index: Int = ready.index
}

/**
 * A part of the reader that answers events. The holder offers each event to the controllers in turn until one returns true. A
 * controller of a reader that is not the open kind returns false for its events, so the comic and the novel controller never see
 * each other's. The six controllers are owned by six tasks (design section 17) and live in their own files and folders, so no
 * two tasks edit one file.
 */
internal interface ReaderController {
    /** Handles [event]; true when it was this controller's. */
    suspend fun handle(event: ReaderEvent): Boolean

    /** A chapter opened and the session is ready. */
    suspend fun onOpened(session: ReaderSession) {}

    /** The reader is leaving: write what must be written. Called before the holder asks the shell to close. */
    suspend fun onClosing() {}

    /**
     * The holder was cleared (the entry was popped, by a back press, a link or a shell request). The scope of the screen is
     * cancelled, so a write that did not happen yet would be lost: this runs on the lane, not cancellable, and writes what is still
     * pending. Nothing is pending when [onClosing] or a stop already wrote it, and it must then do nothing.
     */
    suspend fun onDestroyed() {}
}
