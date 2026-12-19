package moe.boundless.feature.reader.comic.input

import kotlinx.coroutines.launch
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.core.model.reader.nextSessionRotation
import moe.boundless.core.preferences.reader.updateComics
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.platform.DownloadNowResult
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import kotlin.math.roundToInt

/** The floating buttons and the reading mode buttons of the top bar. Used on the lane only. */
internal class ButtonActions(
    private val host: ReaderHost,
    private val autoPlay: AutoPlay,
) {
    /**
     * Runs a floating button. False for the two that open sheets (Jump To Page and Reader Settings): the sheets' controller answers
     * them. A button that makes no sense now is swallowed, as the chrome would not have drawn it.
     */
    fun floating(button: ReaderFloatingButton): Boolean {
        if (button == ReaderFloatingButton.JumpToPage || button == ReaderFloatingButton.ReaderSettings) return false
        host.chrome.activity()
        if (!FloatingButtons.isAvailable(button, host.current, host.services.device)) return true
        when (button) {
            ReaderFloatingButton.RotateScreen -> rotate()

            ReaderFloatingButton.AutoScroll -> autoPlay.toggle()

            ReaderFloatingButton.DownloadChapter -> downloadChapter()

            // A seam of a later slice: the page actions row is disabled until Share Page lands.
            ReaderFloatingButton.SharePage -> Unit

            ReaderFloatingButton.JumpToPage, ReaderFloatingButton.ReaderSettings -> Unit
        }
        return true
    }

    // Download Chapter queues the chapter on screen and says what it did, in the toast the Flutter button shows.
    private fun downloadChapter() {
        val session = host.session ?: return
        val ready = session.ready
        val chapter = ready.list.chapters.getOrNull(session.index) ?: return
        val now = host.services.seams.now
        host.scope.launch(host.lane) {
            var result = DownloadNowResult.Unavailable
            runDetached(onFailure = { host.message(DOWNLOAD_FAILED, isError = true) }) {
                result = now.queue(host.chapter.series, ready.details.title, ready.details.image, chapter)
            }
            when (result) {
                DownloadNowResult.Queued -> host.toast(DOWNLOAD_QUEUED, ReaderToastIcon.Download)
                DownloadNowResult.AlreadySaved -> host.toast(DOWNLOAD_SAVED, ReaderToastIcon.Download)
                DownloadNowResult.Unavailable -> Unit
            }
        }
    }

    // Rotate Screen holds the orientation for this reading only, and frees it on the next press. Nothing is saved.
    private fun rotate() {
        val state = host.current
        val effective = state.sessionRotation ?: state.comicSettings.rotationLock
        // The holder is not told which way the screen is turned, so an unlocked screen is held as portrait.
        val next = nextSessionRotation(effective, portrait = true)
        host.update { it.copy(sessionRotation = next) }
        host.toast(if (next == RotationLock.Automatic) ROTATION_FREE else ROTATION_HELD, ReaderToastIcon.Rotation)
    }

    /** The cycle button: the source's mode moves one rung and the title's own mode, which would outrank it, is cleared. */
    suspend fun cycleMode() {
        writeMode(ReadingModeActions.cycle(host.current.comicSettings.readingMode), clearTitle = true)
    }

    /** A speed from the quick menu of the auto play button: points per second in a long strip, seconds between turns in a paged layout. */
    suspend fun setAutoPlaySpeed(value: Double) {
        val strip = host.current.comicSettings.readingMode.isLongStrip
        runDetached(onFailure = { host.message(ReadingSettingsViewModel.WRITE_FAILED, isError = true) }) {
            host.services.preferences.updateComics {
                if (strip) it.copy(autoScrollSpeed = value) else it.copy(autoPageTurnSeconds = value.roundToInt())
            }
        }
    }

    /** The direction button: the other horizontal direction for the source, and nothing outside the two horizontal layouts. */
    suspend fun flipDirection() {
        val next = ReadingModeActions.flipped(host.current.comicSettings.readingMode) ?: return
        writeMode(next, clearTitle = false)
    }

    // The source's override, the same write the quick settings sheet's picker makes. A mode the webtoon detector chose for this title
    // is a title override too, which is why the cycle clears it.
    private suspend fun writeMode(
        mode: ComicReadingMode,
        clearTitle: Boolean,
    ) {
        val series = host.chapter.series
        runDetached(onFailure = { host.message(ReadingSettingsViewModel.WRITE_FAILED, isError = true) }) {
            host.services.preferences.update { all ->
                val cleared = if (clearTitle) all.withTitleReadingModeOverride(series.sourceId, series.mangaId, null) else all
                cleared.withReadingModeOverride(series.sourceId, mode)
            }
        }
    }

    private companion object {
        const val ROTATION_HELD = "Screen rotation locked"
        const val ROTATION_FREE = "Screen rotation unlocked"
        const val DOWNLOAD_QUEUED = "Download queued"
        const val DOWNLOAD_SAVED = "Already downloaded"
        const val DOWNLOAD_FAILED = "Could not queue the download."
    }
}
