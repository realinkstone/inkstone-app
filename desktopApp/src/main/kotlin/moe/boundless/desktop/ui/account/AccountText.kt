package moe.boundless.desktop.ui.account

import moe.boundless.desktop.ui.common.Tr

/** The words of the human check that guards the sign in. */
internal object AccountText {
    val CHECK_TITLE: String get() = Tr.t("Verify you are human")
    val CHECK_WAITING: String get() =
        Tr.t(
            "A browser window opened with the check. Tick the box there, and this window carries on by itself.",
        )
    val CHECK_CANCEL: String get() = Tr.t("Cancel")
    val CHECK_CLOSE: String get() = Tr.t("Close")
    val CHECK_TRY_AGAIN: String get() = Tr.t("Try again")
    val CHECK_CLOSED: String get() = Tr.t("The check window was closed before the box was ticked.")
    const val CHECK_NO_BROWSER =
        "Reader shows the check in Microsoft Edge or Google Chrome, and neither was found on this computer. " +
            "Install Microsoft Edge from microsoft.com/edge and try again."
    const val CHECK_NOT_STARTED =
        "The browser did not open its window. Close any other browser windows that are still starting and try again."
    val CHECK_OFFLINE: String get() = Tr.t("boundless.moe could not be reached from the browser. Check your connection and try again.")
    val CHECK_WIDGET: String get() = Tr.t("The check did not appear or reported a problem. Try again in a moment.")
    val CHECK_TIMED_OUT: String get() = Tr.t("The check was not finished in time. Try again.")
}
