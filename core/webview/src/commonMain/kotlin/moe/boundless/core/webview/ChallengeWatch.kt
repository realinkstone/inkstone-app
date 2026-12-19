package moe.boundless.core.webview

/**
 * The rules both platform hosts follow while a Cloudflare check loads, so a page behaves the same in an Android WebView and a
 * WKWebView. A host reads the page about every [POLL_MILLIS] and feeds what it saw to one [ChallengeWatch] per solve.
 */
public object ChallengePage {
    /** How often the host reads the page. */
    public const val POLL_MILLIS: Long = 750

    /** A page with more HTML than this and no check title has cleared. */
    public const val MIN_CONTENT_LENGTH: Int = 200

    /** The invisible attempt gives up after this long once a check has shown. */
    public const val HIDDEN_BUDGET_MILLIS: Long = 30_000

    /** The invisible attempt gives up after this long when no check ever showed, because then the page is not loading. */
    public const val QUIET_BUDGET_MILLIS: Long = 9_000

    /** How long a check that asked for a person is given to finish by itself before the attempt stops. */
    public const val INTERACTIVE_GRACE_MILLIS: Long = 2_000

    /** A browser shown to the reader is closed after this long without the check clearing. */
    public const val BROWSER_BACKSTOP_MILLIS: Long = 180_000

    /** The names Cloudflare's own challenge frame posts that a host forwards. Anything else a page posts is dropped. */
    public val probeEvents: Set<String> = setOf("interactiveBegin", "interactiveEnd", "complete")

    /**
     * The title Cloudflare's interstitial is served with is always the English one. The localised titles are a fallback for a
     * page whose own script already rewrote it, and match exactly so an ordinary page that merely holds a word is never taken
     * for a check.
     */
    private val localisedTitles =
        setOf(
            "un instant",
            "un momento",
            "einen moment",
            "um momento",
            "een ogenblik",
            "один момент",
            "しばらくお待ちください",
            "请稍候",
            "請稍候",
            "잠시만 기다리십시오",
        )

    /**
     * Whether [title] is Cloudflare's "Just a moment..." page, the "Browser verification" page MangaDex serves while its own
     * proof of work runs (its title reads "MangaDex - Browser verification..."), Anubis's "Making sure you're not a bot!" or
     * Vercel's "Vercel Security Checkpoint".
     */
    public fun isChallengeTitle(title: String): Boolean {
        val value = title.trim().lowercase().trimEnd('.', '…', ' ')
        if (value.isEmpty()) return false
        return "just a moment" in value ||
            "browser verification" in value ||
            ("making sure" in value && "not a bot" in value) ||
            "vercel security checkpoint" in value ||
            value in localisedTitles
    }

    /** True when the page the host just read has cleared: real content, and no check title. */
    public fun hasCleared(
        title: String,
        htmlLength: Int,
    ): Boolean = !isChallengeTitle(title) && htmlLength > MIN_CONTENT_LENGTH
}

/**
 * One solve's reading of the page. Feed it every snapshot with the time since the solve began; it says whether to keep
 * waiting, that the check cleared, or that the invisible attempt is over and a person is needed or the page never loaded.
 * After the host shows the reader a browser, [browserShown] moves it to the browser's own clock.
 */
public class ChallengeWatch {
    /** What the host does next. */
    public enum class Step {
        Wait,
        Cleared,

        /** The invisible attempt cannot finish. Show the browser if allowed, else report [needsPerson] and stop. */
        GiveUpHidden,

        /** The browser was shown and the check did not clear in time. */
        TimedOut,
    }

    private var sawCheck = false
    private var interactiveAtMillis: Long? = null
    private var browserAtMillis: Long? = null

    /** True when a person is the only way on: a check showed or asked for one. A page that simply never loaded is not. */
    public val needsPerson: Boolean get() = sawCheck || interactiveAtMillis != null

    /** A name the page posted. Unknown names are ignored. */
    public fun onProbe(
        event: String,
        elapsedMillis: Long,
    ) {
        if (event !in ChallengePage.probeEvents) return
        when (event) {
            "interactiveBegin" -> if (interactiveAtMillis == null) interactiveAtMillis = elapsedMillis
            else -> interactiveAtMillis = null
        }
    }

    /** The host shows the reader a browser from now on. */
    public fun browserShown(elapsedMillis: Long) {
        browserAtMillis = elapsedMillis
    }

    /** What the host read: the page [title], and the length of its HTML. */
    public fun onSnapshot(
        elapsedMillis: Long,
        title: String,
        htmlLength: Int,
    ): Step {
        if (ChallengePage.isChallengeTitle(title)) sawCheck = true
        if (ChallengePage.hasCleared(title, htmlLength)) return Step.Cleared
        return step(elapsedMillis)
    }

    /** The page could not be read this time (it is mid navigation). The clocks still run. */
    public fun onUnreadable(elapsedMillis: Long): Step = step(elapsedMillis)

    private fun step(elapsedMillis: Long): Step {
        val shownAt = browserAtMillis
        if (shownAt != null) {
            return if (elapsedMillis - shownAt >= ChallengePage.BROWSER_BACKSTOP_MILLIS) Step.TimedOut else Step.Wait
        }
        val asked = interactiveAtMillis
        if (asked != null && elapsedMillis - asked >= ChallengePage.INTERACTIVE_GRACE_MILLIS) return Step.GiveUpHidden
        val budget = if (sawCheck) ChallengePage.HIDDEN_BUDGET_MILLIS else ChallengePage.QUIET_BUDGET_MILLIS
        return if (elapsedMillis >= budget) Step.GiveUpHidden else Step.Wait
    }
}
