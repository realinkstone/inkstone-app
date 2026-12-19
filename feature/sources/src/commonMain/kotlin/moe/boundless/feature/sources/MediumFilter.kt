package moe.boundless.feature.sources

import moe.boundless.core.model.SourceMedium

/** The All, Comics and Novels switch of the sources screens. */
public enum class MediumFilter {
    All,
    Comics,
    Novels,
    Video,
}

/**
 * Whether a source of [medium] shows under this filter. A source that mixes both catalogs shows under Comics and under
 * Novels, because it has both, as in the Flutter app.
 */
public fun MediumFilter.matches(medium: SourceMedium): Boolean =
    when (this) {
        MediumFilter.All -> true
        MediumFilter.Comics -> medium == SourceMedium.Comics || medium == SourceMedium.Both
        MediumFilter.Novels -> medium == SourceMedium.Novel || medium == SourceMedium.Both
        MediumFilter.Video -> medium == SourceMedium.Video
    }
