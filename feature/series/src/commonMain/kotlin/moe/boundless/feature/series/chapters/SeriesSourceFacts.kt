package moe.boundless.feature.series.chapters

import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium

/**
 * The parts of an installed source the series page reads. The installed list also emits on a pin, a version, a setting and a
 * move, so the page compares these and reacts only when one differs (design section 5.5).
 */
internal data class SeriesSourceFacts(
    val name: String,
    val medium: SourceMedium,
    val enabled: Boolean,
    val declaredRating: SourceContentRating,
    val ratingOverride: SourceContentRating?,
)

/** What the page reads of this source. */
internal fun InstalledSource.seriesFacts(): SeriesSourceFacts =
    SeriesSourceFacts(
        name = name,
        medium = medium,
        enabled = enabled,
        declaredRating = rating,
        ratingOverride = ratingOverride,
    )

/** Whether a page of [source], which is null when it is not installed, may be loaded under [rules]. */
internal fun isOpenable(
    source: InstalledSource?,
    rules: ContentRules,
): Boolean = source != null && source.enabled && !rules.isSourceLocked(source)
