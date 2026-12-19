package moe.boundless.feature.reader.settings.specs

import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.core.model.reader.TapZones
import moe.boundless.feature.reader.platform.PageUpscaling
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingSpec
import moe.boundless.feature.reader.settings.Specs

/** The comic rows about chapters, input and loading: the sections that are not about what a page looks like. */
internal object ComicBehaviorSpecs {
    val chapters: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.choice("chapterOrder", ChapterOrder.entries, { it.chapterOrder }, { s, v -> s.copy(chapterOrder = v) }),
            Specs.toggle("skipFilteredChapters", { it.skipFilteredChapters }, { s, v -> s.copy(skipFilteredChapters = v) }),
            Specs.toggle("skipDuplicatedChapters", { it.skipDuplicatedChapters }, { s, v -> s.copy(skipDuplicatedChapters = v) }),
            Specs.toggle("skipSubChapters", { it.skipSubChapters }, { s, v -> s.copy(skipSubChapters = v) }),
        )

    // The pull options belong to Pull, and Infinite Scroll always loads ahead, so Preload Next Chapter leaves there.
    val chapterNavigation: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.choice(
                "chapterNavigation",
                ChapterNavigationMode.entries,
                { it.chapterNavigation.mode },
                { s, v -> s.copy(chapterNavigation = s.chapterNavigation.copy(mode = v)) },
            ),
            Specs.choice(
                "pullSensitivity",
                PullSensitivity.entries,
                { it.chapterNavigation.pullSensitivity },
                { s, v -> s.copy(chapterNavigation = s.chapterNavigation.copy(pullSensitivity = v)) },
                shown = { s, _ -> s.chapterNavigation.isPull },
            ),
            Specs.toggle(
                "pullHaptics",
                { it.chapterNavigation.pullHaptics },
                { s, v -> s.copy(chapterNavigation = s.chapterNavigation.copy(pullHaptics = v)) },
                shown = { s, _ -> s.chapterNavigation.isPull },
                offered = notOnDesktop,
            ),
            Specs.toggle(
                "preloadNextChapter",
                { it.chapterNavigation.preloadNextChapter },
                { s, v -> s.copy(chapterNavigation = s.chapterNavigation.copy(preloadNextChapter = v)) },
                shown = { s, _ -> !s.chapterNavigation.isInfinite },
            ),
            Specs.toggle(
                "skipChaptersMarkedRead",
                { it.chapterNavigation.skipReadChapters },
                { s, v -> s.copy(chapterNavigation = s.chapterNavigation.copy(skipReadChapters = v)) },
            ),
        )

    // The volume rows are Android's: no other device offers them. The scroll distance waits for the keys to be on.
    val controls: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.choice("tapZones", TapZones.entries, { it.tapZones }, { s, v -> s.copy(tapZones = v) }),
            Specs.toggle(
                "invertTapZones",
                { it.invertTapZones },
                { s, v -> s.copy(invertTapZones = v) },
                enabled = { s, _ -> s.tapZonesOn() },
            ),
            // Either switch seeds the grid, so the editor opens on the preset in force.
            Specs.toggle(
                "customTapGridEnabled",
                { it.customTapGridEnabled },
                { s, v -> s.copy(customTapGridEnabled = v, tapGrid = s.tapGrid ?: s.effectiveTapGrid) },
            ),
            Specs.custom(
                "tapGrid",
                { s, _ -> SettingRow.TapGrid("tapGrid", s.effectiveTapGrid, s.customTapGridEnabled, enabled = s.customTapGridEnabled) },
            ),
            Specs.toggle("invertHardwareKeys", { it.invertHardwareKeys }, { s, v -> s.copy(invertHardwareKeys = v) }),
            Specs.toggle(
                "hardwareKeysFollowReadingDirection",
                { it.hardwareKeysFollowReadingDirection },
                { s, v -> s.copy(hardwareKeysFollowReadingDirection = v) },
            ),
            Specs.toggle(
                "volumeKeysPageTurn",
                { it.volumeKeysPageTurn },
                { s, v -> s.copy(volumeKeysPageTurn = v) },
                offered = { it.supportsVolumeKeys },
            ),
            Specs.intSlider(
                "volumeKeyScrollPercent",
                ComicReaderSettings.MIN_VOLUME_SCROLL,
                100,
                10,
                { it.volumeKeyScrollPercent },
                { s, v -> s.copy(volumeKeyScrollPercent = v) },
                offered = { it.supportsVolumeKeys },
                enabled = { s, _ -> s.volumeKeysPageTurn },
            ),
            Specs.toggle(
                "tapToPauseInsteadOfHold",
                { it.tapToPauseInsteadOfHold },
                { s, v -> s.copy(tapToPauseInsteadOfHold = v) },
                offered = notOnDesktop,
            ),
            Specs.toggle(
                "showActionsOnLongTap",
                { it.showActionsOnLongTap },
                { s, v -> s.copy(showActionsOnLongTap = v) },
                hint = { if (it.customTapGridEnabled) "showActionsOnLongTap_grid_summary" else null },
                offered = notOnDesktop,
            ),
        )

    val loadingAndStorage: List<SettingSpec<ComicReaderSettings>> =
        listOf(
            Specs.toggle("autoDeleteReadChapters", { it.autoDeleteReadChapters }, { s, v -> s.copy(autoDeleteReadChapters = v) }),
            Specs.choice("preloadPolicy", NetworkGate.entries, { it.preloadPolicy }, { s, v -> s.copy(preloadPolicy = v) }),
            Specs.choice("cacheAhead", CacheAhead.entries, { it.cacheAhead }, { s, v -> s.copy(cacheAhead = v) }),
            // The sharpening pass costs memory a Light device does not have.
            Specs.toggle(
                "sharperPages",
                { it.sharperPages },
                { s, v -> s.copy(sharperPages = v) },
                offered = { it.tier != PerformanceTier.Light },
            ),
            // AI upscaling of strip pages, offered only where the device's own measurement says a page takes about as long as reading it.
            Specs.toggle(
                "upscaleWebtoonPages",
                { it.upscaleWebtoonPages },
                { s, v -> s.copy(upscaleWebtoonPages = v) },
                offered = { it.pageUpscaling != PageUpscaling.Unavailable },
                enabled = { _, device -> device.pageUpscaling == PageUpscaling.Ready },
                deviceHint = { _, device -> if (device.pageUpscaling == PageUpscaling.Checking) "upscaleWebtoonPages_checking" else null },
            ),
        )
}
