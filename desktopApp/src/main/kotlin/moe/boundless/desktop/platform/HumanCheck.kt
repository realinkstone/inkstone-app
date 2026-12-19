package moe.boundless.desktop.platform

/**
 * The human check boundless.moe asks for before it signs anyone in or makes an account: hCaptcha's own checkbox, which a person
 * ticks. Nothing here tries to get around it. The site key is registered to the origin `https://boundless.moe`, so the checkbox has to
 * be shown by a page that really is on that origin; [ChromiumHumanCheck] does that in a browser window of the person's own.
 */
internal fun interface HumanCheck {
    /** Shows the check and waits for the person. The answer is a token to send with the sign in, or why there is none. */
    suspend fun solve(request: HumanCheckRequest): HumanCheckResult
}

/** What the check is shown with. [dark] picks the theme of the checkbox so it sits well beside the app. */
internal data class HumanCheckRequest(
    val dark: Boolean,
)

internal sealed interface HumanCheckResult {
    /** The person passed the check. The token works once, within about two minutes. */
    data class Passed(
        val token: String,
    ) : HumanCheckResult

    /** The person closed the window, or the sign in was cancelled, before the check was passed. */
    data object Closed : HumanCheckResult

    /** The check could not be shown or finished. */
    data class Failed(
        val reason: HumanCheckFailure,
    ) : HumanCheckResult
}

/** Why a check could not be shown or finished. Each has its own sentence in the dialog. */
internal enum class HumanCheckFailure {
    /** No Microsoft Edge or Google Chrome was found to show the check in. */
    NoBrowser,

    /** The browser was found but did not open its window. */
    BrowserDidNotStart,

    /** The window opened and boundless.moe could not be reached in it, usually because the computer is offline. */
    Offline,

    /** boundless.moe loaded, but the checkbox did not appear or reported an error. */
    WidgetFailed,

    /** Nobody finished the check for a few minutes. */
    TimedOut,
}
