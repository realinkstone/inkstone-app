package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.ReaderFloatingButton

/** One button in the picker: its place among the picks (0 when it is not picked) and whether a tap can change it. */
internal data class FloatingChoice(
    val button: ReaderFloatingButton,
    val order: Int,
    val enabled: Boolean,
) {
    /** Whether the button is among the picks. */
    val picked: Boolean get() = order > 0
}

/** The pure rules of the floating button picker. */
internal object FloatingRules {
    /** Every button, in the order of the enum. A picked one can always be removed; an unpicked one waits while [max] are picked. */
    fun choices(
        picks: List<ReaderFloatingButton>,
        max: Int,
    ): List<FloatingChoice> =
        ReaderFloatingButton.entries.map { button ->
            val index = picks.indexOf(button)
            FloatingChoice(button, order = index + 1, enabled = index >= 0 || picks.size < max)
        }

    /** Whether the picker says that four is the most. */
    fun isFull(
        picks: List<ReaderFloatingButton>,
        max: Int,
    ): Boolean = picks.size >= max
}
