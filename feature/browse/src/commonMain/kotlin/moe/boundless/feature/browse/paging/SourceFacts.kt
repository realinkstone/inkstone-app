package moe.boundless.feature.browse.paging

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowseSourceItem

/**
 * The parts of an installed source the browse screen reads. The installed list also emits on a version, a setting or a move,
 * so the screen compares these and reacts only when one differs (design section 5.5).
 */
internal data class SourceFacts(
    val name: String,
    val language: String?,
    val medium: SourceMedium,
    val iconUrl: String?,
    val pinned: Boolean,
    val enabled: Boolean,
    val declaredRating: SourceContentRating,
    val ratingOverride: SourceContentRating?,
    val pinnedFeedIds: List<String>,
)

/** What the screen reads of this source. */
internal fun InstalledSource.facts(): SourceFacts =
    SourceFacts(
        name = name,
        language = language,
        medium = medium,
        iconUrl = iconUrl,
        pinned = pinned,
        enabled = enabled,
        declaredRating = rating,
        ratingOverride = ratingOverride,
        pinnedFeedIds = pinnedFeedIds,
    )

/** Whether [source], which is null when it is not installed, can be browsed under [rules]. */
internal fun availabilityOf(
    source: InstalledSource?,
    rules: ContentRules,
): BrowseAvailability =
    when {
        source == null -> BrowseAvailability.NotInstalled
        !source.enabled -> BrowseAvailability.Disabled
        rules.isSourceLocked(source) -> BrowseAvailability.Locked
        else -> BrowseAvailability.Ready
    }

/** The tile of this source. A source icon address that is blank is no icon. */
internal fun InstalledSource.toBrowseItem(locked: Boolean): BrowseSourceItem =
    BrowseSourceItem(
        id = id,
        name = name,
        language = language,
        medium = medium,
        rating = effectiveRating,
        icon = iconUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = id) },
        pinned = pinned,
        locked = locked,
    )
