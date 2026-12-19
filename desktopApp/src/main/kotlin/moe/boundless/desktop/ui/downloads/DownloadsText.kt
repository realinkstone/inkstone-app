package moe.boundless.desktop.ui.downloads

import moe.boundless.desktop.ui.common.Tr
import moe.boundless.desktop.ui.data.DataText

/** The words of the download notices the desktop shows outside the app: the tray, the progress line and the finished summary. */
internal object DownloadsText {
    val NOTIFICATION_TITLE: String get() = Tr.t("Downloading chapters")
    val NOTIFICATION_PAUSE: String get() = Tr.t("Pause all")
    val NOTIFICATION_DONE: String get() = Tr.t("Downloads finished")
    val PAUSED_TITLE: String get() = Tr.t("Downloads paused")

    fun notificationChapter(
        title: String,
        chapter: String,
    ): String = "$title, $chapter"

    fun notificationWaiting(active: Int): String =
        if (active ==
            1
        ) {
            Tr.t("1 chapter in progress")
        } else {
            Tr.f("{0} chapters in progress", active)
        }

    fun notificationDone(chapters: Int): String =
        if (chapters == 1) Tr.t("1 chapter downloaded.") else Tr.f("{0} chapters downloaded.", chapters)

    fun notificationFailed(failed: Int): String = if (failed == 1) Tr.t("1 chapter failed.") else Tr.f("{0} chapters failed.", failed)
}
