package moe.boundless.kmp.updates

import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.TitleNotification

/** Whether the lock screen shows a notification's text. The framework values are applied by [NotificationPoster]. */
internal enum class LockScreenVisibility {
    /** The text shows once the device is unlocked. */
    Private,

    /** Nothing shows on the lock screen, for a title the reader keeps out of sight. */
    Secret,
}

/** The expanded list of a grouped summary. */
internal data class InboxStyleSpec(
    val lines: List<String>,
    val contentTitle: String,
    val summaryText: String,
)

/** One system notification as plain values, so its content and id are tested without the framework. */
internal data class AndroidNotificationSpec(
    val id: Int,
    val title: String,
    val text: String,
    val visibility: LockScreenVisibility,
    val groupKey: String,
    /** The list shown when the notification is expanded, or null for plain text. */
    val inbox: InboxStyleSpec?,
    /** The link a tap opens: an ACTION_VIEW of this address in the app's activity. */
    val contentLink: String,
)

/** The channel the update notifications are posted on. Its name and description are string resources. */
internal object UpdatesChannel {
    const val ID: String = "library_updates"
}

/** The mapping of the shared notification content to Android notifications, with the ids and the group of the Flutter app. */
internal object NotificationSpecs {
    /** The grouped summary's id. Clear of the streak reminder's 9001 and the error notifications of the Flutter app. */
    const val GROUPED_ID: Int = 9101

    /** The first id of the per title banners. */
    const val TITLE_BASE_ID: Int = 9110

    private const val TITLE_ID_MASK: Int = 0x3fffffff

    /** The group the update notifications share. */
    const val GROUP_KEY: String = "moe.boundless.kmp.LIBRARY_UPDATES"

    /** Opens the Library. The Flutter notifications carry no payload and land on the Library too. */
    const val LIBRARY_LINK: String = "boundless://library"

    /** The notifications to post for [content], one per title or the one grouped summary. */
    fun of(content: NewChaptersNotification): List<AndroidNotificationSpec> =
        when (content) {
            is NewChaptersNotification.PerTitle -> content.items.mapIndexed { index, item -> banner(index, item) }
            is NewChaptersNotification.Grouped -> listOf(summary(content))
        }

    /** The id of the banner of the title [key]: stable, so a later check updates that title's own banner. */
    fun titleId(key: String): Int = TITLE_BASE_ID + (key.hashCode() and TITLE_ID_MASK)

    private fun banner(
        index: Int,
        item: TitleNotification,
    ): AndroidNotificationSpec =
        AndroidNotificationSpec(
            // An empty key falls back to the place in the batch, as the Flutter code did.
            id = if (item.key.isEmpty()) TITLE_BASE_ID + index else titleId(item.key),
            title = item.title,
            text = item.body,
            visibility = visibility(item.secret),
            groupKey = GROUP_KEY,
            inbox = null,
            contentLink = LIBRARY_LINK,
        )

    private fun summary(content: NewChaptersNotification.Grouped): AndroidNotificationSpec =
        AndroidNotificationSpec(
            id = GROUPED_ID,
            title = content.title,
            // The lock screen shows the first lines of the body, as the Flutter body did.
            text = if (content.lines.isEmpty()) content.summary else content.lines.joinToString("\n"),
            visibility = visibility(content.secret),
            groupKey = GROUP_KEY,
            inbox =
                if (content.lines.isEmpty()) {
                    null
                } else {
                    InboxStyleSpec(lines = content.lines, contentTitle = content.title, summaryText = content.summary)
                },
            contentLink = LIBRARY_LINK,
        )

    private fun visibility(secret: Boolean): LockScreenVisibility =
        if (secret) LockScreenVisibility.Secret else LockScreenVisibility.Private
}
