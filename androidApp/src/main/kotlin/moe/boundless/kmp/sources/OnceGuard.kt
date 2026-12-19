package moe.boundless.kmp.sources

/**
 * Runs an action at most once. A removed source asks its screen to close twice, by the phase and by the navigation request, and
 * closing twice would pop the screen below it as well.
 */
internal class OnceGuard {
    private var done = false

    /** Runs [action] unless an earlier call already did. */
    fun runOnce(action: () -> Unit) {
        if (done) return
        done = true
        action()
    }
}
