package moe.boundless.desktop.video.cast

import app.inkstone.ui.app.watch.InkScreen
import app.inkstone.ui.app.watch.InkVideo
import app.inkstone.ui.app.watch.InkVideoState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.boundless.core.model.VideoStream
import java.net.http.HttpClient
import java.time.Duration

/**
 * The desktop player with TVs added: it plays on this computer through [local] (AVPlayer on a Mac, libmpv on Windows and Linux)
 * until a TV is chosen, then the TV plays and the same controls drive it. Where there is no local player the TV is the only way to
 * watch, and [missing] says what would bring one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CastingInkVideo(
    val local: InkVideo?,
    private val scope: CoroutineScope,
    private val missing: String? = null,
) : InkVideo {
    private val http =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    private val relay = CastRelay(http)
    private val found = MutableStateFlow<List<InkScreen>>(emptyList())
    private var renderers = emptyMap<String, Renderer>()
    private val remote = MutableStateFlow(alone())
    private val casting = MutableStateFlow(false)
    private var target: DlnaRenderer? = null
    private var loaded: Loaded? = null
    private var poll: Job? = null

    private data class Loaded(
        val stream: VideoStream,
        val startMs: Long,
        val title: String,
        val episode: String,
    )

    override val state: StateFlow<InkVideoState> =
        casting
            .flatMapLatest { on -> if (on || local == null) remote else local.state }
            .stateIn(scope, SharingStarted.Eagerly, if (local == null) remote.value else local.state.value)

    override fun load(
        stream: VideoStream,
        startMs: Long,
        title: String,
        episode: String,
    ) {
        loaded = Loaded(stream, startMs, title, episode)
        val tv = target
        when {
            tv != null -> cast(tv, startMs)
            local != null -> local.load(stream, startMs, title, episode)
            else -> remote.value = alone()
        }
    }

    override fun play() = onTvOrHere({ it.play() }) { local?.play() }

    override fun pause() = onTvOrHere({ it.pause() }) { local?.pause() }

    override fun seekTo(positionMs: Long) {
        remote.update { it.copy(positionMs = positionMs) }
        onTvOrHere({ it.seek(positionMs) }) { local?.seekTo(positionMs) }
    }

    override fun setSpeed(speed: Float) {
        // A TV plays at its own speed.
        if (target == null) local?.setSpeed(speed)
    }

    override fun chooseSubtitle(id: String?) {
        if (target == null) local?.chooseSubtitle(id)
    }

    override fun chooseAudio(id: String) {
        if (target == null) local?.chooseAudio(id)
    }

    override val hasVolume: Boolean get() = local?.hasVolume == true

    override fun setVolume(volume: Float) {
        if (target == null) local?.setVolume(volume)
    }

    override val canSendElsewhere: Boolean get() = true

    override fun pickScreen() {
        local?.pickScreen()
    }

    override val hasSystemPicker: Boolean get() = local?.canSendElsewhere == true

    override val screens: StateFlow<List<InkScreen>> = found.asStateFlow()

    override fun findScreens() {
        scope.launch(Dispatchers.IO) {
            val list = runCatching { DlnaDiscovery.search(http) }.getOrDefault(emptyList())
            renderers = renderers + list.associateBy { it.id }
            found.value = renderers.values.map { InkScreen(it.id, it.name) }.sortedBy { it.name.lowercase() }
        }
    }

    override fun sendTo(screen: InkScreen?) {
        val from = state.value.positionMs
        if (screen == null) {
            val tv = target ?: return
            target = null
            poll?.cancel()
            casting.value = false
            scope.launch(Dispatchers.IO) { runCatching { tv.stop() } }
            val now = loaded ?: return
            if (local != null) {
                local.load(now.stream, from, now.title, now.episode)
            } else {
                remote.value = alone()
            }
            return
        }
        val renderer = renderers[screen.id] ?: return
        local?.pause()
        val tv = DlnaRenderer(renderer, http)
        target = tv
        casting.value = true
        cast(tv, from)
    }

    override fun stop() {
        poll?.cancel()
        target?.let { tv -> scope.launch(Dispatchers.IO) { runCatching { tv.stop() } } }
        local?.stop()
    }

    /** Hands the loaded episode to [tv] from [fromMs] and follows what it does. */
    private fun cast(
        tv: DlnaRenderer,
        fromMs: Long,
    ) {
        val now = loaded ?: return
        poll?.cancel()
        remote.value =
            InkVideoState(
                playing = false,
                buffering = true,
                positionMs = fromMs,
                durationMs = state.value.durationMs,
                elsewhere = true,
                elsewhereName = tv.renderer.name,
            )
        poll =
            scope.launch(Dispatchers.IO) {
                try {
                    val address = relay.addressFor(now.stream.url, now.stream.headers, tv.renderer.control.host)
                    tv.open(address, listOf(now.title, now.episode).filter { it.isNotBlank() }.joinToString(" · "), mimeOf(now.stream.url))
                    tv.play()
                    // A TV takes a seek only once it plays, so the start point waits for that.
                    if (fromMs > 5_000) {
                        repeat(20) {
                            if (runCatching { tv.status().state }.getOrNull() == "PLAYING") return@repeat
                            delay(500)
                        }
                        runCatching { tv.seek(fromMs) }
                    }
                    follow(tv)
                } catch (e: Exception) {
                    remote.update {
                        it.copy(
                            buffering = false,
                            playing = false,
                            error = "${tv.renderer.name} did not play it: ${e.message.orEmpty()}",
                        )
                    }
                }
            }
    }

    private suspend fun follow(tv: DlnaRenderer) {
        var played = false
        while (scope.isActive && target === tv) {
            val status = runCatching { tv.status() }.getOrNull()
            if (status != null) {
                if (status.state == "PLAYING") played = true
                val ended = played && status.state == "STOPPED"
                remote.update {
                    it.copy(
                        playing = status.state == "PLAYING",
                        buffering = status.state == "TRANSITIONING",
                        positionMs = if (status.positionMs > 0) status.positionMs else it.positionMs,
                        durationMs = if (status.durationMs > 0) status.durationMs else it.durationMs,
                        ended = ended,
                        error = null,
                    )
                }
                if (ended) return
            }
            delay(1_000)
        }
    }

    private fun onTvOrHere(
        tvAction: (DlnaRenderer) -> Unit,
        here: () -> Unit,
    ) {
        val tv = target
        if (tv == null) {
            here()
        } else {
            scope.launch(Dispatchers.IO) {
                runCatching { tvAction(tv) }.onFailure { e ->
                    remote.update { s -> s.copy(error = e.message) }
                }
            }
        }
    }

    fun close() {
        poll?.cancel()
        relay.close()
        (local as? AutoCloseable)?.close()
    }

    /** The state with no TV chosen: nothing, or the TV choice where this computer has no player. */
    private fun alone() = InkVideoState(buffering = false, needsScreen = local == null, missingPlayer = missing?.takeIf { local == null })

    private companion object {
        fun mimeOf(url: String): String {
            val path = url.substringBefore('?').lowercase()
            return when {
                path.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
                path.endsWith(".webm") -> "video/webm"
                path.endsWith(".mkv") -> "video/x-matroska"
                else -> "video/mp4"
            }
        }
    }
}
