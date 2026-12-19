package moe.boundless.feature.shell.widgets

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef

/** The title the Continue Reading widgets show: the last one read that the Home Widget level of Source Safety does not hide. */
public data class WidgetContinue(
    val series: SeriesRef,
    val title: String,
    val chapter: String?,
    val source: String?,
    /** How far into the chapter, 0 to 1. */
    val progress: Double,
    val cover: ImageRef?,
)

/** One title of the Library widgets, with the chapters that arrived since the reader last looked. */
public data class WidgetUpdate(
    val series: SeriesRef,
    val title: String,
    val newChapters: Int,
    val cover: ImageRef?,
)

/** One Library title for the system's own search, which finds it by name and opens its page. */
public data class WidgetTitle(
    val series: SeriesRef,
    val title: String,
    val source: String?,
    val cover: ImageRef?,
)

/**
 * Everything the Home Screen widgets draw (the Flutter `HomeWidgetSyncService` keys), decided in one place so the widget views hold
 * no logic. [brand] and [accent] are the reader's accent as opaque ARGB, four and two stops.
 */
public data class WidgetSnapshot(
    val continueReading: WidgetContinue?,
    val streakDays: Int,
    /** The longest run the reader has had, here or on the account. */
    val bestStreakDays: Int,
    /** Whether today is already part of the streak. A streak with no reading yet today is still alive until the day ends. */
    val readToday: Boolean,
    /** Minutes read on each of the last [WidgetSnapshots.DAYS] days, the oldest first and today last. */
    val dailyMinutes: List<Int>,
    /** Minutes read in each hour of the day (0 is midnight to one) over the same days. */
    val hourlyMinutes: List<Int>,
    /** New chapters over every visible title, not only the ones listed. */
    val newChapters: Int,
    val updatedTitles: Int,
    /** The titles with the most new chapters first, at most [WidgetSnapshots.MAX_UPDATES]. */
    val updates: List<WidgetUpdate>,
    val brand: List<Int>,
    val accent: List<Int>,
    /** The visible Library titles the system's search lists, at most [WidgetSnapshots.MAX_TITLES]. Empty where the platform has no such search. */
    val titles: List<WidgetTitle> = emptyList(),
)

/** Hands a snapshot to the platform, which draws it. A call returns at once; the platform does its own work later. */
public fun interface WidgetPublisher {
    /** Makes [snapshot] what the widgets show. */
    public fun publish(snapshot: WidgetSnapshot)
}

/** The publisher of a platform with no widgets. */
public object NoWidgets : WidgetPublisher {
    override fun publish(snapshot: WidgetSnapshot): Unit = Unit
}
