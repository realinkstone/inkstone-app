package moe.boundless.desktop.ui.network

import moe.boundless.desktop.ui.common.Tr
import moe.boundless.feature.settings.network.security.SecurityOutcome

/** The words of the Security Checks sheet of the Network page. */
internal object NetworkText {
    val NOTHING: String get() = Tr.t("Nothing needs you right now.")
    val CHECKS_TITLE: String get() = Tr.t("Security checks")
    val CHECKS_INTRO: String get() = Tr.t("Some sites ask you to confirm you are human. We handle what we can in the background.")
    val CHECKS_NEEDS: String get() = Tr.t("Needs you")
    val CHECKS_CHECKING: String get() = Tr.t("Checking")
    val CHECKS_FAILED: String get() = Tr.t("Couldn’t verify")
    val CHECKS_VERIFIED: String get() = Tr.t("Verified")
    val NEEDS_REASON: String get() = Tr.t("This site wants a quick check from you.")
    val CHECKING_REASON: String get() = Tr.t("Checking now")
    val VERIFY: String get() = Tr.t("Verify in Browser")
    val TRY_NOW: String get() = Tr.t("Try now")
    val FORGET: String get() = Tr.t("Forget")
    val CHECKS_FOOTER: String get() = Tr.t("The browser only opens when you choose. Finish the check there and we take it from here.")
    const val NO_BROWSER =
        "The browser that finishes a check is not in this app yet, so these sites cannot be verified here. " +
            "Saved checks can still be forgotten."

    fun failedReason(time: String): String = Tr.f("Couldn’t verify. We’ll try again after {0}.", time)

    fun verifiedUntil(time: String): String = Tr.f("Good until {0}", time)

    fun outcome(outcome: SecurityOutcome): String =
        when (outcome) {
            SecurityOutcome.Verified -> Tr.t("Verified.")
            SecurityOutcome.NotCleared -> Tr.t("The check didn’t clear. Try again when you are ready.")
            SecurityOutcome.Forgotten -> Tr.t("Saved check forgotten. The site may ask again.")
            SecurityOutcome.ForgetFailed -> Tr.t("Couldn’t forget it. Try again.")
        }
}
