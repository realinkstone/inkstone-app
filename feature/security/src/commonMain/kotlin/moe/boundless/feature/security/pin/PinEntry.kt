package moe.boundless.feature.security.pin

import moe.boundless.core.model.security.PinLockout

/**
 * The digits of a new PIN being typed twice: once, then again to confirm. A mismatch starts over. Pure, so every pad of every lock
 * (App Lock, Parental Controls, the lock screen's new PIN) runs the same rules.
 */
internal data class PinEntry(
    val entered: String = "",
    /** The first entry, once it is complete and the second is being typed. */
    val first: String? = null,
) {
    val isConfirming: Boolean get() = first != null

    /** What typing [digit] does. A digit past the length of a PIN is ignored. */
    fun push(digit: Int): Step {
        if (digit !in 0..9 || entered.length >= PinLockout.PIN_LENGTH) return Step.Continue(this)
        val next = entered + digit
        if (next.length < PinLockout.PIN_LENGTH) return Step.Continue(copy(entered = next))
        val firstEntry = first ?: return Step.Continue(PinEntry(first = next))
        return if (next == firstEntry) Step.Done(next) else Step.Mismatch
    }

    fun backspace(): PinEntry = if (entered.isEmpty()) this else copy(entered = entered.dropLast(1))

    /** The result of one digit. */
    sealed interface Step {
        /** Still typing, or the first entry is complete: [entry] is the state to show. */
        data class Continue(
            val entry: PinEntry,
        ) : Step

        /** Both entries match: [pin] is the new PIN. */
        data class Done(
            val pin: String,
        ) : Step

        /** The second entry differs: start again from an empty entry. */
        data object Mismatch : Step
    }
}
