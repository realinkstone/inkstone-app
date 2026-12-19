package moe.boundless.feature.reader.settings.specs

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.feature.reader.settings.SettingSpec
import moe.boundless.feature.reader.settings.SpecSection
import moe.boundless.feature.reader.settings.onLargeWindowOnly

/**
 * The comic sections in order. The page follows the table of design section 10.3 (the Flutter General tab's sections, then the
 * Comics tab's); the quick sheet follows the Flutter sheet. Both pick from the same specs by id.
 */
internal object ComicSpecGroups {
    private fun pick(vararg ids: String): List<SettingSpec<ComicReaderSettings>> = ids.map { byId.getValue(it) }

    private val everySpec: List<SettingSpec<ComicReaderSettings>> =
        ComicBehaviorSpecs.chapters +
            ComicBehaviorSpecs.chapterNavigation +
            ComicPageSpecs.display +
            ComicPageSpecs.pageTurning +
            ComicBehaviorSpecs.controls +
            ComicBehaviorSpecs.loadingAndStorage +
            ComicPageSpecs.eink +
            ComicPageSpecs.readingMode +
            ComicPageSpecs.colorFilter +
            ComicPageSpecs.background +
            ComicPageSpecs.readingBehavior +
            ComicPageSpecs.paged +
            ComicPageSpecs.navigation +
            ComicPageSpecs.actions

    private val byId: Map<String, SettingSpec<ComicReaderSettings>> = everySpec.associateBy { it.id }

    val sections: List<SpecSection<ComicReaderSettings>> =
        listOf(
            "chapters" to ComicBehaviorSpecs.chapters,
            "chapterNavigation" to ComicBehaviorSpecs.chapterNavigation,
            "display" to ComicPageSpecs.display,
            "pageTurning" to ComicPageSpecs.pageTurning,
            "controls" to ComicBehaviorSpecs.controls,
            "loadingAndStorage" to ComicBehaviorSpecs.loadingAndStorage,
            "eink" to ComicPageSpecs.eink,
            "readingMode" to ComicPageSpecs.readingMode,
            "colorFilter" to ComicPageSpecs.colorFilter,
            "background" to ComicPageSpecs.background,
            "readingBehavior" to ComicPageSpecs.readingBehavior,
            "paged" to ComicPageSpecs.paged,
            "navigation" to ComicPageSpecs.navigation,
            "actions" to ComicPageSpecs.actions,
        )

    // After Rotation and Privacy, which the holder builds. Spreads and page fit matter on a big window, so a phone leaves them out.
    val quickSections: List<SpecSection<ComicReaderSettings>> =
        listOf(
            "readingMode" to pick("readingMode", "autoDetectWebtoon", "pageCurl"),
            "display" to pick("infoBarEnabled", "einkMode"),
            "colorFilter" to pick("brightness", "contrast", "saturation", "grayscale", "invert", "paperEffect"),
            "dualPage" to
                pick("dualPageSpread", "dualPageOnFoldable", "spine", "spineWidth", "pageEdges") +
                pick("separateFirstPage", "scaleType").map { it.onLargeWindowOnly() },
            "pageSpacing" to listOf(byId.getValue("pageSpacing")) + pick("longStripSidePadding").map { it.onLargeWindowOnly() },
            "autoScrollSpeed" to pick("autoScrollSpeed", "autoPageTurnSeconds"),
            "chapterNavigation" to pick("chapterNavigation"),
            "imageBackground" to pick("imageBackground"),
            "imageDimmer" to pick("dimmerEnabled", "dimmerOpacity", "dimmerColor"),
        )
}
