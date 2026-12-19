package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.feature.library.LibraryUpdatesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.libupd_trigger_background
import moe.boundless.ui.app.resources.libupd_trigger_launch
import moe.boundless.ui.app.resources.libupd_trigger_manual
import org.jetbrains.compose.resources.StringResource
import kotlin.math.roundToInt

/** What the Categories to Check row says: all of them, or how many of how many. */
internal sealed interface ShelvesSummary {
    /** Every shelf and Uncategorized are checked. */
    data object All : ShelvesSummary

    /** [on] of [total] rows are checked. */
    data class Some(
        val on: Int,
        val total: Int,
    ) : ShelvesSummary
}

/** How long a check took, in the unit that reads best. */
internal sealed interface DurationText {
    /** Under a second: "850 ms". */
    data class Millis(
        val millis: Long,
    ) : DurationText

    /** Under a minute: "12.5 s". */
    data class Seconds(
        val seconds: Double,
    ) : DurationText

    /** A minute or more: "2 min 5 s". */
    data class Minutes(
        val minutes: Long,
        val seconds: Long,
    ) : DurationText
}

/** Why a check left titles out. */
internal enum class SkipKind {
    /** The title's source is not installed. */
    Missing,

    /** The title's source is switched off. */
    Disabled,

    /** The title's source stopped answering, so the rest of its titles were cut. */
    Unreachable,
}

/** One line of the Last Check card about titles that were left out: how many, and why. */
internal data class SkipNote(
    val kind: SkipKind,
    val count: Int,
)

/** A source's share of the last check, as the card lists it. */
internal data class SourceLine(
    val sourceId: String,
    val checked: Int,
    val failed: Int,
    val tripped: Boolean,
    val duration: DurationText,
)

/** The rules of the Library Updates page (design section 5.5). */
internal object LibraryUpdatesRules {
    /** At most this many sources are listed under By Source, the slowest first. */
    const val SOURCE_LINES: Int = 8

    /**
     * Whether the page tells the reader that notifications are off. Checks that notify are on, and the system will not show them:
     * the permission was refused, or the app's notifications are switched off. The checks themselves carry on.
     */
    fun noticeVisible(
        settings: LibraryUpdateSettings,
        notificationsOn: Boolean,
    ): Boolean = settings.autoCheckEnabled && settings.notifyOnNewChapters && !notificationsOn

    /** The summary of the shelves a check includes, the Flutter `categoriesToCheckSummary`. */
    fun shelvesSummary(state: LibraryUpdatesUiState): ShelvesSummary {
        val total = state.totalCount
        val on = state.includedCount
        return if (on == total) ShelvesSummary.All else ShelvesSummary.Some(on, total)
    }

    /** Update All does nothing while a check runs, as the button of the Flutter page did. */
    fun updateAllEnabled(progress: LibraryUpdateProgress): Boolean = !progress.running

    /** Whether the Update All card shows a bar: a check runs and its total is known. */
    fun showsProgress(progress: LibraryUpdateProgress): Boolean = progress.running && progress.total > 0

    /** How far the running check is, 0 to 1. */
    fun progressFraction(progress: LibraryUpdateProgress): Float {
        if (progress.total <= 0) return 0f
        return (progress.done.toFloat() / progress.total).coerceIn(0f, 1f)
    }

    /** The unit a duration is shown in: milliseconds, seconds with a tenth, or minutes and seconds. */
    fun durationOf(millis: Long): DurationText =
        when {
            millis < MILLIS_PER_SECOND -> DurationText.Millis(millis.coerceAtLeast(0))
            millis < MILLIS_PER_MINUTE -> DurationText.Seconds(millis / MILLIS_PER_SECOND.toDouble())
            else -> DurationText.Minutes(millis / MILLIS_PER_MINUTE, (millis % MILLIS_PER_MINUTE) / MILLIS_PER_SECOND)
        }

    /** The sources of the last check, the one that waited longest first, as many as fit. Equal times keep the id order. */
    fun sourceLines(sources: Map<String, SourceSweepStat>): List<SourceLine> =
        sources.entries
            .sortedWith(compareByDescending<Map.Entry<String, SourceSweepStat>> { it.value.elapsedMs }.thenBy { it.key })
            .take(SOURCE_LINES)
            .map { (id, stat) -> SourceLine(id, stat.checked, stat.failed, stat.tripped, durationOf(stat.elapsedMs)) }

    /** The notes about titles the last check left out, in the Flutter order, only the ones with a count. */
    fun skipNotes(status: LibraryUpdateStatus): List<SkipNote> =
        buildList {
            if (status.skippedMissing > 0) add(SkipNote(SkipKind.Missing, status.skippedMissing))
            if (status.skippedDisabled > 0) add(SkipNote(SkipKind.Disabled, status.skippedDisabled))
            if (status.skippedUnreachable > 0) add(SkipNote(SkipKind.Unreachable, status.skippedUnreachable))
        }

    /** The words for what started the last check. */
    fun triggerRes(trigger: UpdateTrigger): StringResource =
        when (trigger) {
            UpdateTrigger.Background -> Res.string.libupd_trigger_background
            UpdateTrigger.Launch -> Res.string.libupd_trigger_launch
            UpdateTrigger.Manual -> Res.string.libupd_trigger_manual
        }

    /** [value] seconds with one decimal: 12.5. */
    fun seconds(value: Double): String {
        val tenths = (value * TENTHS).roundToInt()
        return "${tenths / TENTHS}.${tenths % TENTHS}"
    }

    private const val TENTHS = 10
    private const val MILLIS_PER_SECOND = 1000L
    private const val MILLIS_PER_MINUTE = 60_000L
}
