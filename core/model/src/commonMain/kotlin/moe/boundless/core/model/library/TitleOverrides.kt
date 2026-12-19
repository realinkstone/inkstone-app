package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef

/** The reader's own display title and content rating for one title, kept on this device (the Flutter `TitleOverride`). */
public data class TitleOverride(
    /** What the reader calls the title, or null for the original. Never blank, never longer than [TitleOverrides.TITLE_LIMIT]. */
    val title: String? = null,
    /** Mature or Restricted only: an override can raise how a title is gated and never lower it. Null for none. */
    val rating: ContentRating? = null,
    /** Epoch milliseconds of the last edit, what a restore merges by. */
    val updatedAt: Long = 0,
) {
    /** True when it changes nothing. */
    val isEmpty: Boolean get() = title == null && rating == null
}

/**
 * Per title display titles and content ratings that belong to this device (the Flutter `TitleOverrideStore` without its storage).
 * They are kept out of the Library on purpose: the Library syncs, and an override must also work for a title that is not saved.
 * Keyed like a Library entry, `sourceId:mangaId`. The original title is never changed. Every edit returns a new value, and the same
 * instance when nothing changed.
 */
public data class TitleOverrides(
    val entries: Map<String, TitleOverride> = emptyMap(),
) {
    /** The ratings of the titles that have one, by key, for the content rules. */
    public val ratings: Map<String, ContentRating> by lazy {
        entries.mapNotNull { (key, value) -> value.rating?.let { key to it } }.toMap()
    }

    /** The override of [series], or null. */
    public operator fun get(series: SeriesRef): TitleOverride? = entries[libraryKey(series)]

    /** The title the reader gave [series], or [fallback] for the original. */
    public fun displayTitle(
        series: SeriesRef,
        fallback: String,
    ): String = entries[libraryKey(series)]?.title ?: fallback

    /** The rating the reader raised [series] to, or null. */
    public fun ratingOf(series: SeriesRef): ContentRating? = entries[libraryKey(series)]?.rating

    /**
     * The keys of the titles whose own display title holds [needle] (lower case), for the Library and History searches, which find a
     * title by its original and by its display title.
     */
    public fun keysMatching(needle: String): Set<String> {
        if (needle.isEmpty()) return emptySet()
        return entries.filterValues { it.title?.lowercase()?.contains(needle) == true }.keys
    }

    /**
     * Replaces both fields for [series]. A blank [title] and a null [rating] remove the override. The title is trimmed and capped
     * ([cleanDisplayTitle]); [ContentRating.Unknown] is no rating.
     */
    public fun setDetails(
        series: SeriesRef,
        title: String?,
        rating: ContentRating?,
        now: Long,
    ): TitleOverrides {
        val key = libraryKey(series)
        val cleaned = cleanDisplayTitle(title)
        val raised = rating?.takeIf { it != ContentRating.Unknown }
        val existing = entries[key]
        if (existing?.title == cleaned && existing?.rating == raised) return this
        if (cleaned == null && raised == null) return if (existing == null) this else TitleOverrides(entries - key)
        return TitleOverrides(entries + (key to TitleOverride(cleaned, raised, now)))
    }

    /**
     * This value with [incoming] merged in, as a restore does: an override goes in when this device has none for the title or has
     * an older one, so an edit made here since the file was written is kept. The same instance comes back when nothing changed.
     */
    public fun merge(incoming: TitleOverrides): TitleOverrides {
        var merged: MutableMap<String, TitleOverride>? = null
        for ((key, value) in incoming.entries) {
            val local = entries[key]
            if (local != null && local.updatedAt >= value.updatedAt) continue
            if (merged == null) merged = LinkedHashMap(entries)
            merged[key] = value
        }
        return if (merged == null) this else TitleOverrides(merged)
    }

    /** The limits of an override. */
    public companion object {
        /** The longest display title, in characters (code points). */
        public const val TITLE_LIMIT: Int = 120

        /**
         * The ratings the details sheet offers on top of the default: Mature, and Unrestricted only once it is unlocked or already
         * set. The default (no rating) is always the first choice and is not in the list.
         */
        public fun ratingChoices(
            unrestrictedUnlocked: Boolean,
            current: ContentRating?,
        ): List<ContentRating> =
            buildList {
                add(ContentRating.Mature)
                if (unrestrictedUnlocked || current == ContentRating.Restricted) add(ContentRating.Restricted)
            }
    }
}

/** [raw] trimmed and cut to [TitleOverrides.TITLE_LIMIT] characters, or null when nothing is left. */
public fun cleanDisplayTitle(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    var points = 0
    var end = 0
    while (end < trimmed.length && points < TitleOverrides.TITLE_LIMIT) {
        end += if (trimmed[end].isHighSurrogate() && end + 1 < trimmed.length && trimmed[end + 1].isLowSurrogate()) 2 else 1
        points++
    }
    return trimmed.substring(0, end).trimEnd().ifEmpty { null }
}
