package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.platform.ReaderDevice

/** What a long tap on a novel does, decided once for every platform. */
public data class NovelLongTap(
    /** Running auto scroll stops. */
    val stopsAutoScroll: Boolean,
    /** The one time offer to turn selection on is shown (and remembered). */
    val offersSelection: Boolean,
)

/**
 * Whether novel text can be selected and what a long tap does when it cannot (ported from `_selectable`, `_handleTap`,
 * `_handleLongPress` and `_offerTextSelection` of the Flutter prose reader). Text is selectable only while Show Actions On Long
 * Tap is on, because the platform's selection takes the long press; a Mac, where a mouse drags a selection, is the exception.
 * With selection off the long press is free for the reader: it stops auto scroll unless Tap To Pause Instead Of Hold moves that
 * to a tap, and the first one offers to turn selection on, because Highlight and Note cannot be reached any other way.
 */
public object NovelSelection {
    /** Whether the paragraphs can be selected. */
    public fun selectable(
        settings: NovelReaderSettings,
        device: ReaderDevice,
    ): Boolean = settings.showActionsOnLongTap || device.selectsWithPointer

    /** Whether a tap stops running auto scroll: selection took the long press, or the setting asks for a tap instead of a hold. */
    public fun tapStopsAutoScroll(
        settings: NovelReaderSettings,
        device: ReaderDevice,
    ): Boolean = selectable(settings, device) || settings.tapToPauseInsteadOfHold

    /**
     * What a long tap does. With text selectable the text view owns the long press and the reader does nothing. Otherwise it
     * stops auto scroll that is running, unless Tap To Pause Instead Of Hold moved the stop to a tap, and offers selection once:
     * the offer is remembered in `markSelectionOffered` when it is shown, so it comes once however it is answered.
     */
    public fun longTap(
        settings: NovelReaderSettings,
        device: ReaderDevice,
        autoScrolling: Boolean,
    ): NovelLongTap {
        if (selectable(settings, device)) return NovelLongTap(stopsAutoScroll = false, offersSelection = false)
        return NovelLongTap(
            stopsAutoScroll = autoScrolling && !settings.tapToPauseInsteadOfHold,
            offersSelection = !settings.markSelectionOffered,
        )
    }
}
