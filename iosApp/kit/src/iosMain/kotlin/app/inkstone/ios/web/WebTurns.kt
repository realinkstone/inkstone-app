package app.inkstone.ios.web

/**
 * Lets only [limit] hidden pages be open at once; the rest wait their turn in the order they came. Each page is a web view with the
 * picture of a whole screen behind it, and a source may ask for one per page of a chapter. Main queue only.
 */
internal class WebTurns(
    private val limit: Int,
) {
    private val waiting = ArrayDeque<Turn>()
    private var running = 0

    inner class Turn(
        private val start: () -> Unit,
    ) {
        private var started = false
        private var ended = false

        /** Starts now, or once enough of the others have ended. */
        fun ask() {
            if (ended) return
            if (running < limit) begin() else waiting.addLast(this)
        }

        /** Gives the turn up, whether it had begun or not. A second call does nothing. */
        fun end() {
            if (ended) return
            ended = true
            if (!started) {
                waiting.remove(this)
                return
            }
            running--
            waiting.removeFirstOrNull()?.begin()
        }

        private fun begin() {
            started = true
            running++
            start()
        }
    }
}
