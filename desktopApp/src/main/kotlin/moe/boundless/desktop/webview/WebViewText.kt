package moe.boundless.desktop.webview

import moe.boundless.desktop.ui.common.Tr

/** The words of the browser windows, the same English as the Android overlay with the clicks of a mouse in place of taps. */
internal object WebViewText {
    val VIEWER_INSTRUCTION: String get() = Tr.t("Pass the check below. The episode starts by itself when you have, and this closes.")

    fun viewerTitle(host: String): String = Tr.f("Pass the check to play: {0}", host)

    val DONE: String get() = Tr.t("Done")
    val CHECK_INSTRUCTION: String get() = Tr.t("Finish the check below. This closes by itself when you're done.")
    val LOGIN_INSTRUCTION: String get() = Tr.t("Log in on the page below, then click Done.")
    val LOGIN_MISSING: String get() = Tr.t("No login found yet. Log in on the page below, then click Done again.")

    /** The error log line and the notice for a browser that could not start. */
    val START_FAILED: String get() = Tr.t("The browser could not start.")

    /** What a page is told when it was asked for and the browser component could not be had. */
    val BROWSER_MISSING: String get() = Tr.t("There is no browser to show the page: install Microsoft Edge or Google Chrome and try again.")

    /** The notices of the optional browser component, which a PC with neither Edge nor Chrome downloads on first need. */
    val DOWNLOAD_READY: String get() = Tr.t("The browser component is ready.")
    const val NOT_PUBLISHED =
        "Inkstone could not find its browser component on the release page. Install Microsoft Edge or Google Chrome, or try again later."
    val CHECKSUM_FAILED: String get() =
        Tr.t(
            "The browser component did not match its published checksum, so it was not used. Try again later.",
        )

    fun downloading(megabytes: Int): String =
        Tr.f("This PC has no Microsoft Edge or Google Chrome, so Inkstone is downloading a browser of its own (about {0} MB) ", megabytes) +
            Tr.t("for security checks and logins. This happens once.")

    fun downloadProgress(percent: Int): String = Tr.f("Downloading the browser component: {0} percent.", percent)

    fun downloadFailed(reason: String): String =
        Tr.f("The browser component could not be downloaded ({0}). Check your connection and try again.", reason)

    fun checkTitle(host: String): String = Tr.f("Security check for {0}", host)

    fun loginTitle(host: String): String = Tr.f("Log in to {0}", host)
}
