package moe.boundless.feature.reader.settings.specs

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.DualPageSpread
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TapZones
import moe.boundless.feature.reader.platform.ReaderDevice

// The conditions the rows of both readers share. They live apart from the tables so each table line stays one line.

/** A comic could pair pages: a horizontal paged mode with a spread on. A phone keeps the Off default until a spread is chosen. */
internal fun ComicReaderSettings.spreadPossible(device: ReaderDevice): Boolean =
    (readingMode == ComicReadingMode.PagedLtr || readingMode == ComicReadingMode.PagedRtl) &&
        dualPageSpreadFor(device.isLargeWindow) != DualPageSpread.Off

/** A paged novel with Two-Page Spread on, in a window with room for two columns. */
internal fun NovelReaderSettings.spreadPossible(device: ReaderDevice): Boolean = readingMode.isPaged && dualPage && device.isLargeWindow

/** The flash tuning rows are usable while the plain flash is on or e-ink mode is. */
internal fun ComicReaderSettings.flashTuningOn(device: ReaderDevice): Boolean =
    EinkRefresh.flashEnabled(flashOnPageChange, einkActive(device.supportsEink))

/** The novel counterpart of [flashTuningOn]. */
internal fun NovelReaderSettings.flashTuningOn(device: ReaderDevice): Boolean =
    EinkRefresh.flashEnabled(flashOnPageChange, EinkRefresh.active(einkMode, device.supportsEink))

/** Whether the tap zones do anything for a comic: a preset other than Disabled, or the custom grid. */
internal fun ComicReaderSettings.tapZonesOn(): Boolean = tapZones != TapZones.Disabled || customTapGridEnabled

/** The device gate for the settings only Android has hardware for (the Flutter `volumeKeysAvailable`): foldables and a mouse wheel on the strip. */
internal val androidHardware: (ReaderDevice) -> Boolean = { it.supportsVolumeKeys }

/** The device gate for the settings only Android can honour (the Flutter `androidOnly`): e-ink hardware and foldables. */
internal val androidOnly: (ReaderDevice) -> Boolean = { it.supportsEink }

/** The device gate for the rows the desktop reader does not draw. */
internal val notOnDesktop: (ReaderDevice) -> Boolean = { !it.isDesktop }
