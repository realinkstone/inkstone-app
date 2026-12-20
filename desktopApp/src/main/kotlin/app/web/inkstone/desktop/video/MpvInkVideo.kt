package app.web.inkstone.desktop.video

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import app.inkstone.ui.app.watch.InkVideo
import app.inkstone.ui.app.watch.InkVideoState
import app.inkstone.ui.app.watch.InkVideoTrack
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.boundless.core.model.VideoStream
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The watch screen's player through libmpv, on Windows and Linux (and on a Mac when asked). mpv decodes and draws each frame
 * into memory with its software renderer; the surface copies the newest one into a Skia bitmap, so the app's controls stay drawn
 * over the picture. Three threads of its own: one sends the app's calls to mpv, one reads mpv's events, one renders frames.
 * The window's thread never calls mpv. Track ids: "a:N" and "s:N", where N is mpv's own track id.
 */
internal class MpvInkVideo(
    private val mpv: LibMpv,
    private val extraOptions: Map<String, String> = emptyMap(),
) : InkVideo,
    VideoFrames,
    AutoCloseable {
    private val mutable = MutableStateFlow(InkVideoState(buffering = false))
    override val state: StateFlow<InkVideoState> = mutable.asStateFlow()
    override val cue: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()

    private val control =
        Executors.newSingleThreadExecutor { task -> Thread(task, "Inkstone video").apply { isDaemon = true } }

    @Volatile private var closed = false

    // Owned by the control thread.
    private var core: Core? = null
    private var generation = 0
    private var subtitleFiles = mutableListOf<SubtitleFile>()
    private var addedFiles = 0

    private class Core(
        val handle: Pointer,
        val render: Pointer,
        val events: Thread,
        val renderer: Thread,
        // Held so the collector cannot take the callback while mpv may still call it.
        val callback: LibMpv.UpdateCallback,
    )

    private class SubtitleFile(
        val path: Path,
        val label: String,
        val language: String,
        val select: Boolean,
    )

    // What the event thread knows, published to [state] after each event.
    @Volatile private var fileLoaded = false

    @Volatile private var loadPending = false
    private var position = 0.0
    private var duration = 0.0
    private var paused = false
    private var waitingForCache = false
    private var atEnd = false
    private var cacheEnd = 0.0
    private var seeking = false
    private var idle = true
    private var opening = false
    private var volume = 100.0
    private var speed = 1.0
    private var lastError: String? = null
    private var failure: String? = null
    private var subtitles = emptyList<InkVideoTrack>()
    private var subtitle: String? = null
    private var audio = emptyList<InkVideoTrack>()
    private var audioTrack: String? = null
    private var delayShown = 0.0

    /** Offsets and labels of the files the app added, by the path or address mpv reports for them. */
    private val offsets = ConcurrentHashMap<String, Int>()
    private val labels = ConcurrentHashMap<String, String>()

    // Frames: the render thread draws into [work], then swaps it with [ready] under [frames]. The window copies [ready] out.
    private val frames = Any()
    private val wake = Semaphore(0)
    private val redraw = AtomicBoolean(false)

    @Volatile private var stopRendering = false

    @Volatile private var stopEvents = false

    @Volatile private var videoWidth = 0

    @Volatile private var videoHeight = 0

    @Volatile private var viewPixels = 0
    private var work: FrameBuffer? = null
    private var ready: FrameBuffer? = null
    private var serial = 0L

    /** How many frames mpv has drawn since the player started. */
    @Volatile var framesDrawn = 0L
        private set

    // The window's side of the frames.
    private var shown = -1L
    private var width = 0
    private var height = 0
    private var bytes = ByteArray(0)
    private var bitmap: Bitmap? = null
    private var image: ImageBitmap? = null

    private class FrameBuffer(
        val w: Int,
        val h: Int,
    ) {
        // mpv asks for 64 byte alignment of the pixels for its fast paths.
        private val raw = Memory(w.toLong() * h * BYTES_PER_PIXEL + ALIGN)
        val pixels: Memory = raw.align(ALIGN)

        fun free() = raw.close()
    }

    override fun load(
        stream: VideoStream,
        startMs: Long,
        title: String,
        episode: String,
    ) {
        loadPending = true
        mutable.update {
            InkVideoState(buffering = true, speed = it.speed, volume = it.volume, positionMs = startMs.coerceAtLeast(0))
        }
        post {
            val c = start() ?: return@post
            generation++
            forgetSubtitleFiles()
            offsets.clear()
            labels.clear()
            val headers = stream.headers

            fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            command(c, "set", "start", if (startMs > 0) seconds(startMs) else "none")
            // The agent and the referrer have options of their own; mpv would send its own agent beside one given as a header.
            command(c, "set", "user-agent", header("User-Agent") ?: BROWSER_AGENT)
            command(c, "set", "referrer", header("Referer").orEmpty())
            command(c, "change-list", "http-header-fields", "clr", "")
            headers
                .filterKeys { !it.equals("User-Agent", ignoreCase = true) && !it.equals("Referer", ignoreCase = true) }
                .forEach { (name, value) -> command(c, "change-list", "http-header-fields", "append", "$name: $value") }
            command(c, "change-list", "audio-files", "clr", "")
            stream.audio.forEach { extra ->
                labels[extra.url] = extra.label.ifBlank { extra.language }
                command(c, "change-list", "audio-files", "append", extra.url)
            }
            command(c, "set", "pause", "no")
            command(c, "loadfile", stream.url, "replace")
            fetchSubtitles(stream, generation)
        }
    }

    override fun play() = post { core?.let { command(it, "set", "pause", "no") } }

    override fun pause() = post { core?.let { command(it, "set", "pause", "yes") } }

    override fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0)
        mutable.update { it.copy(positionMs = target, ended = false) }
        post { core?.let { command(it, "seek", seconds(target), "absolute") } }
    }

    override fun setSpeed(speed: Float) {
        mutable.update { it.copy(speed = speed) }
        post { core?.let { command(it, "set", "speed", speed.toString()) } }
    }

    override fun chooseSubtitle(id: String?) {
        mutable.update { it.copy(subtitle = id) }
        val value = id?.removePrefix("s:") ?: "no"
        post { core?.let { command(it, "set", "sid", value) } }
    }

    override fun chooseAudio(id: String) {
        mutable.update { it.copy(audioTrack = id) }
        post { core?.let { command(it, "set", "aid", id.removePrefix("a:")) } }
    }

    override val hasVolume: Boolean get() = true

    override fun setVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        mutable.update { it.copy(volume = v) }
        post { core?.let { command(it, "set", "volume", (v * FULL_VOLUME).toString()) } }
    }

    override fun stop() {
        loadPending = false
        mutable.update { InkVideoState(buffering = false, speed = it.speed, volume = it.volume) }
        synchronized(frames) {
            ready = null
            serial++
        }
        post {
            generation++
            core?.let { command(it, "stop") }
            forgetSubtitleFiles()
        }
    }

    /** Ends the player for good: mpv and its threads stop and every buffer is freed. */
    override fun close() {
        if (closed) return
        closed = true
        runCatching { control.execute(::shutDown) }
        control.shutdown()
        bitmap?.close()
        bitmap = null
        image = null
    }

    override fun viewWidth(px: Int) {
        val bucket = if (px <= 0) 0 else ((px + VIEW_STEP - 1) / VIEW_STEP) * VIEW_STEP
        if (bucket != viewPixels) {
            viewPixels = bucket
            redraw.set(true)
            wake.release()
        }
    }

    override fun frame(): ImageBitmap? {
        if (closed) return null
        synchronized(frames) {
            val buffer = ready ?: return null
            if (serial == shown) return image
            shown = serial
            if (buffer.w != width || buffer.h != height) resize(buffer.w, buffer.h)
            buffer.pixels.read(0, bytes, 0, bytes.size)
        }
        bitmap?.installPixels(bytes)
        bitmap?.notifyPixelsChanged()
        return image
    }

    /** A copy of the newest frame as rgb0 bytes, with its width and height, for the smoke check. */
    fun snapshot(): Triple<Int, Int, ByteArray>? =
        synchronized(frames) {
            val buffer = ready ?: return null
            Triple(buffer.w, buffer.h, buffer.pixels.getByteArray(0, buffer.w * buffer.h * BYTES_PER_PIXEL))
        }

    // rgb0 frames: R, G, B and a byte Skia does not read.
    private fun resize(
        w: Int,
        h: Int,
    ) {
        bitmap?.close()
        width = w
        height = h
        bytes = ByteArray(w * h * BYTES_PER_PIXEL)
        bitmap = Bitmap().also { it.allocPixels(ImageInfo(w, h, ColorType.RGB_888X, ColorAlphaType.OPAQUE)) }
        image = bitmap?.asComposeImageBitmap()
    }

    private fun post(task: () -> Unit) {
        if (closed) return
        try {
            control.execute {
                runCatching(task).onFailure { System.err.println("The video player failed: ${it.message}") }
            }
        } catch (_: RejectedExecutionException) {
            // Closed meanwhile.
        }
    }

    private fun command(
        c: Core,
        vararg args: String,
    ) {
        mpv.mpv_command_async(c.handle, 0, arrayOf<String?>(*args, null))
    }

    /** Starts mpv on the first load. Null when it would not start; the state then says why. */
    private fun start(): Core? {
        core?.let { return it }
        if (closed) return null
        LibMpv.useCNumbers()
        val handle = mpv.mpv_create() ?: return failed("mpv did not start")
        // An older libmpv may not know every option; one it rejects is left at its default.
        (OPTIONS + extraOptions).forEach { (name, value) -> mpv.mpv_set_option_string(handle, name, value) }
        val init = mpv.mpv_initialize(handle)
        if (init < 0) {
            mpv.mpv_terminate_destroy(handle)
            return failed("mpv did not start (${mpv.mpv_error_string(init)})")
        }
        mpv.mpv_request_log_messages(handle, "error")
        OBSERVED.forEachIndexed { i, (name, format) -> mpv.mpv_observe_property(handle, i + 1L, name, format) }

        val apiType = Memory(3).apply { setString(0, "sw", "ASCII") }
        val params = renderParams(listOf(LibMpv.RENDER_API_TYPE to apiType))
        val out = PointerByReference()
        val rc = mpv.mpv_render_context_create(out, handle, params)
        apiType.close()
        params.close()
        val render = out.value
        if (rc < 0 || render == null) {
            mpv.mpv_terminate_destroy(handle)
            return failed("mpv could not draw frames here (${mpv.mpv_error_string(rc)})")
        }
        val callback =
            object : LibMpv.UpdateCallback {
                override fun invoke(ctx: Pointer?) = wake.release()
            }
        mpv.mpv_render_context_set_update_callback(render, callback, null)
        val events = Thread({ eventLoop(handle) }, "Inkstone video events").apply { isDaemon = true }
        val renderer = Thread({ renderLoop(render) }, "Inkstone video frames").apply { isDaemon = true }
        val c = Core(handle, render, events, renderer, callback)
        core = c
        events.start()
        renderer.start()
        return c
    }

    private fun failed(why: String): Core? {
        mutable.update { it.copy(buffering = false, playing = false, error = why) }
        return null
    }

    private fun shutDown() {
        val c = core ?: return
        core = null
        stopRendering = true
        wake.release()
        c.renderer.join(JOIN_MS)
        if (!c.renderer.isAlive) {
            mpv.mpv_render_context_set_update_callback(c.render, null, null)
            mpv.mpv_render_context_free(c.render)
        }
        stopEvents = true
        mpv.mpv_wakeup(c.handle)
        c.events.join(JOIN_MS)
        if (!c.events.isAlive && !c.renderer.isAlive) mpv.mpv_terminate_destroy(c.handle)
        // A render thread that never came back may still write to its buffers, so they are left to the collector then.
        if (!c.renderer.isAlive) {
            synchronized(frames) {
                work?.free()
                ready?.free()
                work = null
                ready = null
            }
        }
        forgetSubtitleFiles()
    }

    // ---- frames ----

    private fun renderLoop(render: Pointer) {
        val size = Memory(8)
        val stride = Memory(8)
        val format = Memory(5).apply { setString(0, "rgb0", "ASCII") }
        try {
            while (!stopRendering) {
                wake.tryAcquire(WAKE_MS, TimeUnit.MILLISECONDS)
                wake.drainPermits()
                if (stopRendering) break
                val flags = mpv.mpv_render_context_update(render)
                val again = redraw.getAndSet(false)
                if (flags and LibMpv.UPDATE_FRAME == 0L && !again) continue
                val (w, h) = targetSize() ?: continue
                val buffer = work?.takeIf { it.w == w && it.h == h } ?: FrameBuffer(w, h).also { work?.free() }
                work = buffer
                size.setInt(0, w)
                size.setInt(4, h)
                stride.setLong(0, w.toLong() * BYTES_PER_PIXEL)
                val params =
                    renderParams(
                        listOf(
                            LibMpv.RENDER_SW_SIZE to size,
                            LibMpv.RENDER_SW_FORMAT to format,
                            LibMpv.RENDER_SW_STRIDE to stride,
                            LibMpv.RENDER_SW_POINTER to buffer.pixels,
                        ),
                    )
                val rc = mpv.mpv_render_context_render(render, params)
                params.close()
                if (rc < 0) continue
                synchronized(frames) {
                    work = ready
                    ready = buffer
                    serial++
                }
                framesDrawn++
            }
        } finally {
            size.close()
            stride.close()
            format.close()
        }
    }

    /** The size to draw at: the video's own, no wider than the surface or [MAX_WIDTH], in steps of 16 pixels. */
    private fun targetSize(): Pair<Int, Int>? {
        val vw = videoWidth
        val vh = videoHeight
        if (vw <= 0 || vh <= 0) return null
        val limit = viewPixels.takeIf { it > 0 }?.coerceAtMost(MAX_WIDTH) ?: MAX_WIDTH
        val w = (minOf(vw, limit) / WIDTH_STEP * WIDTH_STEP).coerceAtLeast(WIDTH_STEP)
        val h = Math.round(vh.toDouble() * w / vw).toInt().coerceAtLeast(1)
        return w to h
    }

    // ---- events ----

    private fun eventLoop(handle: Pointer) {
        while (!stopEvents) {
            val event = mpv.mpv_wait_event(handle, -1.0)
            val id = event.getInt(0)
            if (id == LibMpv.EVENT_SHUTDOWN || stopEvents) break
            if (id == LibMpv.EVENT_NONE) continue
            runCatching { onEvent(handle, id, event) }
                .onFailure { System.err.println("A video event failed: ${it.message}") }
        }
    }

    // struct mpv_event on a 64 bit build: event_id at 0, error at 4, reply_userdata at 8, data at 16.
    private fun onEvent(
        handle: Pointer,
        id: Int,
        event: Pointer,
    ) {
        val data = event.getPointer(16)
        when (id) {
            LibMpv.EVENT_PROPERTY_CHANGE -> {
                if (data != null) onProperty(handle, event.getLong(8).toInt(), data)
            }

            LibMpv.EVENT_LOG_MESSAGE -> {
                // mpv_event_log_message: prefix at 0, level at 8, text at 16.
                if (data != null) {
                    val prefix = data.getPointer(0)?.getString(0, "UTF-8").orEmpty()
                    val text =
                        data
                            .getPointer(16)
                            ?.getString(0, "UTF-8")
                            ?.trim()
                            .orEmpty()
                    if (text.isNotEmpty()) lastError = if (prefix.isNotEmpty()) "$prefix: $text" else text
                }
            }

            LibMpv.EVENT_START_FILE -> {
                loadPending = false
                fileLoaded = false
                opening = true
                atEnd = false
                failure = null
                lastError = null
            }

            LibMpv.EVENT_FILE_LOADED -> {
                fileLoaded = true
                post { addSubtitleFiles() }
            }

            LibMpv.EVENT_PLAYBACK_RESTART -> {
                opening = false
            }

            LibMpv.EVENT_END_FILE -> {
                // mpv_event_end_file: reason at 0, error at 4.
                opening = false
                fileLoaded = false
                if (data != null && data.getInt(0) == LibMpv.END_ERROR) {
                    val why = lastError ?: mpv.mpv_error_string(data.getInt(4))
                    failure = if (why.isNullOrBlank()) "it stopped." else "it stopped ($why)."
                }
            }
        }
        publish()
    }

    // mpv_event_property: name at 0, format at 8, data at 16.
    private fun onProperty(
        handle: Pointer,
        index: Int,
        property: Pointer,
    ) {
        val (name, _) = OBSERVED.getOrNull(index - 1) ?: return
        val format = property.getInt(8)
        val value = property.getPointer(16)

        fun double() = if (format == LibMpv.FORMAT_DOUBLE && value != null) value.getDouble(0) else 0.0

        fun flag() = format == LibMpv.FORMAT_FLAG && value != null && value.getInt(0) != 0

        fun long() = if (format == LibMpv.FORMAT_INT64 && value != null) value.getLong(0) else 0L
        when (name) {
            "time-pos" -> {
                position = double()
            }

            "duration" -> {
                duration = double()
            }

            "pause" -> {
                paused = flag()
            }

            "paused-for-cache" -> {
                waitingForCache = flag()
            }

            "eof-reached" -> {
                atEnd = flag()
            }

            "demuxer-cache-time" -> {
                cacheEnd = double()
            }

            "seeking" -> {
                seeking = flag()
            }

            "idle-active" -> {
                idle = flag()
            }

            "volume" -> {
                if (format == LibMpv.FORMAT_DOUBLE) volume = double()
            }

            "speed" -> {
                if (format == LibMpv.FORMAT_DOUBLE) speed = double()
            }

            "dwidth", "dheight" -> {
                if (name == "dwidth") videoWidth = long().toInt() else videoHeight = long().toInt()
                redraw.set(true)
                wake.release()
            }

            "track-list/count", "aid", "sid" -> {
                readTracks(handle)
            }
        }
    }

    private fun publish() {
        val loading = loadPending || opening
        mutable.update {
            it.copy(
                playing = !paused && !idle && !atEnd && !loading,
                buffering = failure == null && (loading || ((waitingForCache || seeking) && !idle)),
                positionMs = if (loading && position <= 0.0) it.positionMs else (position * MILLIS).toLong(),
                durationMs = (duration * MILLIS).toLong(),
                bufferedMs = (cacheEnd * MILLIS).toLong(),
                ended = atEnd && !idle,
                error = failure,
                speed = speed.toFloat(),
                volume = (volume / FULL_VOLUME).toFloat().coerceIn(0f, 1f),
                subtitles = subtitles,
                subtitle = subtitle,
                audio = audio,
                audioTrack = audioTrack,
            )
        }
    }

    private fun text(
        handle: Pointer,
        name: String,
    ): String? {
        val p = mpv.mpv_get_property_string(handle, name) ?: return null
        return try {
            p.getString(0, "UTF-8")
        } finally {
            mpv.mpv_free(p)
        }
    }

    private fun readTracks(handle: Pointer) {
        val count = text(handle, "track-list/count")?.toIntOrNull() ?: 0
        val subs = mutableListOf<InkVideoTrack>()
        val sound = mutableListOf<InkVideoTrack>()
        var sub: String? = null
        var sound1: String? = null
        var subFile: String? = null
        for (i in 0 until count) {
            val at = "track-list/$i/"
            val type = text(handle, at + "type")
            if (type != "sub" && type != "audio") continue
            val id = text(handle, at + "id") ?: continue
            val file = text(handle, at + "external-filename")
            val label =
                trackLabel(
                    file?.let { labels[it] } ?: text(handle, at + "title"),
                    text(handle, at + "lang"),
                    id,
                )
            val selected = text(handle, at + "selected") == "yes"
            if (type == "sub") {
                subs += InkVideoTrack("s:$id", label)
                if (selected && sub == null) {
                    sub = "s:$id"
                    subFile = file
                }
            } else {
                sound += InkVideoTrack("a:$id", label)
                if (selected && sound1 == null) sound1 = "a:$id"
            }
        }
        subtitles = subs
        subtitle = sub
        audio = sound
        audioTrack = sound1
        // mpv has one subtitle delay, so it follows the file shown.
        val delay = (subFile?.let { offsets[it] } ?: 0) / MILLIS
        if (delay != delayShown) {
            delayShown = delay
            mpv.mpv_command_async(handle, 0, arrayOf("set", "sub-delay", delay.toString(), null))
        }
    }

    // ---- subtitle files ----

    // Files are fetched with the stream's own headers, as the phones do, and handed to mpv once the stream has loaded.
    private fun fetchSubtitles(
        stream: VideoStream,
        forLoad: Int,
    ) {
        if (stream.subtitles.isEmpty()) return
        val english = stream.subtitles.indexOfFirst { it.label.contains("english", true) || it.language.startsWith("en", true) }
        val chosen = if (english >= 0) english else 0
        Thread({
            val files =
                stream.subtitles.mapIndexedNotNull { i, sub ->
                    runCatching {
                        val request = HttpRequest.newBuilder(URI(sub.url)).timeout(Duration.ofSeconds(FETCH_SECONDS))
                        stream.headers.forEach { (k, v) -> runCatching { request.header(k, v) } }
                        val body = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray())
                        check(body.statusCode() in 200..299) { "HTTP ${body.statusCode()}" }
                        val ext = (sub.format ?: sub.url.substringBefore('?').substringAfterLast('.', "vtt")).lowercase().take(4)
                        val path = Files.createTempFile("inkstone-sub", ".$ext")
                        path.toFile().deleteOnExit()
                        Files.write(path, body.body())
                        offsets[path.toString()] = sub.offsetMillis
                        SubtitleFile(path, sub.label.ifBlank { sub.language }, sub.language, i == chosen)
                    }.getOrNull()
                }
            post {
                if (forLoad != generation) {
                    files.forEach { runCatching { Files.deleteIfExists(it.path) } }
                    return@post
                }
                subtitleFiles += files
                if (fileLoaded) addSubtitleFiles()
            }
        }, "Inkstone subtitles").apply { isDaemon = true }.start()
    }

    private fun addSubtitleFiles() {
        val c = core ?: return
        if (!fileLoaded) return
        subtitleFiles.drop(addedFiles).forEach { file ->
            labels[file.path.toString()] = file.label
            command(c, "sub-add", file.path.toString(), if (file.select) "select" else "auto", file.label, file.language)
        }
        addedFiles = subtitleFiles.size
    }

    private fun forgetSubtitleFiles() {
        subtitleFiles.forEach { runCatching { Files.deleteIfExists(it.path) } }
        subtitleFiles = mutableListOf()
        addedFiles = 0
    }

    companion object {
        private const val MILLIS = 1000.0
        private const val FULL_VOLUME = 100.0
        private const val BYTES_PER_PIXEL = 4
        private const val ALIGN = 64
        private const val MAX_WIDTH = 1920
        private const val WIDTH_STEP = 16
        private const val VIEW_STEP = 320
        private const val WAKE_MS = 250L
        private const val JOIN_MS = 5_000L
        private const val FETCH_SECONDS = 15L

        // A desktop browser's agent, for streams whose source names none: some servers turn mpv's own away.
        private const val BROWSER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val OPTIONS =
            linkedMapOf(
                // Frames go to the render API, which draws them in software here.
                "vo" to "libmpv",
                "hwdec" to "auto-copy-safe",
                "config" to "no",
                "terminal" to "no",
                "osc" to "no",
                "input-default-bindings" to "no",
                "input-vo-keyboard" to "no",
                "ytdl" to "no",
                "idle" to "yes",
                "keep-open" to "yes",
                "cache" to "yes",
                "demuxer-max-bytes" to "150MiB",
                "demuxer-max-back-bytes" to "50MiB",
                "network-timeout" to "30",
                "slang" to "en,eng",
                "audio-client-name" to "Inkstone",
            )

        /** Properties the event thread follows, in the order of their reply ids (index + 1). */
        private val OBSERVED =
            listOf(
                "time-pos" to LibMpv.FORMAT_DOUBLE,
                "duration" to LibMpv.FORMAT_DOUBLE,
                "pause" to LibMpv.FORMAT_FLAG,
                "paused-for-cache" to LibMpv.FORMAT_FLAG,
                "eof-reached" to LibMpv.FORMAT_FLAG,
                "demuxer-cache-time" to LibMpv.FORMAT_DOUBLE,
                "seeking" to LibMpv.FORMAT_FLAG,
                "idle-active" to LibMpv.FORMAT_FLAG,
                "volume" to LibMpv.FORMAT_DOUBLE,
                "speed" to LibMpv.FORMAT_DOUBLE,
                "dwidth" to LibMpv.FORMAT_INT64,
                "dheight" to LibMpv.FORMAT_INT64,
                "track-list/count" to LibMpv.FORMAT_INT64,
                "aid" to LibMpv.FORMAT_STRING,
                "sid" to LibMpv.FORMAT_STRING,
            )

        private val client: HttpClient =
            HttpClient
                .newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(FETCH_SECONDS))
                .build()

        private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.3f", ms / MILLIS)

        /** An array of struct mpv_render_param { int type; void *data; } ending with type 0. */
        private fun renderParams(entries: List<Pair<Int, Pointer>>): Memory {
            val slot = 2L * com.sun.jna.Native.POINTER_SIZE
            val memory = Memory(slot * (entries.size + 1))
            memory.clear()
            entries.forEachIndexed { i, (type, data) ->
                memory.setInt(i * slot, type)
                memory.setPointer(i * slot + com.sun.jna.Native.POINTER_SIZE, data)
            }
            return memory
        }

        private fun trackLabel(
            title: String?,
            lang: String?,
            id: String,
        ): String {
            val language =
                lang
                    ?.takeIf { it.isNotBlank() && it != "und" }
                    ?.let { code -> Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code } }
            val name = title?.takeIf { it.isNotBlank() }
            return when {
                name != null && language != null && !name.contains(language, ignoreCase = true) -> "$name · $language"
                name != null -> name
                language != null -> language
                else -> "Track $id"
            }
        }
    }
}
