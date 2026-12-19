package moe.boundless.feature.library.update

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.model.ratingFloor
import moe.boundless.core.model.security.SafetySurface
import kotlin.time.Instant

/** What a check counted, for the status record and the report. */
internal class UpdateTotals(
    val attempted: Int,
    val failed: Int,
    val updated: Int,
    val unreachable: Int,
    val arrivals: List<NewChapterArrival>,
)

/** Ends a check that ran to its end: records its status and builds the report, with the notification for a background check. */
internal class UpdateReporter(
    private val services: UpdateServices,
    private val request: LibraryUpdateRequest,
    private val settings: LibraryUpdateSettings,
    private val plan: UpdatePlan,
    private val sources: Map<String, InstalledSource>,
    private val content: ContentRules,
    private val startedAt: Instant,
) {
    suspend fun finish(
        lanes: List<UpdateLane>,
        totals: UpdateTotals,
    ): LibraryUpdateReport {
        val now = services.clock.now()
        val durationMs = (now - startedAt).inWholeMilliseconds
        val perSource =
            lanes
                .filter { it.attempted > 0 || it.tripped }
                .associate { it.sourceId to SourceSweepStat(it.attempted, it.failed, it.elapsedMs, it.tripped) }
        val skipped = plan.skippedUpFront + totals.unreachable
        record(
            LibraryUpdateStatus(
                atEpochMillis = now.toEpochMilliseconds(),
                trigger = request.trigger,
                checked = totals.attempted,
                skipped = skipped,
                updated = totals.updated,
                failed = totals.failed,
                skippedMissing = plan.skippedMissing,
                skippedDisabled = plan.skippedDisabled,
                skippedUnreachable = totals.unreachable,
                durationMs = durationMs,
                sources = perSource,
            ),
        )
        val background = request.trigger == UpdateTrigger.Background
        if (background && totals.failed > 0) {
            val note = "Background library update check failed for ${totals.failed} of ${totals.attempted} checked titles."
            services.errorLog.record(note, LogLevel.Warning)
        }
        return LibraryUpdateReport(
            trigger = request.trigger,
            checked = totals.attempted,
            skipped = skipped,
            updated = totals.updated,
            failed = totals.failed,
            skippedMissing = plan.skippedMissing,
            skippedDisabled = plan.skippedDisabled,
            skippedUnreachable = totals.unreachable,
            durationMs = durationMs,
            sources = perSource,
            arrivals = totals.arrivals,
            notification = if (background) notificationFor(totals.arrivals) else null,
        )
    }

    private suspend fun record(status: LibraryUpdateStatus) {
        val recorded = services.statusStore.record(status)
        if (recorded is Outcome.Failure) {
            services.errorLog.record("Library update could not record its result: ${recorded.error.message}", LogLevel.Error)
        }
    }

    // The Library's own rule for a title decides who may be named: a hidden title is gone, a blurred one is counted and anonymous.
    private suspend fun notificationFor(arrivals: List<NewChapterArrival>): NewChaptersNotification? {
        if (arrivals.isEmpty() || !settings.notifyOnNewChapters) return null
        val rules = content.forLibrary(services.libraryContent.actions.first())
        return NewChaptersNotifications.build(arrivals, settings) { arrival ->
            val source = sources[arrival.series.sourceId]
            val safety = rules.safetyOf(arrival.series, arrival.contentRating, source)
            when {
                // A title the Library hides is gone before anything is counted, and never sends a notification.
                rules.safety.isSourceHidden(arrival.series.sourceId) || rules.safety.libraryHides(safety) -> {
                    ContentAction.Hide
                }

                else -> {
                    val action = rules.actionFor(arrival.series, source, arrival.contentRating)
                    // The Update Notifications level counts the title and leaves it out of the words, as a blurred one is.
                    if (action == ContentAction.Show &&
                        rules.safety.hides(SafetySurface.UpdateNotifications, safety)
                    ) {
                        ContentAction.Blur
                    } else {
                        action
                    }
                }
            }
        }
    }
}
