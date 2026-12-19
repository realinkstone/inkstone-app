package moe.boundless.data.upscale

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRef
import okio.Path
import kotlin.coroutines.ContinuationInterceptor

/** What the upscaler knows about this device, for the settings that depend on it. */
public data class UpscaleStatus(
    /** The platform can run the model at all. */
    val supported: Boolean = false,
    /** The stored benchmark has been read, so "no benchmark" means none was made. */
    val benchmarkLoaded: Boolean = false,
    val benchmark: UpscaleBenchmark? = null,
    val isBenchmarking: Boolean = false,
    /** The engine failed to start, or died twice: off for this session. */
    val broken: Boolean = false,
    /** A measurement ended without a result, so the device cannot run the model. */
    val benchmarkFailed: Boolean = false,
) {
    /** Strip pages are offered only where a page takes about as long as reading it. */
    val pagesAvailable: Boolean get() = supported && !broken && benchmark?.fastEnoughForPages == true

    /** Covers are done once in the background and kept, so every supported device may have them. */
    val coversAvailable: Boolean get() = supported && !broken
}

/**
 * On device 2x upscaling of covers and long strip pages with the Real-ESRGAN anime model (the Flutter `UpscaleService`). It is opt in
 * and does nothing until asked. One engine runs one picture at a time: pages before covers, pages in reading order, covers newest first
 * (whatever was just scrolled into view). A request names an owner (the view that shows the picture); when the last owner lets go a
 * queued job is dropped and a running page is stopped between tiles. A running cover is allowed to finish, because it is small and kept
 * for next time. Work pauses while the app is in the background, and the engine is closed after [IDLE_SHUTDOWN_MILLIS] with nothing to do.
 *
 * Everything runs on the CPU unless the benchmark moved it to the GPU, which is only tried on a device whose CPU already shows flagship
 * class speed, and never again once a probe did not finish.
 */
public class UpscaleService(
    private val cache: UpscaleCache,
    private val images: UpscaleImages,
    private val engines: TileEngineFactory,
    private val store: UpscaleStateStore,
    private val scope: CoroutineScope,
    /** Where the tiles run: one thread, apart from the one that serves the screen. */
    private val workDispatcher: CoroutineDispatcher,
    private val log: (String) -> Unit = {},
) {
    private class Request(
        val url: String,
        val ref: ImageRef,
        val kind: UpscaleKind,
        val seq: Int,
    ) {
        val owners = HashSet<Any>()
        var targetWidth = 0
        var targetHeight = 0
        val done = CompletableDeferred<Path?>()
        var running: Job? = null
    }

    // The dispatcher of the scope, which runs one thing at a time; a call from another thread hops onto it instead of taking a lock.
    private val serial: CoroutineDispatcher =
        requireNotNull(scope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher) { "The scope needs a dispatcher." }

    private val mutableStatus = MutableStateFlow(UpscaleStatus(supported = engines.isSupported))

    /** The state of the device's benchmark and the engine. */
    public val status: StateFlow<UpscaleStatus> = mutableStatus.asStateFlow()

    // Everything below belongs to [scope], whose dispatcher runs one thing at a time.
    private val requests = LinkedHashMap<String, Request>()
    private var running: Request? = null
    private var sequence = 0
    private val failedThisSession = HashSet<String>()
    private var paused = false
    private var benchmarking = false
    private var engine: TileEngine? = null
    private var engineWantedGpu = false
    private var idle: Job? = null
    private var workerDeaths = 0
    private var runningDone: CompletableDeferred<Unit>? = null

    init {
        scope.launch {
            val stored = runCatching { store.benchmark() }.getOrNull()
            mutableStatus.update { it.copy(benchmarkLoaded = true, benchmark = stored) }
        }
    }

    /** The upscaled copy of [url] if one is on disk, for a view to show from its first frame. The first calls of a session may miss. */
    public fun lookup(url: String): Path? {
        if (!cache.isLoaded) scope.launch { cache.ensureLoaded() }
        return cache.lookup(url)
    }

    /**
     * Resolves to the upscaled file, or null when there is nothing to do (sharp enough already, a format the model cannot take, stopped,
     * failed). [targetWidth] and [targetHeight] are the size the picture is shown at, in physical pixels (0 asks nothing of that side): a
     * source at least that large both ways is skipped. Pair every call with [release] for the same [owner].
     */
    public suspend fun request(
        ref: ImageRef,
        kind: UpscaleKind,
        targetWidth: Int,
        targetHeight: Int = 0,
        owner: Any,
    ): Path? {
        val status = mutableStatus.value
        if (!status.supported || status.broken) return null
        if (kind == UpscaleKind.Page && !status.pagesAvailable) return null
        cache.ensureLoaded()
        cache.lookup(ref.url)?.let { return it }
        val waiting =
            withContext(serial) {
                if (ref.url in failedThisSession) return@withContext null
                val info = cache.sourceInfo(ref.url)
                if (info != null) {
                    if (info.skip != null && info.skip != UpscaleSkip.LargeEnough) return@withContext null
                    val width = info.width
                    val height = info.height
                    if (width != null && height != null && width >= targetWidth && height >= targetHeight) return@withContext null
                }
                val request = requests.getOrPut(ref.url) { Request(ref.url, ref, kind, ++sequence) }
                request.owners += owner
                if (targetWidth > request.targetWidth) request.targetWidth = targetWidth
                if (targetHeight > request.targetHeight) request.targetHeight = targetHeight
                pump()
                request.done
            } ?: return null
        return waiting.await()
    }

    /** [owner] no longer needs [url]: a queued job with no owner left is dropped, and a running page is stopped. */
    public fun release(
        url: String,
        owner: Any,
    ) {
        scope.launch {
            val request = requests[url] ?: return@launch
            if (!request.owners.remove(owner) || request.owners.isNotEmpty()) return@launch
            if (request === running) {
                if (request.kind == UpscaleKind.Page) request.running?.cancel()
                return@launch
            }
            requests.remove(url)
            request.done.complete(null)
        }
    }

    /** Drops [url]'s upscaled copy for the rest of this session, e.g. when it failed to decode, so the original is shown. */
    public suspend fun forget(url: String) {
        withContext(serial) { failedThisSession += url }
        cache.remove(url)
    }

    public suspend fun cacheSizeBytes(): Long = cache.sizeBytes()

    public suspend fun clearCache() {
        withContext(serial) { failedThisSession.clear() }
        cache.clear()
    }

    /** The app went to the background (true) or came back. A running job is stopped and starts again when the app returns. */
    public fun setPaused(value: Boolean) {
        scope.launch {
            if (paused == value) return@launch
            paused = value
            if (value) running?.running?.cancel() else pump()
        }
    }

    /**
     * Measures this device once, and keeps the result, so the page setting is offered only where it keeps up and the work runs on the GPU
     * only where that is both safe and faster. Queued jobs wait while it runs.
     */
    public suspend fun ensureBenchmark() {
        withContext(serial) {
            val status = mutableStatus.value
            if (!status.supported || status.broken || benchmarking || status.benchmark != null || status.benchmarkFailed) return@withContext
            benchmarking = true
            mutableStatus.update { it.copy(isBenchmarking = true) }
            try {
                runningDone?.await()
                val cpu = benchOn(gpu = false)
                if (cpu == null) {
                    mutableStatus.update { it.copy(benchmarkFailed = true) }
                    return@withContext
                }
                var result = UpscaleBenchmark(cpu, gpu = false)
                if (cpu <= UpscaleBenchmark.MAX_CPU_MS_FOR_GPU_PROBE && !store.gpuProbeUnfinished()) {
                    // Set before and cleared after: still set on a later launch means the probe took the app, or the phone's UI, down.
                    store.setGpuProbeUnfinished(true)
                    val gpu = benchOn(gpu = true)
                    store.setGpuProbeUnfinished(false)
                    if (gpu != null && gpu < cpu) result = UpscaleBenchmark(gpu, gpu = true)
                }
                store.saveBenchmark(result)
                mutableStatus.update { it.copy(benchmark = result) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                // Leaves the page setting hidden; covers keep working on the CPU.
                log("The upscaler benchmark failed: ${failure.message}")
                mutableStatus.update { it.copy(benchmarkFailed = true) }
            } finally {
                benchmarking = false
                // A GPU engine left over from a probe that lost to the CPU.
                if (engine != null && engineWantedGpu != (mutableStatus.value.benchmark?.gpu == true)) closeEngine()
                mutableStatus.update { it.copy(isBenchmarking = false) }
                pump()
            }
        }
    }

    private suspend fun benchOn(gpu: Boolean): Int? {
        val made = ensureEngine(gpu) ?: return null
        if (made.usesGpu != gpu) return null
        return withContext(workDispatcher) { TiledUpscaler(made).benchmarkMsPerTile() }
    }

    private fun pump() {
        if (running != null || paused || benchmarking || mutableStatus.value.broken) return
        var next: Request? = null
        for (request in requests.values) {
            val best = next
            next =
                when {
                    best == null -> request

                    request.kind != best.kind -> if (request.kind == UpscaleKind.Page) request else best

                    // Pages run in reading order (oldest first), covers newest first.
                    (request.seq > best.seq) == (request.kind == UpscaleKind.Cover) -> request

                    else -> best
                }
        }
        if (next == null) {
            scheduleIdleShutdown()
            return
        }
        idle?.cancel()
        running = next
        runningDone = CompletableDeferred()
        val chosen = next
        chosen.running = scope.launch { run(chosen) }
    }

    private suspend fun run(request: Request) {
        var result: Path? = null
        var requeue = false
        try {
            result = process(request)
        } catch (cancelled: CancellationException) {
            requeue = request.owners.isNotEmpty()
            if (!requeue) throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            failedThisSession += request.url
            log("The upscaler failed on ${request.url}: ${failure.message}")
        } catch (
            @Suppress("TooGenericExceptionCaught") outOfMemory: OutOfMemoryError,
        ) {
            failedThisSession += request.url
            log("The upscaler ran out of memory on ${request.url}")
        } finally {
            request.running = null
            running = null
            runningDone?.complete(Unit)
            runningDone = null
            if (!requeue) {
                if (requests[request.url] === request) requests.remove(request.url)
                request.done.complete(result)
            }
            pump()
        }
    }

    private suspend fun process(request: Request): Path? {
        cache.ensureLoaded()
        return images.withSource(request.ref) { opened -> upscale(request, opened) }
    }

    private suspend fun upscale(
        request: Request,
        opened: OpenedSource,
    ): Path? {
        val header = opened.header
        if (header == null) {
            cache.recordSource(request.url, UpscaleSourceInfo(skip = UpscaleSkip.Undecodable))
            return null
        }
        val skip = UpscaleRules.skipFor(header, request.targetWidth, request.targetHeight, images.maxTextureSide)
        if (skip != null) {
            cache.recordSource(request.url, UpscaleSourceInfo(header.width, header.height, skip))
            return null
        }
        val rgba = withContext(workDispatcher) { opened.decode() }
        if (rgba == null) {
            cache.recordSource(request.url, UpscaleSourceInfo(header.width, header.height, UpscaleSkip.Undecodable))
            return null
        }
        if (UpscaleRules.hasTransparency(rgba)) {
            cache.recordSource(request.url, UpscaleSourceInfo(header.width, header.height, UpscaleSkip.Transparent))
            return null
        }
        val useGpu = mutableStatus.value.benchmark?.gpu == true
        val made = ensureEngine(useGpu)
        if (made == null) {
            markBroken()
            return null
        }
        val jpeg =
            withContext(workDispatcher) {
                val gray = UpscaleTiling.looksGrayscale(rgba, header.width, header.height)
                val doubled = TiledUpscaler(made).upscale(rgba, header.width, header.height, gray)
                images.encodeJpeg(
                    doubled,
                    header.width * UpscaleTiling.SCALE,
                    header.height * UpscaleTiling.SCALE,
                    UpscaleRules.JPEG_QUALITY,
                )
            }
        if (jpeg == null) {
            failedThisSession += request.url
            return null
        }
        val written = cache.write(request.url, jpeg)
        cache.recordSource(request.url, UpscaleSourceInfo(header.width, header.height, null))
        return written
    }

    private fun markBroken() {
        workerDeaths += 1
        if (workerDeaths >= 2) mutableStatus.update { it.copy(broken = true) }
    }

    private fun ensureEngine(gpu: Boolean): TileEngine? {
        engine?.let { existing -> if (engineWantedGpu == gpu) return existing else closeEngine() }
        val made = runCatching { engines.create(gpu) }.getOrNull() ?: return null
        engine = made
        engineWantedGpu = gpu
        return made
    }

    private fun closeEngine() {
        runCatching { engine?.close() }
        engine = null
    }

    private fun scheduleIdleShutdown() {
        idle?.cancel()
        if (engine == null) return
        idle =
            scope.launch {
                delay(IDLE_SHUTDOWN_MILLIS)
                if (running == null && requests.isEmpty()) closeEngine()
            }
    }

    public companion object {
        public const val IDLE_SHUTDOWN_MILLIS: Long = 45_000L
    }
}
