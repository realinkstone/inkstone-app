package moe.boundless.kmp.reader.common

import androidx.annotation.StringRes
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.kmp.R

/**
 * The string resource of each reader enum that more than one screen names: the chrome, the settings pages and the quick sheet read
 * the same label from here. The short formats of the information bar are `ReaderLabels` in `core.model.reader`, not this.
 */
internal object ReaderStrings {
    /** The name of a comic layout. */
    @StringRes
    fun of(mode: ComicReadingMode): Int =
        when (mode) {
            ComicReadingMode.PagedLtr -> R.string.reader_mode_paged_ltr
            ComicReadingMode.PagedRtl -> R.string.reader_mode_paged_rtl
            ComicReadingMode.PagedVertical -> R.string.reader_mode_paged_vertical
            ComicReadingMode.LongStrip -> R.string.reader_mode_long_strip
            ComicReadingMode.LongStripWithGaps -> R.string.reader_mode_long_strip_gaps
        }

    /** The name of a novel layout. */
    @StringRes
    fun of(mode: NovelReadingMode): Int =
        when (mode) {
            NovelReadingMode.Scroll -> R.string.reader_novel_mode_scroll
            NovelReadingMode.PagedLtr -> R.string.reader_novel_mode_paged_ltr
            NovelReadingMode.PagedRtl -> R.string.reader_novel_mode_paged_rtl
        }

    /** The name of a rotation lock. */
    @StringRes
    fun of(lock: RotationLock): Int =
        when (lock) {
            RotationLock.Automatic -> R.string.reader_rotation_automatic
            RotationLock.Portrait -> R.string.reader_rotation_portrait
            RotationLock.Landscape -> R.string.reader_rotation_landscape
            RotationLock.PortraitUp -> R.string.reader_rotation_portrait_up
        }

    /** The name of the way a chapter opens the next. */
    @StringRes
    fun of(mode: ChapterNavigationMode): Int =
        when (mode) {
            ChapterNavigationMode.Buttons -> R.string.reader_navigation_buttons
            ChapterNavigationMode.Pull -> R.string.reader_navigation_pull
            ChapterNavigationMode.AutoAdvance -> R.string.reader_navigation_auto_advance
            ChapterNavigationMode.InfiniteScroll -> R.string.reader_navigation_infinite_scroll
        }

    /** The name of how firm a pull must be. */
    @StringRes
    fun of(sensitivity: PullSensitivity): Int =
        when (sensitivity) {
            PullSensitivity.Light -> R.string.reader_pull_sensitivity_light
            PullSensitivity.Normal -> R.string.reader_pull_sensitivity_normal
            PullSensitivity.Firm -> R.string.reader_pull_sensitivity_firm
        }

    /** The name of the connections that may read ahead. */
    @StringRes
    fun of(gate: NetworkGate): Int =
        when (gate) {
            NetworkGate.Always -> R.string.reader_network_always
            NetworkGate.WifiOnly -> R.string.reader_network_wifi_only
            NetworkGate.Never -> R.string.reader_network_never
        }

    /** The name of how far ahead pages are fetched. */
    @StringRes
    fun of(ahead: CacheAhead): Int =
        when (ahead) {
            CacheAhead.Minimal -> R.string.reader_cache_ahead_minimal
            CacheAhead.Standard -> R.string.reader_cache_ahead_standard
            CacheAhead.Generous -> R.string.reader_cache_ahead_generous
            CacheAhead.WholeChapter -> R.string.reader_cache_ahead_whole_chapter
        }

    /** The name of a floating button, for its label and its choice in the settings. */
    @StringRes
    fun of(button: ReaderFloatingButton): Int =
        when (button) {
            ReaderFloatingButton.RotateScreen -> R.string.reader_floating_rotate_screen
            ReaderFloatingButton.AutoScroll -> R.string.reader_floating_auto_scroll
            ReaderFloatingButton.SharePage -> R.string.reader_floating_share_page
            ReaderFloatingButton.DownloadChapter -> R.string.reader_floating_download_chapter
            ReaderFloatingButton.JumpToPage -> R.string.reader_floating_jump_to_page
            ReaderFloatingButton.ReaderSettings -> R.string.reader_floating_reader_settings
        }
}
