package app.inkstone.ios.video

import app.inkstone.ui.app.watch.HlsLadder
import app.inkstone.ui.app.watch.HlsRung
import app.inkstone.ui.app.watch.InkVideo
import app.inkstone.ui.app.watch.InkVideoState
import app.inkstone.ui.app.watch.InkVideoTrack
import app.inkstone.ui.app.watch.SubtitleCue
import app.inkstone.ui.app.watch.SubtitleCues
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsText
import io.ktor.http.contentLength
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.model.VideoStream
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionModeMoviePlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.AVMediaCharacteristicAudible
import platform.AVFoundation.AVMediaCharacteristicLegible
import platform.AVFoundation.AVMediaSelectionGroup
import platform.AVFoundation.AVMediaSelectionOption
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.CMTimeRangeValue
import platform.AVFoundation.allowsExternalPlayback
import platform.AVFoundation.asset
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentMediaSelection
import platform.AVFoundation.currentTime
import platform.AVFoundation.defaultRate
import platform.AVFoundation.duration
import platform.AVFoundation.externalPlaybackActive
import platform.AVFoundation.loadedTimeRanges
import platform.AVFoundation.mediaSelectionGroupForMediaCharacteristic
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.preferredMaximumResolution
import platform.AVFoundation.preferredPeakBitRate
import platform.AVFoundation.preventsDisplaySleepDuringVideoPlayback
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.selectMediaOption
import platform.AVFoundation.selectedMediaOptionInMediaSelectionGroup
import platform.AVFoundation.timeControlStatus
import platform.AVKit.AVRoutePickerView
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSURL
import platform.Foundation.NSValue
import platform.UIKit.UIButton
import platform.UIKit.UIControlEventTouchUpInside

/**
 * The watch screen's player on iPhone: AVPlayer, with the stream's headers on every request. AVPlayer shows the subtitles inside a
 * stream itself; files the source lists are fetched and drawn by the app. Track ids: "a:N" and "s:N" in the stream, "x:N" a file.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosInkVideo(
    private val client: HttpClient,
    private val scope: CoroutineScope,
) : InkVideo {
    val player: AVPlayer =
        AVPlayer().apply {
            allowsExternalPlayback = true
            preventsDisplaySleepDuringVideoPlayback = true
        }

    private val mutable = MutableStateFlow(InkVideoState())
    override val state: StateFlow<InkVideoState> = mutable.asStateFlow()

    /** The words to show under the picture now, from a subtitle file. */
    val cue = MutableStateFlow<String?>(null)

    /** The system's AirPlay button, kept in the surface so the menu has somewhere to open from. */
    var routePicker: AVRoutePickerView? = null

    private var ticker: Job? = null
    private var subtitleJob: Job? = null
    private var files: List<Pair<String, List<SubtitleCue>>> = emptyList()
    private var fileShown: Int? = null

    // Tracks inside the stream, read once the item is ready since reading them earlier makes AVFoundation wait on the network.
    private var groupsFor: AVPlayerItem? = null

    // The sizes of an HLS stream, read from its master playlist, and the one the viewer holds it at (null for Auto). The choice
    // carries over to the next episode, at the same size when it has one.
    private var ladder: List<HlsRung> = emptyList()
    private var ladderJob: Job? = null
    private var wanted: String? = null
    private var legible: AVMediaSelectionGroup? = null
    private var audible: AVMediaSelectionGroup? = null

    override fun load(
        stream: VideoStream,
        startMs: Long,
        title: String,
        episode: String,
    ) {
        activateAudio()
        mutable.value = InkVideoState(speed = mutable.value.speed)
        cue.value = null
        files = emptyList()
        fileShown = null
        groupsFor = null
        val url = NSURL.URLWithString(stream.url)
        if (url == null) {
            mutable.update { it.copy(buffering = false, error = "its address could not be read.") }
            return
        }
        val options: Map<Any?, Any?> =
            if (stream.headers.isEmpty()) emptyMap() else mapOf(HEADER_FIELDS_KEY to stream.headers)
        val item = AVPlayerItem.playerItemWithAsset(AVURLAsset.URLAssetWithURL(url, options))
        player.replaceCurrentItemWithPlayerItem(item)
        if (startMs > 0) seekTo(startMs)
        player.defaultRate = mutable.value.speed
        player.play()
        fetchSubtitles(stream)
        fetchLadder(stream, item)
        startTicker()
    }

    override fun chooseQuality(id: String?) {
        wanted = id
        player.currentItem?.let(::hold)
    }

    // AVPlayer picks its own size; capping the picture and the bitrate at a rung holds it there, Auto lifts both caps.
    private fun hold(item: AVPlayerItem) {
        val rung = HlsLadder.rung(ladder, wanted)
        item.preferredMaximumResolution =
            if (rung != null) CGSizeMake(rung.width.toDouble(), rung.height.toDouble()) else CGSizeMake(0.0, 0.0)
        item.preferredPeakBitRate = rung?.bandwidth?.toDouble() ?: 0.0
        mutable.update { it.copy(quality = rung?.let { r -> "q:${r.tier}" }) }
    }

    private fun fetchLadder(
        stream: VideoStream,
        item: AVPlayerItem,
    ) {
        ladderJob?.cancel()
        ladder = emptyList()
        val hls = stream.type == "hls" || stream.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        if (!hls) return
        ladderJob =
            scope.launch {
                val text =
                    runCatching {
                        withTimeoutOrNull(FETCH_MS) {
                            client
                                .get(stream.url) {
                                    stream.headers.forEach { (k, v) -> runCatching { header(k, v) } }
                                }.bodyAsText()
                        }
                    }.getOrNull() ?: return@launch
                if (player.currentItem !== item) return@launch
                ladder = HlsLadder.parse(text)
                mutable.update { it.copy(qualities = HlsLadder.tracks(ladder)) }
                if (wanted != null) hold(item)
            }
    }

    override fun play() {
        player.defaultRate = mutable.value.speed
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) {
        val time = CMTimeMakeWithSeconds(positionMs.coerceAtLeast(0) / MILLIS, TIMESCALE)
        player.seekToTime(time, CMTimeMake(0, 1), CMTimeMake(0, 1))
        read()
    }

    override fun setSpeed(speed: Float) {
        player.defaultRate = speed
        if (player.rate != 0f) player.rate = speed
        mutable.update { it.copy(speed = speed) }
    }

    @Suppress("DEPRECATION")
    override fun chooseSubtitle(id: String?) {
        val item = player.currentItem
        fileShown = null
        cue.value = null
        val group = legible
        when {
            id == null || id.startsWith("x:") -> {
                if (item != null && group != null) item.selectMediaOption(null, group)
                fileShown = id?.removePrefix("x:")?.toIntOrNull()
            }

            id.startsWith("s:") -> {
                val option = group?.options?.getOrNull(id.removePrefix("s:").toIntOrNull() ?: -1) as? AVMediaSelectionOption
                if (item != null && group != null && option != null) item.selectMediaOption(option, group)
            }
        }
        mutable.update { it.copy(subtitle = id) }
    }

    @Suppress("DEPRECATION")
    override fun chooseAudio(id: String) {
        val item = player.currentItem ?: return
        val group = audible ?: return
        val option = group.options.getOrNull(id.removePrefix("a:").toIntOrNull() ?: -1) as? AVMediaSelectionOption ?: return
        item.selectMediaOption(option, group)
        mutable.update { it.copy(audioTrack = id) }
    }

    override val canSendElsewhere: Boolean get() = true

    override val hasSystemPicker: Boolean get() = true

    // AVRoutePickerView has no call to open it, so its own button is pressed, as tapping it would.
    override fun pickScreen() {
        val button = routePicker?.subviews?.firstOrNull { it is UIButton } as? UIButton ?: return
        button.sendActionsForControlEvents(UIControlEventTouchUpInside)
    }

    override fun stop() {
        ticker?.cancel()
        subtitleJob?.cancel()
        ladderJob?.cancel()
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        groupsFor = null
        cue.value = null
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
        val item = player.currentItem ?: return
        val position = seconds(CMTimeGetSeconds(player.currentTime()))
        val duration = seconds(CMTimeGetSeconds(item.duration))
        val buffered =
            item.loadedTimeRanges
                .mapNotNull { (it as? NSValue)?.CMTimeRangeValue }
                .maxOfOrNull { range ->
                    range.useContents { seconds(CMTimeGetSeconds(start.readValue()) + CMTimeGetSeconds(this.duration.readValue())) }
                }
                ?: 0.0
        val failed = item.status == AVPlayerItemStatusFailed
        val playing = player.timeControlStatus == AVPlayerTimeControlStatusPlaying
        val waiting = player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
        if (item.status == AVPlayerItemStatusReadyToPlay && groupsFor !== item) readGroups(item)
        val subtitles = tracks(legible, item, "s:")
        val audio = tracks(audible, item, "a:")
        val positionMs = (position * MILLIS).toLong()
        val durationMs = (duration * MILLIS).toLong()
        mutable.update {
            it.copy(
                positionMs = positionMs,
                durationMs = durationMs,
                bufferedMs = (buffered * MILLIS).toLong(),
                playing = playing,
                buffering = !failed && (waiting || item.status != AVPlayerItemStatusReadyToPlay),
                ended = durationMs > 0 && !playing && positionMs >= durationMs - END_SLACK_MS,
                error = if (failed) item.error?.localizedDescription?.let { d -> "it stopped ($d)." } ?: "it stopped." else null,
                subtitles = subtitles.first + files.mapIndexed { i, (label, _) -> InkVideoTrack("x:$i", label) },
                subtitle = fileShown?.let { n -> "x:$n" } ?: subtitles.second,
                audio = audio.first,
                audioTrack = audio.second,
                elsewhere = player.externalPlaybackActive,
            )
        }
        cue.value = fileShown?.let { files.getOrNull(it) }?.let { SubtitleCues.at(it.second, positionMs) }
    }

    @Suppress("DEPRECATION")
    private fun readGroups(item: AVPlayerItem) {
        groupsFor = item
        legible = item.asset.mediaSelectionGroupForMediaCharacteristic(AVMediaCharacteristicLegible)
        audible = item.asset.mediaSelectionGroupForMediaCharacteristic(AVMediaCharacteristicAudible)
    }

    private fun tracks(
        group: AVMediaSelectionGroup?,
        item: AVPlayerItem,
        prefix: String,
    ): Pair<List<InkVideoTrack>, String?> {
        if (group == null || groupsFor !== item) return emptyList<InkVideoTrack>() to null
        val options = group.options.mapNotNull { it as? AVMediaSelectionOption }
        val chosen = item.currentMediaSelection.selectedMediaOptionInMediaSelectionGroup(group)
        val list = options.mapIndexed { i, option -> InkVideoTrack("$prefix$i", option.displayName) }
        val index = options.indexOfFirst { it == chosen }.takeIf { it >= 0 }
        return list to index?.let { "$prefix$it" }
    }

    // Files are fetched with the stream's own headers, as the other apps do. The first English one, else the first, is shown.
    private fun fetchSubtitles(stream: VideoStream) {
        subtitleJob?.cancel()
        if (stream.subtitles.isEmpty()) return
        // A source may list dozens of files: a few at a time, and one far too large to be a subtitle is not read at all.
        val turns = Semaphore(SUBTITLE_FETCHES)
        subtitleJob =
            scope.launch {
                val loaded =
                    stream.subtitles
                        .map { sub ->
                            async {
                                runCatching {
                                    turns.withPermit {
                                        withTimeoutOrNull(FETCH_MS) {
                                            val body =
                                                client
                                                    .prepareGet(sub.url) {
                                                        stream.headers.forEach { (k, v) -> runCatching { header(k, v) } }
                                                    }.execute { response ->
                                                        val size = response.contentLength()
                                                        if (size != null && size > SUBTITLE_BYTES) "" else response.bodyAsText()
                                                    }
                                            val cues =
                                                if (body.length > SUBTITLE_BYTES) {
                                                    emptyList<SubtitleCue>()
                                                } else {
                                                    SubtitleCues.parse(body, sub.offsetMillis.toLong())
                                                }
                                            sub.label.ifBlank { sub.language } to cues
                                        }
                                    }
                                }.getOrNull()?.takeIf { it.second.isNotEmpty() }
                            }
                        }.awaitAll()
                        .filterNotNull()
                files = loaded
                if (fileShown == null && loaded.isNotEmpty()) {
                    val english = loaded.indexOfFirst { it.first.contains("english", ignoreCase = true) }
                    fileShown = if (english >= 0) english else 0
                }
            }
    }

    // Playback sound follows the media volume and keeps going with the ring switch on silent, as video apps do.
    private fun activateAudio() {
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, AVAudioSessionModeMoviePlayback, 0u, null)
        session.setActive(true, null)
    }

    private fun seconds(value: Double): Double = if (value.isNaN() || value.isInfinite() || value < 0) 0.0 else value

    private companion object {
        const val MILLIS = 1000.0
        const val TIMESCALE = 600
        const val TICK_MS = 250L
        const val END_SLACK_MS = 500L
        const val FETCH_MS = 15_000L
        const val SUBTITLE_FETCHES = 3
        const val SUBTITLE_BYTES = 4L * 1024 * 1024

        // AVURLAsset's documented-in-practice key for request headers, honoured on every playlist, segment and key request.
        const val HEADER_FIELDS_KEY = "AVURLAssetHTTPHeaderFieldsKey"
    }
}
