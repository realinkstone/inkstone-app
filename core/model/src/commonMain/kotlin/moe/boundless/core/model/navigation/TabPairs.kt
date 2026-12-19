package moe.boundless.core.model.navigation

/** The rules of the double tap pairs, shared by both phone bars: which slot a tab sits in, what a slot shows and what a tap opens. */
public object TabPairs {
    /** How long after a tap a second tap on the same slot is a double tap, in milliseconds. */
    public const val WINDOW_MS: Long = 300

    /** The bar slot [front] belongs to: itself when it is on the [bar], the slot it is the partner of, else null. */
    public fun slotOf(
        front: AppTab,
        bar: List<AppTab>,
        pairs: Map<AppTab, AppTab>,
    ): AppTab? = if (front in bar) front else pairs.entries.firstOrNull { it.value == front && it.key in bar }?.key

    /** The tab [slot] draws: its partner while the partner is in front, else the slot's own tab. */
    public fun shownTab(
        slot: AppTab,
        front: AppTab,
        pairs: Map<AppTab, AppTab>,
    ): AppTab = if (pairs[slot] == front) front else slot

    /** The tab a tap on [slot] opens: the slot itself, or its partner on a double tap (the slot again when it has none). */
    public fun target(
        slot: AppTab,
        isDoubleTap: Boolean,
        pairs: Map<AppTab, AppTab>,
    ): AppTab = if (isDoubleTap) pairs[slot] ?: slot else slot
}
