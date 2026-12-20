package moe.boundless.desktop.video

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import app.inkstone.ui.app.watch.InkVideo
import app.inkstone.ui.app.watch.InkVideoState
import app.inkstone.ui.app.watch.InkVideoTrack
import app.web.inkstone.desktop.video.VideoFrames
import com.sun.jna.Memory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.VideoStream
import moe.boundless.desktop.video.AvBridge.Companion.take
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * The watch screen's player on a Mac: AVPlayer through [AvBridge]. Subtitle files the source lists are fetched and drawn by the app,
 * since AVPlayer only shows the ones inside the stream. Track ids: "a:N" audio and "s:N" subtitles in the stream, "x:N" a file.
 */
internal class DesktopInkVideo(
    private val av: AvBridge,
    private val scope: CoroutineScope,
) : InkVideo,
    VideoFrames {
    private val handle = av.ink_av_create()
    private val mutable = MutableStateFlow(InkVideoState())
    override val state: StateFlow<InkVideoState> = mutable.asStateFlow()

    private var ticker: Job? = null
    private var files: List<Pair<String, List<Cue>>> = emptyList()
    private var fileShown: Int? = null
    private var subtitleJob: Job? = null
    private var stopped = false

    /** The words to show under the picture now, from a subtitle file. */
    override val cue = MutableStateFlow<String?>(null)

    // The frame buffer and the bitmap the surface draws, remade when the video's size changes.
    private var width = 0
    private var height = 0
    private var memory: Memory? = null
    private var bitmap: Bitmap? = null
    private var image: ImageBitmap? = null

    override fun load(
        stream: VideoStream,
        startMs: Long,
        title: String,
        episode: String,
    ) {
        mutable.value = InkVideoState(speed = mutable.value.speed, volume = mutable.value.volume)
        cue.value = null
        files = emptyList()
        fileShown = null
        val headers = stream.headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }
        av.ink_av_load(handle, stream.url, headers, startMs / MILLIS)
        av.ink_av_set_rate(handle, mutable.value.speed)
        av.ink_av_set_volume(handle, mutable.value.volume)
        fetchSubtitles(stream)
        startTicker()
    }

    override fun play() = av.ink_av_play(handle, mutable.value.speed)

    override fun pause() = av.ink_av_pause(handle)

    override fun seekTo(positionMs: Long) {
        av.ink_av_seek(handle, positionMs.coerceAtLeast(0) / MILLIS)
        read()
    }

    override fun setSpeed(speed: Float) {
        av.ink_av_set_rate(handle, speed)
        mutable.update { it.copy(speed = speed) }
    }

    override fun chooseSubtitle(id: String?) {
        fileShown = null
        cue.value = null
        when {
            id == null -> {
                av.ink_av_select(handle, KIND_TEXT, -1)
            }

            id.startsWith("x:") -> {
                av.ink_av_select(handle, KIND_TEXT, -1)
                fileShown = id.removePrefix("x:").toIntOrNull()
            }

            id.startsWith("s:") -> {
                av.ink_av_select(handle, KIND_TEXT, id.removePrefix("s:").toIntOrNull() ?: return)
            }
        }
        mutable.update { it.copy(subtitle = id) }
    }

    override fun chooseAudio(id: String) {
        av.ink_av_select(handle, KIND_AUDIO, id.removePrefix("a:").toIntOrNull() ?: return)
        mutable.update { it.copy(audioTrack = id) }
    }

    override val hasVolume: Boolean get() = true

    override fun setVolume(volume: Float) {
        av.ink_av_set_volume(handle, volume.coerceIn(0f, 1f))
        mutable.update { it.copy(volume = volume.coerceIn(0f, 1f)) }
    }

    override val canSendElsewhere: Boolean get() = true

    override fun pickScreen() = av.ink_av_pick_route(handle)

    override fun stop() {
        if (stopped) return
        stopped = true
        ticker?.cancel()
        subtitleJob?.cancel()
        av.ink_av_destroy(handle)
        memory?.close()
        bitmap?.close()
    }

    /** The newest frame, or the last one when no new frame is due. Called by the surface once a display frame. */
    override fun frame(): ImageBitmap? {
        if (stopped) return null
        val size = IntArray(2)
        if (av.ink_av_next(handle, size) != 1) return image
        val (w, h) = size[0] to size[1]
        if (w <= 0 || h <= 0) return image
        if (w != width || h != height) resize(w, h)
        val buffer = memory ?: return image
        if (av.ink_av_copy(handle, buffer, w, h) == 1) {
            bitmap?.installPixels(buffer.getByteArray(0, w * h * 4))
            bitmap?.notifyPixelsChanged()
        }
        return image
    }

    private fun resize(
        w: Int,
        h: Int,
    ) {
        memory?.close()
        bitmap?.close()
        width = w
        height = h
        memory = Memory(w.toLong() * h * 4)
        bitmap =
            Bitmap().also {
                it.allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE))
            }
        image = bitmap?.asComposeImageBitmap()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker =
            scope.launch {
                while (isActive) {
                    read()
                    delay(TICK_MS)
                }
            }
    }

    private fun read() {
        if (stopped) return
        val out = DoubleArray(STATE_FIELDS)
        av.ink_av_state(handle, out)
        val position = (out[0] * MILLIS).toLong()
        val failed = out[6] == 1.0
        val error = if (failed) av.take(av.ink_av_error(handle))?.let { "it stopped ($it)." } ?: "it stopped." else null
        val inStream = tracks(KIND_TEXT, "s:")
        val audio = tracks(KIND_AUDIO, "a:")
        mutable.update {
            it.copy(
                positionMs = position,
                durationMs = (out[1] * MILLIS).toLong(),
                bufferedMs = (out[2] * MILLIS).toLong(),
                playing = out[3] == 1.0,
                buffering = out[4] == 1.0 && !failed,
                ended = out[5] == 1.0,
                error = error,
                subtitles = inStream.first + files.mapIndexed { i, (label, _) -> InkVideoTrack("x:$i", label) },
                subtitle = fileShown?.let { n -> "x:$n" } ?: inStream.second,
                audio = audio.first,
                audioTrack = audio.second,
                elsewhere = out[7] == 1.0,
                volume = out[8].toFloat(),
            )
        }
        cue.value = fileShown?.let { files.getOrNull(it) }?.let { SubtitleCues.at(it.second, position) }
    }

    private fun tracks(
        kind: Int,
        prefix: String,
    ): Pair<List<InkVideoTrack>, String?> {
        val lines =
            av
                .take(av.ink_av_tracks(handle, kind))
                .orEmpty()
                .lines()
                .filter { it.isNotBlank() }
        val list = lines.mapIndexed { i, line -> InkVideoTrack("$prefix$i", line.removePrefix("*")) }
        val chosen = lines.indexOfFirst { it.startsWith("*") }.takeIf { it >= 0 }?.let { "$prefix$it" }
        return list to chosen
    }

    // Files are fetched with the stream's own headers, as the phones do. The first English one, else the first, is shown.
    private fun fetchSubtitles(stream: VideoStream) {
        subtitleJob?.cancel()
        if (stream.subtitles.isEmpty()) return
        subtitleJob =
            scope.launch {
                val loaded =
                    withContext(Dispatchers.IO) {
                        stream.subtitles.mapNotNull { sub ->
                            runCatching {
                                val request = HttpRequest.newBuilder(URI(sub.url)).timeout(Duration.ofSeconds(FETCH_SECONDS))
                                stream.headers.forEach { (k, v) -> runCatching { request.header(k, v) } }
                                val body = client.send(request.build(), HttpResponse.BodyHandlers.ofString()).body()
                                sub.label.ifBlank { sub.language } to SubtitleCues.parse(body, sub.offsetMillis.toLong())
                            }.getOrNull()?.takeIf { it.second.isNotEmpty() }
                        }
                    }
                files = loaded
                if (fileShown == null && loaded.isNotEmpty()) {
                    val english = loaded.indexOfFirst { it.first.contains("english", ignoreCase = true) }
                    fileShown = if (english >= 0) english else 0
                }
            }
    }

    private companion object {
        const val MILLIS = 1000.0
        const val TICK_MS = 100L
        const val STATE_FIELDS = 9
        const val KIND_AUDIO = 0
        const val KIND_TEXT = 1
        const val FETCH_SECONDS = 15L

        val client: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
    }
}
