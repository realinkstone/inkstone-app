package moe.boundless.desktop.ui.more

import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder

/** Opens the mail program of the system on a new message. */
internal object MailLink {
    private const val SUBJECT = "Reader Support"

    /** The `mailto:` address for a message to [address], with the subject support asks for. */
    fun uri(address: String): URI = URI("mailto:$address?subject=" + URLEncoder.encode(SUBJECT, Charsets.UTF_8).replace("+", "%20"))

    /** Opens a message to [address]. False when the system has no mail program to give it to. */
    fun compose(address: String): Boolean {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.MAIL)) return false
        return runCatching { Desktop.getDesktop().mail(uri(address)) }.isSuccess
    }
}
