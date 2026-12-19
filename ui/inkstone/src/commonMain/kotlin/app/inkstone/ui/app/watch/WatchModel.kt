package app.inkstone.ui.app.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository

/** One episode of the list the player shows. */
public data class WatchEpisode(
    val id: String,
    val label: String,
    val season: Int?,
    val watched: Boolean,
)

public sealed interface WatchPhase {
    /** Waiting on the source; [words] say for what. */
    public data class Loading(
        val words: String,
    ) : WatchPhase

    public data object Ready : WatchPhase

    public data class Failed(
        val words: String,
    ) : WatchPhase
}

public data class WatchUi(
    val title: String = "",
    val cover: String? = null,
    val episodes: List<WatchEpisode> = emptyList(),
    val current: Int = -1,
    val streams: List<VideoStream> = emptyList(),
    val streamIndex: Int = -1,
    val phase: WatchPhase = WatchPhase.Loading("Finding streams"),
    /** Where to start the stream about to load, as a share of its length, once that length is known. */
    val resumeFraction: Float = 0f,
    /** Moves every time a stream should go into the player, so the screen loads it once. */
    val loadToken: Long = 0,
) {
    val episode: WatchEpisode? get() = episodes.getOrNull(current)
    val stream: VideoStream? get() = streams.getOrNull(streamIndex)
    val hasNext: Boolean get() = current in 0 until episodes.lastIndex
    val hasPrevious: Boolean get() = current > 0
}

/**
 * The watch screen's state: the title's episodes in watching order, the streams of the one playing, which server is on, and what
 * History knows. Streams come from the source's `getVideos`; a player page is opened with `openEmbed` only when it is the one
 * chosen. A stream that fails moves on to the next server by itself until none is left.
 */
public class WatchModel(
    private val start: ChapterRef,
    private val runtime: SourceRuntime,
    private val installed: InstalledSourceRepository,
    private val history: ReadingHistory,
    private val recorder: ReadingRecorder,
    private val marks: ReadMarks,
) : ViewModel() {
    private val series = start.series
    private val ui = MutableStateFlow(WatchUi())
    public val state: StateFlow<WatchUi> = ui.asStateFlow()

    private var client: SourceClient? = null
    private var chapters: List<SourceChapter> = emptyList()
    private var sourceLabel = ""
    private var incognito = false
    private val tried = mutableSetOf<Int>()
    private var markedWatched = false
    private var opening: Job? = null

    init {
        viewModelScope.launch { open() }
    }

    private suspend fun open() {
        val source = installed.get(series.sourceId)
        sourceLabel = source?.name ?: series.sourceId
        incognito = source?.alwaysIncognito ?: false
        val found =
            when (val got = runtime.clientFor(series.sourceId)) {
                is Outcome.Success -> got.value
                is Outcome.Failure -> return fail(words(got.error, "The source could not be opened."))
            }
        client = found
        (found.details(series.mangaId) as? Outcome.Success)?.value?.let { details ->
            ui.update { it.copy(title = details.title, cover = details.image) }
        }
        when (val list = found.chapters(series.mangaId)) {
            is Outcome.Success -> chapters = watchingOrder(list.value)
            is Outcome.Failure -> return fail(words(list.error, "The episode list did not load."))
        }
        val read = marks.observe(series).first().readChapterIds
        val index = chapters.indexOfFirst { it.id == start.chapterId }.coerceAtLeast(0)
        ui.update { s ->
            s.copy(
                episodes = chapters.mapIndexed { i, c -> WatchEpisode(c.id, c.labelAt(i), c.season, c.id in read) },
                current = if (chapters.isEmpty()) -1 else index,
            )
        }
        if (chapters.isEmpty()) return fail("This title has no episodes yet.")
        loadEpisode(index, resume = true)
    }

    /** Plays the episode at [index] of the list. */
    public fun chooseEpisode(index: Int) {
        if (index !in chapters.indices) return
        viewModelScope.launch { loadEpisode(index, resume = true) }
    }

    public fun next(): Unit = chooseEpisode(ui.value.current + 1)

    public fun previous(): Unit = chooseEpisode(ui.value.current - 1)

    /** Switches to the stream at [index] of this episode's list (another server or quality). */
    public fun chooseStream(index: Int) {
        tried.clear()
        startStream(index, keepPlace = true)
    }

    /** The stream playing stopped with an error: the next untried server is put on, or the episode fails when none is left. */
    public fun streamFailed(reason: String) {
        val s = ui.value
        tried += s.streamIndex
        val nextIndex = s.streams.indices.firstOrNull { it !in tried }
        if (nextIndex == null) {
            fail("No server played this episode. The last one said: $reason")
        } else {
            startStream(nextIndex, keepPlace = true)
        }
    }

    public fun retry() {
        val s = ui.value
        if (client == null || s.current < 0) {
            ui.value = WatchUi()
            viewModelScope.launch { open() }
        } else {
            viewModelScope.launch { loadEpisode(s.current, resume = true) }
        }
    }

    /** Records where the viewer is: History gets the episode, and it is marked watched once 90 percent has played. */
    public fun progress(fraction: Float) {
        val s = ui.value
        val chapter = chapters.getOrNull(s.current) ?: return
        viewModelScope.launch {
            recorder.record(
                ReadingSession(
                    series = series,
                    chapterId = chapter.id,
                    sourceLabel = sourceLabel,
                    title = s.title,
                    chapterLabel = chapter.labelAt(s.current),
                    chapterIndex = s.current,
                    chapterNumber = chapter.number.takeIf { it > 0 },
                    progressFraction = fraction.toDouble().coerceIn(0.0, 1.0),
                    isNovel = false,
                    coverUrl = s.cover,
                    sourceAlwaysIncognito = incognito,
                ),
            )
            if (fraction >= WATCHED_FROM && !markedWatched) {
                markedWatched = true
                marks.markRead(series, listOf(chapter.id))
                ui.update { u ->
                    u.copy(episodes = u.episodes.map { if (it.id == chapter.id) it.copy(watched = true) else it })
                }
            }
        }
    }

    /** The resume share was used; the next stream of the same episode starts where the player is. */
    public fun resumed() {
        ui.update { it.copy(resumeFraction = 0f) }
    }

    private suspend fun loadEpisode(
        index: Int,
        resume: Boolean,
    ) {
        opening?.cancel()
        val found = client ?: return
        val chapter = chapters.getOrNull(index) ?: return
        tried.clear()
        markedWatched = false
        ui.update {
            it.copy(current = index, streams = emptyList(), streamIndex = -1, phase = WatchPhase.Loading("Finding streams"))
        }
        val place =
            if (resume) {
                history.positionOf(ChapterRef(series, chapter.id))?.progressFraction?.toFloat() ?: 0f
            } else {
                0f
            }
        when (val got = found.videos(series.mangaId, chapter.id)) {
            is Outcome.Failure -> {
                fail(words(got.error, "The source sent no streams for this episode."))
            }

            is Outcome.Success -> {
                if (got.value.isEmpty()) return fail("The source sent no streams for this episode.")
                // A place past the end of the episode starts it again; one at the very start is no place.
                val startAt = place.takeIf { it in RESUME_FROM..<WATCHED_FROM } ?: 0f
                ui.update { it.copy(streams = got.value, resumeFraction = startAt) }
                startStream(0, keepPlace = false)
            }
        }
    }

    private fun startStream(
        index: Int,
        keepPlace: Boolean,
    ) {
        val s = ui.value
        val stream = s.streams.getOrNull(index) ?: return
        if (!stream.isPendingEmbed) {
            ui.update {
                it.copy(
                    streamIndex = index,
                    phase = WatchPhase.Ready,
                    loadToken = it.loadToken + 1,
                    resumeFraction = if (keepPlace) -1f else it.resumeFraction,
                )
            }
            return
        }
        // A player page: open it now that it is the one chosen, and put what it gave in its place.
        val found = client ?: return
        opening?.cancel()
        ui.update { it.copy(streamIndex = index, phase = WatchPhase.Loading("Opening ${serverName(stream, index)}")) }
        opening =
            viewModelScope.launch {
                when (val opened = found.openEmbed(stream)) {
                    is Outcome.Success -> {
                        if (opened.value.isEmpty()) {
                            streamFailed("the player page had no video.")
                        } else {
                            ui.update {
                                val list = it.streams.toMutableList()
                                list.removeAt(index)
                                list.addAll(index, opened.value)
                                it.copy(streams = list)
                            }
                            startStream(index, keepPlace)
                        }
                    }

                    is Outcome.Failure -> {
                        streamFailed(words(opened.error, "the player page did not open."))
                    }
                }
            }
    }

    private fun fail(words: String) {
        ui.update { it.copy(phase = WatchPhase.Failed(words)) }
    }

    public companion object {
        /** A share of an episode this far along counts as watched. */
        public const val WATCHED_FROM: Float = 0.9f
        private const val RESUME_FROM = 0.02f

        /** What a server is called in the list: its own name, else its quality, else its place. */
        public fun serverName(
            stream: VideoStream,
            index: Int,
        ): String = stream.server?.takeIf { it.isNotBlank() } ?: stream.label.takeIf { it.isNotBlank() } ?: "Server ${index + 1}"
    }
}

/**
 * Episodes in the order they are watched. Sources list newest first or first first; when nearly every episode carries a number the
 * list is sorted by season and number, otherwise a list that starts with its highest number is turned around.
 */
internal fun watchingOrder(list: List<SourceChapter>): List<SourceChapter> {
    if (list.size < 2) return list
    val numbered = list.count { it.number > 0 }
    if (numbered * NUMBERED_SHARE_DIVISOR >= list.size * NUMBERED_SHARE_NUMERATOR) {
        return list.sortedWith(compareBy<SourceChapter>({ it.season ?: 1 }, { it.number }))
    }
    return if (list.first().number > list.last().number) list.reversed() else list
}

private const val NUMBERED_SHARE_NUMERATOR = 4
private const val NUMBERED_SHARE_DIVISOR = 5

private fun words(
    error: AppError,
    fallback: String,
): String = error.message.takeIf { it.isNotBlank() } ?: fallback
