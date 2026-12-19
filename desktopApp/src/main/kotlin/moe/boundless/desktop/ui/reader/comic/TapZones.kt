package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.TapAction
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapZoneMap

/** Where on the pages a click does what, for the few places the renderer must know it itself. The holder resolves every other click. */
internal object TapZones {
    /**
     * Whether a click at ([x], [y]), as shares of the window, only shows or hides the controls. A second click there zooms; a second
     * click on a page turning zone is two page turns, since a run of clicks on the edge is how a mouse reader turns pages quickly.
     */
    fun togglesChrome(
        settings: ComicReaderSettings,
        x: Double,
        y: Double,
    ): Boolean {
        val baseRtl = settings.readingMode == ComicReadingMode.PagedRtl
        if (settings.customTapGridEnabled) {
            return settings.effectiveTapGrid.resolve(x, y, baseRtl, settings.invertTapZones) == TapGridAction.ToggleControls
        }
        val action = TapZoneMap.resolve(settings.tapZones, x, y, invertHorizontal = baseRtl != settings.invertTapZones)
        return action == null || action == TapAction.ToggleChrome
    }
}
