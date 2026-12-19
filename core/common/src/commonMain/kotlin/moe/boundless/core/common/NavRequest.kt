package moe.boundless.core.common

/**
 * A one shot request from a screen to the navigation layer, carried in the screen's state so no extra flow has to cross
 * into Swift. The view performs [destination], then sends the screen's `NavHandled(id)` event, which clears it.
 *
 * [id] is unique within the screen, so asking for the same place twice is two requests and a view that already handled
 * the first never swallows the second.
 */
public data class NavRequest<out D : Any>(
    val id: Long,
    val destination: D,
)

/** Hands out the [NavRequest.id] and [UserMessage.id] values of one screen. Used on the main thread only. */
public class IdSequence {
    private var last: Long = 0L

    /** Hands out the next id, one higher than the last. */
    public fun next(): Long {
        last += 1
        return last
    }
}
