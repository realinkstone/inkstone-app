package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating

/**
 * What the Edit Details sheet starts from: the display title and content rating the reader gave one title, kept on this device. The
 * title as the source calls it is never changed.
 */
public data class TitleDetails(
    /** The title as the source calls it: the hint of the field, and what clearing it goes back to. */
    val originalTitle: String,
    /** The display title the reader gave, or empty for the original. */
    val title: String,
    /** The rating the reader raised the title to (Mature or Restricted), or null for the default. */
    val rating: ContentRating?,
    /** The ratings the sheet offers after Default. Unrestricted shows once it is unlocked, or when the title already has it. */
    val ratingChoices: List<ContentRating>,
)
