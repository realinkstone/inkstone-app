package moe.boundless.core.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/*
 * Several sources mark an early access chapter by ending its name with "(Locked, unlocks in 5h 3m)". The shared chapter
 * type has no field for it, so the name is the only place the information exists. These helpers read that suffix. The
 * Flutter app's `chapterDisplayLabel` is not ported: it joins the title and a lock emoji into one string, which is
 * presentation, so each UI draws its own lock icon beside [LockedChapterTitle.title] and [LockedChapterTitle.lockLabel].
 */

private val lockedSuffix = Regex("""\(Locked, unlocks in (.+?)\)\s*$""")
private val lockedSuffixWithSpace = Regex("""\s*\(Locked, unlocks in (.+?)\)\s*$""")
private val hoursAndMinutes = Regex("""^([0-9]+)h\s+([0-9]+)m$""")
private val hoursOnly = Regex("""^([0-9]+)h$""")
private val minutesOnly = Regex("""^([0-9]+)m$""")

/** A chapter name split into its clean title and the countdown text of its lock suffix. */
public data class LockedChapterTitle(
    /** The name without the suffix and without the space before it. The whole name when there is no suffix. */
    val title: String,
    /** The source's own countdown text such as `5h 3m`, `5h`, `3m` or `moments`, untouched. Null when not locked. */
    val lockLabel: String?,
)

/**
 * How long until a locked chapter opens, read from the `(Locked, unlocks in ...)` suffix of [chapterName]: `5h 3m`,
 * `5h`, `3m`, or `moments` (zero). Null for a name without the suffix, and for countdown text in any other shape.
 *
 * The value is only as fresh as the chapter list it came from; the true remaining time is shorter by however long ago
 * the list was fetched.
 */
public fun parseLockedChapterCountdown(chapterName: String): Duration? {
    val text =
        lockedSuffix
            .find(chapterName)
            ?.groupValues
            ?.get(1)
            ?.trim() ?: return null
    if (text == "moments") return Duration.ZERO
    hoursAndMinutes.find(text)?.let { match ->
        val hours = match.groupValues[1].toIntOrNull() ?: return null
        val minutes = match.groupValues[2].toIntOrNull() ?: return null
        return hours.hours + minutes.minutes
    }
    hoursOnly.find(text)?.let { return it.groupValues[1].toIntOrNull()?.hours }
    minutesOnly.find(text)?.let { return it.groupValues[1].toIntOrNull()?.minutes }
    return null
}

/**
 * Splits [chapterName] into a clean title and the suffix's countdown text, so a chapter row can show a lock badge
 * instead of the verbose suffix inline. The label is the source's own text, not derived from
 * [parseLockedChapterCountdown], so the two can never disagree about the same suffix. An unrelated parenthetical such as
 * `(Extra)` is left alone.
 */
public fun splitLockedChapterTitle(chapterName: String): LockedChapterTitle {
    val match = lockedSuffixWithSpace.find(chapterName) ?: return LockedChapterTitle(chapterName, null)
    return LockedChapterTitle(
        title = chapterName.substring(0, match.range.first).trimEnd(),
        lockLabel = match.groupValues[1].trim(),
    )
}
