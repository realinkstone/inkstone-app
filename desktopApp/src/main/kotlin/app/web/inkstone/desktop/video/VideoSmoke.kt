package app.web.inkstone.desktop.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.inkstone.DesktopInkstoneHost
import java.nio.file.Files
import java.nio.file.Path

/**
 * `Inkstone --video-smoke [address] [--header "Name: value"]... [--subtitle address]... [--report file] [--show]`: loads libmpv
 * the way the app does, plays a clip (by default one mpv makes itself, so no file or network is needed) with the headers and
 * subtitle files given, and checks that frames with a picture in them came out. With --show the clip also plays in a window
 * through the app's own video surface, with words drawn over it. The report goes to the console and, with --report, to a file,
 * since the Windows launcher has no console. The exit code is 0 only when it played.
 */
internal object VideoSmoke {
    const val FLAG = "--video-smoke"
    private const val TEST_CLIP = "av://lavfi:testsrc=duration=4:size=320x240:rate=25"
    private const val WAIT_MS = 30_000L
    private const val SHOW_MS = 4_000L
    private const val ENOUGH_FRAMES = 10
    private const val ENOUGH_MS = 500L
    private const val ENOUGH_COLOURS = 8
    private const val SAMPLE_STEP = 97
    private val VALUED = setOf("--report", "--header", "--subtitle")

    fun run(args: List<String>): Int {
        val reportAt = args.indexOf("--report")
        val reportFile = if (reportAt >= 0) args.getOrNull(reportAt + 1) else null
        val show = "--show" in args
        // Options that take a value, so the address is whatever is left.
        val taken =
            args.indices
                .filter { args[it] in VALUED }
                .flatMap { listOf(it, it + 1) }
                .toSet()
        val subtitles =
            args.indices
                .filter { args[it] == "--subtitle" }
                .mapNotNull { args.getOrNull(it + 1) }
                .map { VideoSubtitle(url = it, label = it.substringAfterLast('/'), language = "en") }
        val headers =
            args.indices
                .filter { args[it] == "--header" }
                .mapNotNull { args.getOrNull(it + 1)?.split(":", limit = 2)?.takeIf { p -> p.size == 2 } }
                .associate { (name, value) -> name.trim() to value.trim() }
        val target = args.filterIndexed { i, a -> a != "--show" && i !in taken }.firstOrNull() ?: TEST_CLIP
        val report = StringBuilder()
        report.appendLine("Inkstone video smoke check")
        report.appendLine("Java ${System.getProperty("java.version")} on ${System.getProperty("os.name")} ${System.getProperty("os.arch")}")
        val passed =
            try {
                play(VideoStream(url = target, label = "smoke", headers = headers, subtitles = subtitles), show, report)
            } catch (e: Throwable) {
                report.appendLine("FAIL ${e::class.simpleName}: ${e.message}")
                false
            }
        report.appendLine(if (passed) "Video plays." else "Video did not play.")
        print(report)
        reportFile?.let { runCatching { Files.writeString(Path.of(it), report.toString()) } }
        return if (passed) 0 else 1
    }

    private fun play(
        stream: VideoStream,
        show: Boolean,
        report: StringBuilder,
    ): Boolean {
        val mpv = LibMpv.instance
        if (mpv == null) {
            report.appendLine("FAIL libmpv: ${LibMpv.loadError}")
            return false
        }
        val version = mpv.mpv_client_api_version()
        report.appendLine("ok   libmpv loaded, client API ${version shr 16}.${version and 0xFFFF}")
        // No sound device is needed to prove the picture.
        val player = MpvInkVideo(mpv, if (show) emptyMap() else mapOf("ao" to "null"))
        try {
            player.load(stream, 0, "", "")
            if (!show) return watch(player, report)
            var passed = false
            val host = DesktopInkstoneHost(DesktopPaths(Files.createTempDirectory("inkstone-video")))
            application(exitProcessOnExit = false) {
                Window(
                    onCloseRequest = ::exitApplication,
                    state = rememberWindowState(position = WindowPosition(Alignment.Center), size = DpSize(960.dp, 600.dp)),
                    title = "Inkstone video check",
                    alwaysOnTop = true,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        host.VideoSurface(player, Modifier.fillMaxSize())
                        BasicText(
                            "Drawn by the app over the video",
                            Modifier.padding(16.dp).background(Color.Black.copy(alpha = 0.6f)).padding(8.dp),
                            style = TextStyle(color = Color.White, fontSize = 18.sp),
                        )
                    }
                }
                LaunchedEffect(Unit) {
                    passed = withContext(Dispatchers.IO) { watch(player, report) }
                    delay(SHOW_MS)
                    exitApplication()
                }
            }
            return passed
        } finally {
            player.close()
        }
    }

    /** Waits for frames and time to pass, then reads the newest frame. True when it has a picture in it. */
    private fun watch(
        player: MpvInkVideo,
        report: StringBuilder,
    ): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < WAIT_MS) {
            val state = player.state.value
            state.error?.let {
                report.appendLine("FAIL playback: $it")
                return false
            }
            if (player.framesDrawn >= ENOUGH_FRAMES && state.positionMs >= ENOUGH_MS) break
            Thread.sleep(100)
        }
        val state = player.state.value
        report.appendLine(
            "     ${player.framesDrawn} frames drawn, at ${state.positionMs} of ${state.durationMs} ms, " +
                "${state.audio.size} audio and ${state.subtitles.size} subtitle tracks",
        )
        if (player.framesDrawn < ENOUGH_FRAMES) {
            report.appendLine("FAIL frames: too few frames in ${WAIT_MS / 1000} seconds")
            return false
        }
        val (w, h, pixels) = player.snapshot() ?: return false.also { report.appendLine("FAIL frames: no frame to read") }
        val colours =
            (pixels.indices step 4 * SAMPLE_STEP)
                .map { i -> Triple(pixels[i], pixels[i + 1], pixels[i + 2]) }
                .toSet()
                .size
        if (colours < ENOUGH_COLOURS) {
            report.appendLine("FAIL frames: the $w by $h frame is blank ($colours colours)")
            return false
        }
        report.appendLine("ok   frames: $w by $h with $colours colours in a sample")
        return true
    }
}
