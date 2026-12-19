package moe.boundless.feature.library.update

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.NotificationText
import moe.boundless.core.model.library.NotificationTexts
import moe.boundless.core.model.library.TitleNotification
import moe.boundless.core.model.library.libraryKey

/** A title a check found new chapters for, as a notification needs it. [blurred] titles are counted and never named. */
internal data class NotifiedTitle(
    val key: String,
    val title: String,
    val newChapters: Int,
    val blurred: Boolean,
)

/**
 * What a check's findings should be shown as, decided from the settings and the titles alone (the Flutter
 * `LibraryUpdateNotificationPlan`). Nothing here posts anything: the platform owns the channel, the ids and the permission.
 */
internal data class NotificationPlan(
    /** One banner per title, at most [NewChaptersNotifications.PER_TITLE_CAP]; empty when a grouped summary is wanted. */
    val perTitle: List<NotifiedTitle> = emptyList(),
    /** The titles behind a grouped summary, the most new chapters first, then by name. */
    val grouped: List<NotifiedTitle> = emptyList(),
) {
    val groupedTitleCount: Int get() = grouped.size
    val groupedChapterCount: Int get() = grouped.sumOf { it.newChapters }
    val isEmpty: Boolean get() = perTitle.isEmpty() && grouped.isEmpty()
}

/**
 * The content of the new chapters notification: a port of `planLibraryUpdateNotifications`, `notificationContentFor` and
 * `groupedNotificationContentFor`. The words come from [NotificationTexts], English until the platform sets its own.
 */
internal object NewChaptersNotifications {
    /** Above this many titles "One Notification Per Title" falls back to one grouped summary. */
    const val PER_TITLE_CAP: Int = 5

    /** How many titles the grouped summary names before "and N more". */
    const val GROUPED_LINES: Int = 8

    private val words: NotificationText get() = NotificationTexts.current

    /**
     * The notification for [arrivals], or null when there is nothing to say. [actionOf] is the Library's rule for a title:
     * Hide drops it before anything is counted, Blur keeps it in the count and out of the words and makes the notification secret.
     */
    fun build(
        arrivals: List<NewChapterArrival>,
        settings: LibraryUpdateSettings,
        actionOf: (NewChapterArrival) -> ContentAction,
    ): NewChaptersNotification? {
        if (!settings.notifyOnNewChapters || arrivals.isEmpty()) return null
        val titles = ArrayList<NotifiedTitle>(arrivals.size)
        for (arrival in arrivals) {
            val action = actionOf(arrival)
            if (action == ContentAction.Hide) continue
            titles += NotifiedTitle(libraryKey(arrival.series), arrival.title, arrival.delta, blurred = action == ContentAction.Blur)
        }
        val plan = plan(titles, settings.notifyOnNewChapters, settings.perTitleNotifications)
        if (plan.isEmpty) return null
        if (plan.perTitle.isNotEmpty()) {
            return NewChaptersNotification.PerTitle(plan.perTitle.map { perTitleContent(it, settings.hideNotificationContent) })
        }
        return groupedContent(plan, settings.hideNotificationContent)
    }

    /**
     * Nothing when notifications are off or no title gained chapters; one banner per title when asked and there are few
     * enough; otherwise one grouped summary.
     */
    fun plan(
        titles: List<NotifiedTitle>,
        notifyOnNewChapters: Boolean,
        perTitleNotifications: Boolean,
    ): NotificationPlan {
        if (!notifyOnNewChapters || titles.isEmpty()) return NotificationPlan()
        if (perTitleNotifications && titles.size <= PER_TITLE_CAP) return NotificationPlan(perTitle = titles)
        val ranked = titles.sortedWith(compareByDescending<NotifiedTitle> { it.newChapters }.thenBy { it.title })
        return NotificationPlan(grouped = ranked)
    }

    /** One banner. A blurred title is generic and secret even with Hide Notification Content off. */
    fun perTitleContent(
        item: NotifiedTitle,
        hideContent: Boolean,
    ): TitleNotification {
        if (hideContent || item.blurred) {
            return TitleNotification(item.key, words.genericTitle(), words.genericBody(), secret = item.blurred)
        }
        return TitleNotification(item.key, oneLine(item.title), words.chaptersBody(item.newChapters), secret = false)
    }

    /** The summary of [plan]: the counts on top, then a line for each title named, eight at most. */
    fun groupedContent(
        plan: NotificationPlan,
        hideContent: Boolean,
    ): NewChaptersNotification.Grouped {
        val secret = plan.grouped.any { it.blurred }
        if (hideContent) return NewChaptersNotification.Grouped(words.genericTitle(), words.genericSummary(), emptyList(), secret)
        val summary = words.groupedSummary(plan.groupedChapterCount, plan.groupedTitleCount)
        val shown = plan.grouped.filter { !it.blurred }.take(GROUPED_LINES)
        if (shown.isEmpty()) return NewChaptersNotification.Grouped(words.genericTitle(), summary, emptyList(), secret)
        val more = plan.groupedTitleCount - shown.size
        val lines = ArrayList<String>(shown.size + 1)
        for (item in shown) lines += "${oneLine(item.title)} +${item.newChapters}"
        if (more > 0) lines += words.more(more)
        return NewChaptersNotification.Grouped(words.genericTitle(), summary, lines, secret)
    }

    // A title can hold line breaks and runs of spaces, and one clean line each is the point of the list. Whitespace is whatever
    // Unicode calls whitespace, a no-break space included, as the Flutter `\s+` was.
    private fun oneLine(title: String): String {
        val line = StringBuilder(title.length)
        var gap = false
        for (char in title) {
            if (char.isWhitespace()) {
                gap = true
            } else {
                if (gap && line.isNotEmpty()) line.append(' ')
                gap = false
                line.append(char)
            }
        }
        return line.toString()
    }
}
