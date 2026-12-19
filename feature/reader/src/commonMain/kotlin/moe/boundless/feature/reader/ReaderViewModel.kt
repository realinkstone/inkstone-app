package moe.boundless.feature.reader

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.runDetached
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderChapterOptions
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.security.IncognitoOpenDecision
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.incognitoDecisionFor
import moe.boundless.core.model.security.incognitoLeaseReason
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.data.library.IncognitoLease
import moe.boundless.data.library.SafetyHold
import moe.boundless.feature.reader.comic.ComicFlowController
import moe.boundless.feature.reader.comic.ComicInputController
import moe.boundless.feature.reader.novel.NovelController
import moe.boundless.feature.reader.novel.NovelMarksController
import moe.boundless.feature.reader.open.ChapterBodies
import moe.boundless.feature.reader.open.ChapterPagesLoader
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.open.OpenedState
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.ReaderOpening
import moe.boundless.feature.reader.session.ChromeDriver
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderServices
import moe.boundless.feature.reader.session.ReaderSession
import moe.boundless.feature.reader.session.SessionController
import moe.boundless.feature.reader.sheets.SheetsController
import moe.boundless.feature.reader.translation.NovelTranslationController
import moe.boundless.feature.reader.translation.TranslationController
import kotlin.time.Clock

/**
 * State holder of the reader of one chapter, comic or novel (design section 7). It opens the chapter through [ReaderOpener],
 * keeps the settings in force for the title, runs the chrome's auto hide, and loads the chapter's pages or text.
 *
 * Every change runs on one lane of the default dispatcher, one step at a time, so nothing here needs a lock. The viewport,
 * chapter navigation, progress writing, prefetch, the sheets and the novel marks are the work of the controllers below, one task
 * each (design section 17); this baseline holds the types they fill in and the opening they build on.
 */
public class ReaderViewModel internal constructor(
    private val chapter: ChapterRef,
    private val services: ReaderServices,
    private val clock: Clock,
    /** The parts that answer the events below the chrome, in the order they are offered. A test swaps them for recorders. */
    controllersOf: (ReaderHost) -> List<ReaderController> = ::defaultControllers,
) : ScreenViewModel<ReaderUiState, ReaderEvent>() {
    private val mutableState = MutableStateFlow(ReaderUiState())
    override val state: StateFlow<ReaderUiState> = mutableState.asStateFlow()

    private val lane = services.dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val host = ReaderHost(chapter, services, viewModelScope, lane, clock, mutableState, ids)

    // Each controller is one task's file set (design section 17).
    private val controllers = controllersOf(host)

    // Used on the lane only. The span runs from the open to the first picture on screen (see noteFirstPicture), not to the body.
    private var firstLoad: TraceSpan? = services.tracer.begin(TraceNames.SCREEN_READER)
    private var settings = ReaderSettings()
    private var open: OpenResult.Ready? = null
    private val chrome =
        ChromeDriver(
            scope = viewModelScope,
            lane = lane,
            now = ::now,
            sensitivity = { settings.comics.menuHideSensitivity },
            publish = { visible -> mutableState.value = mutableState.value.copy(chrome = ReaderChrome(visible)) },
        )

    init {
        host.chrome = chrome
        viewModelScope.launch(lane) {
            settings = services.preferences.settings.first()
            host.settings = settings
            chrome.start()
            // Collected beside the first load, not after it: a slow or hung chapter must not freeze the settings.
            launch {
                services.preferences.settings.collect { next ->
                    settings = next
                    host.settings = next
                    publishSettings()
                    chrome.reschedule()
                }
            }
            openChapter()
        }
        viewModelScope.launch(lane) {
            services.incognito.active.collect { active ->
                val title = mutableState.value.title ?: return@collect
                // The source's Always Incognito outlasts the session switch: turning that off does not end the pause.
                val paused = active || open?.source?.alwaysIncognito == true
                if (title.incognito != paused) mutableState.value = mutableState.value.copy(title = title.copy(incognito = paused))
            }
        }
    }

    override fun onEvent(event: ReaderEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    override fun onCleared() {
        lease?.let(services.incognito::releaseLease)
        lease = null
        safetyHold?.let(services.openSafety::release)
        safetyHold = null
        endFirstLoad()
        chrome.stop()
        // viewModelScope is cancelled by now. A flush still pending when the entry was popped right after ScreenStopped (a link or
        // a shell request does that) would die with it, so the parts finish their writes on the lane, which outlives the scope,
        // and not cancellable.
        val parts = controllers
        ReaderFlushes.track(
            CoroutineScope(SupervisorJob() + lane).launch {
                withContext(NonCancellable) { parts.forEach { runDetached(onFailure = {}) { it.onDestroyed() } } }
            },
        )
        super.onCleared()
    }

    private suspend fun handle(event: ReaderEvent) {
        noteFirstPicture(event)
        // The statement form of `when` keeps each branch's value out of the way; `else` offers the event to the controllers.
        when (event) {
            is ReaderEvent.AnswerIncognitoAsk -> {
                incognitoAnswer?.complete(event.choice)
            }

            ReaderEvent.Retry -> {
                // Before the reader opened, the only thing to try again is the open. Once it is open, Retry belongs to the chapter
                // on screen, which stepping may have moved away from the route's: the controllers reload that one and the chrome stays.
                if (mutableState.value.phase == ReaderPhase.Ready) controllers.any { it.handle(event) } else openChapter()
            }

            ReaderEvent.Close -> {
                leave(ReaderDestination.Close)
            }

            ReaderEvent.OpenSeries -> {
                // The Chapter missing screen has no title in state, so the route's own series is the one to open.
                leave(ReaderDestination.OpenSeries(chapter.series))
            }

            ReaderEvent.ToggleChrome -> {
                chrome.toggle()
            }

            is ReaderEvent.ScrollReveal -> {
                if (mutableState.value.comicSettings.scrollRevealsChrome) chrome.reveal(event.up)
            }

            ReaderEvent.ChromeActivity -> {
                chrome.activity()
            }

            is ReaderEvent.HoldChrome -> {
                chrome.hold(event.held)
            }

            is ReaderEvent.HoverEdge -> {
                chrome.hoverEdge(event.inEdge)
            }

            is ReaderEvent.NavHandled -> {
                edit { ReaderStateEdits.withoutNav(it, event.id) }
            }

            is ReaderEvent.MessageShown -> {
                edit { ReaderStateEdits.withoutMessage(it, event.id) }
            }

            is ReaderEvent.CommandHandled -> {
                edit { ReaderStateEdits.withoutCommand(it, event.id) }
            }

            is ReaderEvent.ToastShown -> {
                edit { ReaderStateEdits.withoutToast(it, event.id) }
            }

            is ReaderEvent.ArrivalShown -> {
                edit { ReaderStateEdits.withoutArrival(it, event.id) }
            }

            is ReaderEvent.LandingHandled -> {
                edit { ReaderStateEdits.withoutLanding(it, event.id) }
                host.progress.landed()
            }

            else -> {
                // A few events concern every part (the screen going away, a sheet closing); the rest stop at the first owner.
                if (event.reachesEveryController()) controllers.forEach { it.handle(event) } else controllers.any { it.handle(event) }
            }
        }
    }

    private var lease: IncognitoLease? = null
    private var safetyHold: SafetyHold? = null
    private var incognitoAnswer: CompletableDeferred<IncognitoChoice?>? = null

    // The Source Safety incognito rule: nothing, a hold on incognito for this reading, or a question first. False when the question
    // was dismissed, which does not open the title.
    private suspend fun decideIncognito(ready: OpenResult.Ready): Boolean {
        safetyHold?.let(services.openSafety::release)
        safetyHold = services.openSafety.hold(ready.safety)
        val rules = services.safety.settings.first()
        val key = "${ready.source.id}|${chapter.series.mangaId}"
        val decision =
            incognitoDecisionFor(rules.incognitoRule, rules.incognitoMinLevel, ready.safety, services.incognito.askAnswerFor(key))
        when (decision) {
            IncognitoOpenDecision.None -> {}

            IncognitoOpenDecision.Lease -> {
                hold(incognitoLeaseReason(ready.safety, asked = rules.incognitoRule == IncognitoRule.Ask))
            }

            IncognitoOpenDecision.Ask -> {
                val waiting = CompletableDeferred<IncognitoChoice?>()
                incognitoAnswer = waiting
                mutableState.value = mutableState.value.copy(incognitoAsk = IncognitoAsk(ready.safety.label))
                val choice = waiting.await()
                incognitoAnswer = null
                mutableState.value = mutableState.value.copy(incognitoAsk = null)
                if (choice == null) return false
                val incognito = choice == IncognitoChoice.ReadIncognito || choice == IncognitoChoice.Always
                services.incognito.rememberAskAnswer(key, incognito)
                when (choice) {
                    IncognitoChoice.Always -> services.safety.update { it.copy(incognitoRule = IncognitoRule.Always) }
                    IncognitoChoice.Never -> services.safety.update { it.copy(incognitoRule = IncognitoRule.Never) }
                    else -> Unit
                }
                if (incognito) hold(incognitoLeaseReason(ready.safety, asked = true))
            }
        }
        return true
    }

    private fun hold(reason: String) {
        lease?.let(services.incognito::releaseLease)
        lease = services.incognito.acquireLease(reason)
    }

    private suspend fun openChapter() {
        mutableState.value = ReaderUiState(chrome = ReaderChrome(chrome.visible), error = null)
        val options = chapterOptions(settings)
        when (val result = services.opener.open(chapter, options)) {
            is OpenResult.Ready -> {
                open = result
                // Before the history row and the reading clock start, so a title read in incognito is never recorded.
                if (!decideIncognito(result)) {
                    host.navigate(ReaderDestination.Close)
                    return
                }
                val session = ReaderSession(result)
                host.session = session
                show(result)
                // The history row and the reading clock start with the chapter, not when its pages arrive (or never, on a hung load).
                controllers.forEach { it.onOpened(session) }
                loadBody(result)
            }

            OpenResult.SourceUnavailable -> {
                finishOpening(ReaderPhase.SourceUnavailable)
            }

            OpenResult.Blocked -> {
                finishOpening(ReaderPhase.Blocked)
            }

            OpenResult.ChapterMissing -> {
                finishOpening(ReaderPhase.ChapterMissing)
            }

            is OpenResult.Failed -> {
                mutableState.value = mutableState.value.copy(phase = ReaderPhase.Failed, error = result.error.toScreenError())
                endFirstLoad()
            }
        }
    }

    private fun finishOpening(phase: ReaderPhase) {
        mutableState.value = mutableState.value.copy(phase = phase)
        endFirstLoad()
    }

    private fun show(ready: OpenResult.Ready) {
        mutableState.value =
            mutableState.value.copy(
                phase = ReaderPhase.Ready,
                kind = ready.kind,
                title = OpenedState.title(ready, chapter, services.incognito.active.value),
                chapter = OpenedState.chapter(ready),
                comicSettings = settings.comicsFor(ready.source.id, chapter.series.mangaId),
                novelSettings = settings.novels,
            )
    }

    private suspend fun loadBody(ready: OpenResult.Ready) {
        val current = ready.list.chapters[ready.index]
        val shown = mutableState.value.chapter
        when (val pages = ChapterPagesLoader.load(ready.client, services.seams.downloads, ChapterRef(chapter.series, current.id))) {
            is Outcome.Success -> {
                // A paged comic opens on the cell its saved share stands for, which needs the page count, so it is known only now.
                val place =
                    ReaderOpening.landingPlace(
                        kind = ready.kind,
                        pagedComic = mutableState.value.comicSettings.readingMode.isPaged,
                        pageCount = pages.value.pages.size,
                        fraction = ready.start.fraction,
                    )
                val landing = place?.let { ReaderLanding(ids.next(), current.id, page = it.page, fraction = it.fraction) }
                val body =
                    ChapterBodies.of(
                        kind = ready.kind,
                        sourceId = ready.source.id,
                        chapter = current,
                        label = shown?.label ?: current.name,
                        content = withReplacements(ready.kind, ChapterRef(chapter.series, current.id), pages.value),
                        nowEpochMillis = now(),
                        landing = landing,
                        endsSeries = shown?.hasNext == false,
                        nextLabel = shown?.nextLabel,
                        firstLineIndent = settings.novels.firstLineIndent,
                        previousLabel = shown?.previousLabel,
                    )
                mutableState.value = mutableState.value.copy(body = body)
            }

            is Outcome.Failure -> {
                mutableState.value = mutableState.value.copy(body = ReaderBody.Failed(pages.error.toScreenError()))
            }
        }
        // A picture or a laid out page ends the span later (noteFirstPicture). A body with nothing to draw ends it now.
        if (mutableState.value.body.let { it !is ReaderBody.Comic && it !is ReaderBody.Novel }) endFirstLoad()
    }

    // A novel's text goes through the text replacement rules before it is cut into paragraphs, as the Flutter reader did, so a rule
    // sees the line breaks the source wrote.
    private suspend fun withReplacements(
        kind: ReaderKind,
        ref: ChapterRef,
        content: ChapterContent,
    ): ChapterContent {
        val replace = services.replace
        val text = content.text
        if (kind != ReaderKind.Novel || replace == null || text.isNullOrEmpty()) return content
        return content.copy(text = replace.content(ref, text))
    }

    private fun chapterOptions(settings: ReaderSettings): ReaderChapterOptions {
        val comics = settings.comics
        return ReaderChapterOptions(
            skipChaptersMarkedRead = comics.chapterNavigation.skipReadChapters,
            skipFilteredChapters = comics.skipFilteredChapters,
            skipDuplicatedChapters = comics.skipDuplicatedChapters,
            skipSubChapters = comics.skipSubChapters,
        )
    }

    private fun publishSettings() {
        val ready = open ?: return
        val comic: ComicReaderSettings = settings.comicsFor(ready.source.id, chapter.series.mangaId)
        val novel: NovelReaderSettings = settings.novels
        val now = mutableState.value
        if (now.comicSettings != comic || now.novelSettings != novel) {
            mutableState.value = now.copy(comicSettings = comic, novelSettings = novel)
        }
    }

    // Writes what is pending first: the shell pops the reader for either destination, and the position must not die with it.
    private suspend fun leave(destination: ReaderDestination) {
        controllers.forEach { it.onClosing() }
        host.navigate(destination)
    }

    private fun now(): Long = clock.now().toEpochMilliseconds()

    private fun edit(change: (ReaderUiState) -> ReaderUiState) {
        mutableState.value = change(mutableState.value)
    }

    private fun endFirstLoad() {
        firstLoad?.end()
        firstLoad = null
    }

    // The span is the time to the first page picture on screen: the first page that decoded, or the first laid out page of a
    // novel, whose first viewport report comes after the pagination reached it. The body being published says nothing about
    // decoding or layout. A reader whose pages all fail keeps the span until it leaves.
    private fun noteFirstPicture(event: ReaderEvent) {
        if (event is ReaderEvent.PageDecoded || event is ReaderEvent.NovelViewport) endFirstLoad()
    }

    /** The events every controller sees, whatever the first to answer did. */
    private fun ReaderEvent.reachesEveryController(): Boolean =
        this == ReaderEvent.ScreenStarted || this == ReaderEvent.ScreenStopped || this == ReaderEvent.CloseSheet

    /** The reader kinds, for a test or a view that wants the default. */
    internal companion object {
        val DefaultKind: ReaderKind = ReaderKind.Comic
    }
}

internal fun defaultControllers(host: ReaderHost): List<ReaderController> =
    listOf(
        moe.boundless.feature.reader.listen
            .ReadAloudController(host),
        SessionController(host),
        ComicInputController(host),
        ComicFlowController(host),
        NovelController(host),
        NovelMarksController(host),
        SheetsController(host),
        TranslationController(host),
        NovelTranslationController(host),
    )
