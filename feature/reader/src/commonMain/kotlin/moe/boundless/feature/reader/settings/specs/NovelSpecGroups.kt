package moe.boundless.feature.reader.settings.specs

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.FlashColor
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.core.model.reader.SpineStyle
import moe.boundless.core.model.reader.SpineWidth
import moe.boundless.core.model.reader.TapZones
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.feature.reader.settings.SettingOption
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingSpec
import moe.boundless.feature.reader.settings.SettingValue
import moe.boundless.feature.reader.settings.SpecSection
import moe.boundless.feature.reader.settings.Specs
import moe.boundless.feature.reader.settings.onlyWhen

/**
 * The novel sections in order, from the table of design section 10.3 for the page and from the Flutter sheet for the quick
 * settings sheet. Text Replacement is a later slice and has no row here.
 */
internal object NovelSpecGroups {
    /** The id of the Reset Novel Reader Settings button. */
    const val RESET_ID: String = "resetNovelReaderSettings"

    // Layout and direction write through withLayout and withDirection so the last paged direction follows, as the top bar does.
    private val layout: SettingSpec<NovelReaderSettings> =
        SettingSpec(
            "readingMode",
            { s, _ ->
                SettingRow.Choice(
                    "readingMode",
                    listOf(SettingOption("scroll"), SettingOption("paged")),
                    if (s.readingMode.isPaged) "paged" else "scroll",
                )
            },
            { s, v ->
                val paged =
                    (v as? SettingValue.Option)?.id?.let {
                        if (it == "paged") {
                            true
                        } else if (it == "scroll") {
                            false
                        } else {
                            null
                        }
                    }
                if (paged == null || paged == s.readingMode.isPaged) s else s.withLayout(paged)
            },
        )

    private val direction: SettingSpec<NovelReaderSettings> =
        SettingSpec(
            "pageDirection",
            { s, _ ->
                if (s.readingMode.isPaged) {
                    SettingRow.Choice(
                        "pageDirection",
                        listOf(SettingOption("ltr"), SettingOption("rtl")),
                        if (s.readingMode.isRtl) "rtl" else "ltr",
                    )
                } else {
                    null
                }
            },
            { s, v ->
                when ((v as? SettingValue.Option)?.id) {
                    "ltr" -> s.withDirection(false)
                    "rtl" -> s.withDirection(true)
                    else -> s
                }
            },
        )

    private val readingMode: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            layout,
            direction,
            Specs.toggle("showReadingStatus", { it.showReadingStatus }, { s, v -> s.copy(showReadingStatus = v) }),
        )

    private val typography: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.choice("font", NovelFont.entries, { it.font }, { s, v -> s.copy(font = v) }),
            Specs.slider(
                "fontSize",
                80.0,
                160.0,
                5.0,
                { it.fontSize },
                { s, v -> s.copy(fontSize = v) },
            ),
            Specs.slider("lineSpacing", 0.8, 2.0, 0.1, { it.lineSpacing }, { s, v -> s.copy(lineSpacing = v) }),
            Specs.slider("paragraphSpacing", 4.0, 32.0, 1.0, { it.paragraphSpacing }, { s, v -> s.copy(paragraphSpacing = v) }),
            Specs.slider("margins", 60.0, 160.0, 5.0, { it.margins }, { s, v -> s.copy(margins = v) }),
            Specs.slider(
                "marginsVertical",
                NovelReaderSettings.MARGINS_VERTICAL_MIN,
                NovelReaderSettings.MARGINS_VERTICAL_MAX,
                5.0,
                { it.marginsVertical },
                { s, v -> s.copy(marginsVertical = v) },
            ),
            Specs.toggle("justify", { it.justify }, { s, v -> s.copy(justify = v) }),
            Specs.toggle("firstLineIndent", { it.firstLineIndent }, { s, v -> s.copy(firstLineIndent = v) }),
        )

    // The page is one of five, the dark page one of two, and the dark page only counts while Auto Dark Page is on.
    private val background: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.choice("textBackground", TextBackground.simpleChoices, { it.textBackground }, { s, v -> s.copy(textBackground = v) }),
            Specs.toggle("autoDarkPage", { it.autoDarkPage }, { s, v -> s.copy(autoDarkPage = v) }),
            Specs.choice(
                "darkPage",
                TextBackground.simpleDarkChoices,
                { it.darkPage },
                { s, v -> s.copy(darkPage = v) },
                shown = { s, _ -> s.autoDarkPage },
            ),
            Specs.toggle("dimmerEnabled", { it.dimmerEnabled }, { s, v -> s.copy(dimmerEnabled = v) }, offered = notOnDesktop),
            Specs.slider(
                "dimmerOpacity",
                0.0,
                80.0,
                5.0,
                { it.dimmerOpacity },
                { s, v -> s.copy(dimmerOpacity = v) },
                enabled = { s, _ -> s.dimmerEnabled },
                offered = notOnDesktop,
            ),
            Specs.choice(
                "dimmerColor",
                DimmerColor.entries,
                { it.dimmerColor },
                { s, v -> s.copy(dimmerColor = v) },
                enabled = { s, _ -> s.dimmerEnabled },
                offered = notOnDesktop,
            ),
        )

    // Two columns need a paged novel in a big window; the spine rows wait for them and the width and edges for a Prominent spine.
    private val page: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.toggle(
                "dualPage",
                { it.dualPage },
                { s, v -> s.copy(dualPage = v) },
                offered = { it.isLargeWindow },
                shown = { s, _ -> s.readingMode.isPaged },
            ),
            Specs.choice(
                "spine",
                SpineStyle.entries,
                { it.spine },
                { s, v -> s.copy(spine = v) },
                shown = { s, d -> s.spreadPossible(d) },
                offered = notOnDesktop,
            ),
            Specs.choice(
                "spineWidth",
                SpineWidth.entries,
                { it.spineWidth },
                { s, v -> s.copy(spineWidth = v) },
                shown = { s, d -> s.spreadPossible(d) && s.spine == SpineStyle.Prominent },
                offered = notOnDesktop,
            ),
            Specs.toggle(
                "pageEdges",
                { it.pageEdges },
                { s, v -> s.copy(pageEdges = v) },
                shown = { s, d -> s.spreadPossible(d) && s.spine == SpineStyle.Prominent },
                offered = notOnDesktop,
            ),
            Specs.toggle("pageCurl", { it.pageCurl }, { s, v -> s.copy(pageCurl = v) }, offered = { it.supportsPageCurl }),
            Specs.toggle(
                "animatePageTransitions",
                { it.animatePageTransitions },
                { s, v -> s.copy(animatePageTransitions = v) },
                offered = notOnDesktop,
            ),
        )

    // A custom grid is on while it is set, so the grid row is always there and says whether it replaces the preset.
    private val inputAndChapters: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.choice("tapZones", TapZones.entries, { it.tapZones }, { s, v -> s.copy(tapZones = v) }),
            Specs.toggle(
                "invertTapZones",
                { it.invertTapZones },
                { s, v -> s.copy(invertTapZones = v) },
                enabled = { s, _ -> s.tapZones != TapZones.Disabled || s.customTapGrid != null },
            ),
            Specs.custom(
                "customTapGrid",
                { s, _ ->
                    SettingRow.TapGrid("customTapGrid", s.effectiveTapGrid ?: ReaderTapGrid.fromPreset(s.tapZones), s.customTapGrid != null)
                },
            ),
            Specs.toggle(
                "volumeKeysPageTurn",
                { it.volumeKeysPageTurn },
                { s, v -> s.copy(volumeKeysPageTurn = v) },
                offered = { it.supportsVolumeKeys },
            ),
            Specs.toggle("invertHardwareKeys", { it.invertHardwareKeys }, { s, v -> s.copy(invertHardwareKeys = v) }),
            Specs.toggle("skipChaptersMarkedRead", { it.skipChaptersMarkedRead }, { s, v -> s.copy(skipChaptersMarkedRead = v) }),
            // Paged mode has nothing to scroll, so the speed leaves the novel sheet rather than sit inert. The range is the comic one, so the row
            // is one control on General and a change there reaches both readers.
            Specs.slider(
                "autoScrollSpeed",
                ComicReaderSettings.MIN_SCROLL_SPEED,
                ComicReaderSettings.MAX_SCROLL_SPEED,
                1.0,
                { it.autoScrollSpeed },
                { s, v -> s.copy(autoScrollSpeed = v) },
                shown = { s, _ -> !s.readingMode.isPaged },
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
                offered = notOnDesktop,
            ),
            Specs.choice("preloadPolicy", NetworkGate.entries, { it.preloadPolicy }, { s, v -> s.copy(preloadPolicy = v) }),
            Specs.toggle("autoDeleteReadChapters", { it.autoDeleteReadChapters }, { s, v -> s.copy(autoDeleteReadChapters = v) }),
        )

    private val display: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.choice(
                "rotationLock",
                RotationLock.entries,
                { it.rotationLock },
                { s, v -> s.copy(rotationLock = v) },
                offered = { !it.rotationLockIgnored },
            ),
            Specs.toggle("fullScreen", { it.fullScreen }, { s, v -> s.copy(fullScreen = v) }),
            Specs.toggle("keepScreenOn", { it.keepScreenOn }, { s, v -> s.copy(keepScreenOn = v) }),
            Specs.toggle("showPageNumber", { it.showPageNumber }, { s, v -> s.copy(showPageNumber = v) }),
        )

    private val eink: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.toggle("einkMode", { it.einkMode }, { s, v -> s.copy(einkMode = v) }, offered = androidOnly),
            Specs.toggle("flashOnPageChange", { it.flashOnPageChange }, { s, v -> s.copy(flashOnPageChange = v) }, offered = notOnDesktop),
            Specs.intSlider(
                "flashEveryPages",
                EinkRefresh.MIN_EVERY_PAGES,
                EinkRefresh.MAX_EVERY_PAGES,
                1,
                { it.flashEveryPages },
                { s, v -> s.copy(flashEveryPages = v) },
                enabled = { s, d -> s.flashTuningOn(d) },
                offered = notOnDesktop,
            ),
            Specs.intSlider(
                "flashDurationMs",
                NovelReaderSettings.MIN_FLASH_MS,
                NovelReaderSettings.MAX_FLASH_MS,
                10,
                { it.flashDurationMs },
                { s, v -> s.copy(flashDurationMs = v) },
                enabled = { s, d -> s.flashTuningOn(d) },
                offered = notOnDesktop,
            ),
            Specs.choice(
                "flashColor",
                FlashColor.entries,
                { it.flashColor },
                { s, v -> s.copy(flashColor = v) },
                enabled = { s, d -> s.flashTuningOn(d) },
                offered = notOnDesktop,
            ),
        )

    // Reset puts the appearance back and leaves how pages turn alone (NovelReaderSettings.RESET_KEYS); it is a button, not a value.
    private val reset: SettingSpec<NovelReaderSettings> =
        Specs.custom(RESET_ID, { _, _ -> SettingRow.Action(RESET_ID, destructive = true) })

    private val actions: List<SettingSpec<NovelReaderSettings>> =
        listOf(
            Specs.choice("markColor", MarkColor.entries, { it.markColor }, { s, v -> s.copy(markColor = v) }),
            Specs.choice("markStyle", MarkStyle.entries, { it.markStyle }, { s, v -> s.copy(markStyle = v) }),
            reset,
        )

    private val everySpec: List<SettingSpec<NovelReaderSettings>> =
        readingMode + typography + background + page + inputAndChapters + display + eink + actions

    private val byId: Map<String, SettingSpec<NovelReaderSettings>> = everySpec.associateBy { it.id }

    private fun pick(vararg ids: String): List<SettingSpec<NovelReaderSettings>> = ids.map { byId.getValue(it) }

    val sections: List<SpecSection<NovelReaderSettings>> =
        listOf(
            "readingMode" to readingMode,
            "typography" to typography,
            "background" to background,
            "page" to page,
            "inputAndChapters" to inputAndChapters,
            "display" to display,
            "eink" to eink,
            "actions" to actions,
        )

    // The Flutter sheet after Rotation and Privacy. The page options only show while the novel is paged, as in the sheet.
    val quickSections: List<SpecSection<NovelReaderSettings>> =
        listOf(
            "readingMode" to
                pick("readingMode", "pageDirection") +
                pick("pageCurl", "dualPage", "spine", "spineWidth", "pageEdges").map { it.onlyWhen { s, _ -> s.readingMode.isPaged } },
            "font" to pick("font"),
            "spacing" to
                pick("fontSize", "lineSpacing", "paragraphSpacing", "margins", "marginsVertical", "justify", "firstLineIndent"),
            "autoScrollSpeed" to pick("autoScrollSpeed"),
            "textBackground" to pick("textBackground", "autoDarkPage"),
            "darkPage" to pick("darkPage"),
            "readingStatus" to pick("showReadingStatus"),
            "navigation" to pick("customTapGrid", "volumeKeysPageTurn", "invertHardwareKeys"),
            "eink" to pick("einkMode", "flashOnPageChange"),
            "dimmer" to pick("dimmerEnabled", "dimmerOpacity", "dimmerColor"),
            "highlights" to pick("showActionsOnLongTap", "markColor", "markStyle"),
            "reset" to pick(RESET_ID),
        )
}
