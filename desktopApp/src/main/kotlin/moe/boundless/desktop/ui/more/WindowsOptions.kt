package moe.boundless.desktop.ui.more

/** The sentence under the Start with Windows switch. */
internal fun startWithWindowsSubtitle(available: Boolean): String =
    if (available) {
        "Open Reader, minimized, when you sign in to Windows."
    } else {
        "Available in the installed app, not when run from the sources."
    }
