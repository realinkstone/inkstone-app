package moe.boundless.desktop.reader

import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.feature.reader.platform.ReaderDevice

/**
 * What the Windows window tells the reader about itself: a big window with a mouse, so spreads pair by default, the strip centres in
 * landscape, the pointer selects text and the Mac keys (Home, End, Control with Plus, Minus and Zero) are the desktop's keys. There
 * is no rotation to lock, no e-ink, no volume keys and no page curl.
 */
internal object WindowsReaderDevice : ReaderDevice {
    override val tier: PerformanceTier = PerformanceTier.Standard
    override val isLargeWindow: Boolean = true
    override val supportsEink: Boolean = false
    override val rotationLockIgnored: Boolean = true
    override val selectsWithPointer: Boolean = true
    override val isDesktop: Boolean = true

    // Pages are drawn in bands of at most 2048 rows, so no picture is ever one texture and the video card's limit never applies.
    override val maxTextureSide: Int = PageDecoder.BAND_HEIGHT
}
