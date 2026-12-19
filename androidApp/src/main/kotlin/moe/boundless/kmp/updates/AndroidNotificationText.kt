package moe.boundless.kmp.updates

import android.content.Context
import moe.boundless.core.model.library.NotificationText
import moe.boundless.kmp.R

/** The words of the new chapters notification from the app's resources, so they follow the language chosen in the app. */
class AndroidNotificationText(
    private val context: Context,
) : NotificationText {
    override fun genericTitle(): String = context.getString(R.string.update_notice_title)

    override fun genericBody(): String = context.getString(R.string.update_notice_body)

    override fun genericSummary(): String = context.getString(R.string.update_notice_summary)

    override fun chaptersBody(chapters: Int): String =
        context.resources.getQuantityString(R.plurals.update_notice_chapters, chapters, chapters)

    override fun groupedSummary(
        chapters: Int,
        titles: Int,
    ): String {
        val named = context.resources.getQuantityString(R.plurals.update_notice_titles, titles, titles)
        return context.resources.getQuantityString(R.plurals.update_notice_across, chapters, chapters, named)
    }

    override fun more(titles: Int): String =
        context.getString(R.string.update_notice_more, context.resources.getQuantityString(R.plurals.update_notice_titles, titles, titles))
}
