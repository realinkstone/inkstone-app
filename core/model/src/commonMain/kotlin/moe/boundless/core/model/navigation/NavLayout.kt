package moe.boundless.core.model.navigation

/**
 * Which tabs the shell shows and in what order, plus the switches that shape the shell around them (the Flutter
 * `NavLayoutStore`). One value for every shell. A value that was built from damaged text is repaired by the readers
 * below, and every accessor repairs again, so a copy with a bad list can never show a tab twice or hide Library.
 */
public data class NavLayout(
    /** The reader's order. A tab missing from it is appended in its default place, a repeat is dropped. */
    val order: List<AppTab> = AppTab.Default,
    /** The tabs the reader hid. Library and More are never hidden whatever this holds. The extras start hidden. */
    val hidden: Set<AppTab> = AppTab.OffByDefault,
    /** The tab bar slides away while the reader scrolls down and returns on the way up. Phones and tablets, not the Mac. */
    val hideBarOnScroll: Boolean = false,
    /** A button over the Library that opens the title read last. */
    val continueButton: Boolean = false,
    /** Android: the first back press asks, a second within two seconds leaves. Apple has no back button, so it ignores this. */
    val confirmExit: Boolean = false,
    /** Double tap partners the reader chose: a bar tab, and the tab its second tap opens. Read through [pairsFor], which repairs it. */
    val pairs: Map<AppTab, AppTab> = emptyMap(),
) {
    /** Every tab, in the reader's order. */
    public val tabOrder: List<AppTab> get() = normalizedOrder(order)

    /** The tabs the shell shows, in order. Library and More are always among them. */
    public val visibleTabs: List<AppTab> get() = tabOrder.filterNot(::isHidden)

    /** Whether [tab] is hidden. Library and More never are. */
    public fun isHidden(tab: AppTab): Boolean = !tab.alwaysShown && tab in hidden

    /** Whether the layout differs from the stock one: the five tabs in their order, the extras off. */
    public val isCustom: Boolean get() =
        tabOrder != AppTab.Default || AppTab.entries.filter(::isHidden).toSet() != AppTab.OffByDefault ||
            pairs.isNotEmpty()

    /** A copy ordered as [tabs], repaired: repeats dropped and missing tabs appended in their default places. */
    public fun withOrder(tabs: List<AppTab>): NavLayout = copy(order = normalizedOrder(tabs))

    /**
     * A copy with the tab at [oldIndex] moved so that it ends at [newIndex] once it is out of its old place, the move a
     * reorderable list reports. An [oldIndex] outside the list changes nothing; a [newIndex] outside it is pulled in.
     */
    public fun moved(
        oldIndex: Int,
        newIndex: Int,
    ): NavLayout {
        val current = tabOrder
        if (oldIndex !in current.indices) return this
        val next = current.toMutableList()
        val tab = next.removeAt(oldIndex)
        next.add(newIndex.coerceIn(0, next.size), tab)
        return copy(order = next)
    }

    /**
     * A copy with [tab] hidden or shown. Library and More cannot be hidden, so asking changes nothing. On a bar of [pairCapacity]
     * places (null for none, a docked sidebar), hiding a host hands its place in the bar to its partner so no shown tab is lost,
     * and hiding a partner frees its host.
     */
    public fun withHidden(
        tab: AppTab,
        hide: Boolean,
        pairCapacity: Int? = BAR_CAPACITY,
    ): NavLayout {
        if (tab.alwaysShown) return this
        if (!hide) return copy(hidden = hidden - tab)
        val partner = pairCapacity?.let { pairsFor(it)[tab] }
        val rest = pairs.filterKeys { it != tab }.filterValues { it != tab && it != partner }
        if (partner == null) return copy(hidden = hidden + tab, pairs = rest)
        val next = tabOrder.toMutableList()
        val from = next.indexOf(tab)
        val to = next.indexOf(partner)
        next[from] = partner
        next[to] = tab
        return copy(order = next, hidden = hidden + tab, pairs = rest)
    }

    /**
     * The tabs a bar of [capacity] places draws, in order. Library and More always stay, the other shown tabs keep the reader's
     * order and the last ones are left out. A layout with no more shown tabs than the bar holds comes back as it is.
     */
    public fun barTabs(capacity: Int = BAR_CAPACITY): List<AppTab> {
        val shown = visibleTabs
        if (shown.size <= capacity) return shown
        var room = (capacity - shown.count { it.alwaysShown }).coerceAtLeast(0)
        val kept = ArrayList<AppTab>(shown.size)
        for (tab in shown) {
            if (tab.alwaysShown) {
                kept.add(tab)
            } else if (room > 0) {
                kept.add(tab)
                room -= 1
            }
        }
        return kept
    }

    /** The shown tabs a bar of [capacity] places leaves out: a layout made before the bar had a limit, or on a device with none. */
    public fun leftOut(capacity: Int = BAR_CAPACITY): List<AppTab> {
        val kept = barTabs(capacity).toSet()
        return visibleTabs.filterNot { it in kept }
    }

    /**
     * A copy that shows [tab] in the place of [replaced]: the two trade places in the order, [tab] is shown and [replaced] hidden,
     * so the bar keeps its count and the new tab sits where the old one was. Library and More take no part, and a pair that is
     * not hidden and shown changes nothing.
     */
    public fun withReplaced(
        tab: AppTab,
        replaced: AppTab,
    ): NavLayout {
        if (tab == replaced || tab.alwaysShown || replaced.alwaysShown) return this
        if (!isHidden(tab) || isHidden(replaced)) return this
        val current = tabOrder
        val from = current.indexOf(tab)
        val to = current.indexOf(replaced)
        if (from < 0 || to < 0) return this
        val next = current.toMutableList()
        next[from] = replaced
        next[to] = tab
        return copy(order = next, hidden = hidden - tab + replaced)
    }

    /** A copy with the tabs a bar of [capacity] places would leave out hidden, so the stored layout says what the bar shows. */
    public fun capped(capacity: Int = BAR_CAPACITY): NavLayout {
        val out = leftOut(capacity)
        return if (out.isEmpty()) this else copy(hidden = hidden + out)
    }

    /** A copy with the stock order and the stock five tabs shown and no partners. The switches stay as they are. */
    public fun withTabsRestored(): NavLayout = copy(order = AppTab.Default, hidden = AppTab.OffByDefault, pairs = emptyMap())

    /**
     * The double tap partners of a bar of [capacity] places: bar tab to the left out tab its second tap opens. A stored pair stays
     * only while its first tab is on the bar, its partner is left out and no earlier pair took that partner. Every left out tab
     * still unpaired then goes to the first bar tab, More last, that has no partner, so no shown tab is out of reach.
     */
    public fun pairsFor(capacity: Int = BAR_CAPACITY): Map<AppTab, AppTab> {
        val bar = barTabs(capacity)
        val out = leftOut(capacity)
        if (out.isEmpty()) return emptyMap()
        val result = LinkedHashMap<AppTab, AppTab>()
        val taken = HashSet<AppTab>()
        for (tab in bar) {
            val partner = pairs[tab] ?: continue
            if (partner in out && taken.add(partner)) result[tab] = partner
        }
        val open = slotOrder(bar).filterNot { it in result }.toMutableList()
        for (tab in out) {
            if (tab in taken) continue
            val host = NATURAL_HOSTS[tab].orEmpty().firstOrNull { it in open } ?: open.firstOrNull() ?: break
            open.remove(host)
            result[host] = tab
        }
        return result
    }

    /** A copy where [partner] opens on the second tap of [tab], or none for null. A partner has one tab only, so it leaves any other. */
    public fun withPair(
        tab: AppTab,
        partner: AppTab?,
    ): NavLayout {
        val rest = pairs.filterKeys { it != tab }.filterValues { it != partner }
        return copy(pairs = if (partner == null || partner == tab) rest else rest + (tab to partner))
    }

    /**
     * A copy where [tab], a bar tab of a bar of [capacity] places, opens [partner] on a double tap, or nothing for null. It writes the
     * pairs as [pairsFor] reads them first, so a tab left with none stays with none: a partner [tab] gives up goes to the tab that
     * lost its own to [tab], else to the first bar tab without one. A tab that is not on the bar, or a partner that is not left out,
     * changes nothing.
     */
    public fun withPairChosen(
        tab: AppTab,
        partner: AppTab?,
        capacity: Int = BAR_CAPACITY,
    ): NavLayout {
        val bar = barTabs(capacity)
        val current = pairsFor(capacity)
        val old = current[tab]
        if (tab !in bar || partner == old || (partner != null && partner !in leftOut(capacity))) return this
        val next = LinkedHashMap(current)
        next.remove(tab)
        var freed = old
        if (partner != null) {
            val owner = next.entries.firstOrNull { it.value == partner }?.key
            if (owner != null) {
                next.remove(owner)
                if (freed != null) next[owner] = freed
                freed = null
            }
            next[tab] = partner
        }
        if (freed != null) slotOrder(bar).firstOrNull { it != tab && it !in next }?.let { next[it] = freed }
        return copy(pairs = next)
    }

    /** The [candidates] a double tap on [host] could open, the natural partners of [host] first. */
    public fun partnerChoices(
        host: AppTab,
        candidates: List<AppTab>,
    ): List<AppTab> = candidates.sortedBy { naturalRank(it, host) }

    // The bar's tabs in the order a partner is handed out: More last.
    private fun slotOrder(bar: List<AppTab>): List<AppTab> = bar.filterNot { it == AppTab.More } + bar.filter { it == AppTab.More }

    /** The pairs as stored names, `bar:partner`, in the order of the tabs. */
    public val storedPairs: List<String>
        get() = tabOrder.mapNotNull { tab -> pairs[tab]?.let { "${tab.storedName}$PAIR_SEPARATOR${it.storedName}" } }

    /** The order as stored names, for a store to write. */
    public val storedOrder: List<String> get() = tabOrder.map { it.storedName }

    /** The hidden tabs as stored names, in the order of the tabs. */
    public val storedHidden: List<String> get() = tabOrder.filter(::isHidden).map { it.storedName }

    /** Repairs a stored order and reads the stored names of the tabs. */
    public companion object {
        /**
         * How many tabs a tab bar holds, Library and More among them. An iPhone folds a sixth into its own More list beside ours and
         * breaks the bar, and past five a phone bar cannot keep its labels. A docked sidebar has no such limit.
         */
        public const val BAR_CAPACITY: Int = 5

        // The hosts a tab sits best on, best first. The same table the Player uses, with Community added.
        private val NATURAL_HOSTS: Map<AppTab, List<AppTab>> =
            mapOf(
                AppTab.Search to listOf(AppTab.Browse, AppTab.Library),
                AppTab.Browse to listOf(AppTab.Search, AppTab.Library),
                AppTab.Updates to listOf(AppTab.History, AppTab.Library),
                AppTab.History to listOf(AppTab.Updates, AppTab.Library),
                AppTab.Upcoming to listOf(AppTab.Updates, AppTab.History, AppTab.Library),
                AppTab.Stats to listOf(AppTab.History, AppTab.More, AppTab.Library),
                AppTab.Community to listOf(AppTab.Browse, AppTab.Library),
            )

        private fun naturalRank(
            tab: AppTab,
            host: AppTab,
        ): Int = NATURAL_HOSTS[tab].orEmpty().indexOf(host).let { if (it < 0) Int.MAX_VALUE else it }

        /** Between the two names of a stored pair. */
        public const val PAIR_SEPARATOR: String = ":"

        /**
         * [tabs] repaired as an order: repeats dropped, missing tabs added in their default order. A missing extra goes in front of
         * More when the order has it, so More stays last for a layout stored before the extras existed.
         */
        public fun normalizedOrder(tabs: List<AppTab>): List<AppTab> {
            val order = ArrayList<AppTab>(AppTab.entries.size)
            for (tab in tabs) if (tab !in order) order.add(tab)
            for (tab in AppTab.Default) {
                if (tab in order) continue
                val before = if (tab.isOptional) order.indexOf(AppTab.More) else -1
                if (before >= 0) order.add(before, tab) else order.add(tab)
            }
            return order
        }

        /** Stored [names] as an order: names this build does not know are dropped, then it is repaired. A null list is the default. */
        public fun orderOfNames(names: List<String>?): List<AppTab> = normalizedOrder(names.orEmpty().mapNotNull(AppTab::ofStoredName))

        /** Stored [names] as the hidden tabs: names this build does not know are dropped, and Library and More cannot be in it. */
        public fun hiddenOfNames(names: List<String>?): Set<AppTab> =
            names
                .orEmpty()
                .mapNotNull(AppTab::ofStoredName)
                .filterNot { it.alwaysShown }
                .toSet()

        /** Stored [names] as pairs: an entry that is not two known, different tabs is dropped, and a partner is used once. */
        public fun pairsOfNames(names: List<String>?): Map<AppTab, AppTab> {
            val result = LinkedHashMap<AppTab, AppTab>()
            for (name in names.orEmpty()) {
                val parts = name.split(PAIR_SEPARATOR)
                if (parts.size != 2) continue
                val tab = AppTab.ofStoredName(parts[0]) ?: continue
                val partner = AppTab.ofStoredName(parts[1]) ?: continue
                if (tab == partner || tab in result || partner in result.values) continue
                result[tab] = partner
            }
            return result
        }

        // The extras whose stored names are not in [order]. A null order is nothing stored, which is the default layout.
        private fun unseenExtras(order: List<String>?): Set<AppTab> {
            val seen = order.orEmpty().mapNotNull(AppTab::ofStoredName).toSet()
            return AppTab.OffByDefault.filterNot { it in seen }.toSet()
        }

        /**
         * A layout read from stored text. Every damaged part reads as its default, and an extra the stored order does not list was
         * never seen by the layout that stored it, so it starts hidden.
         */
        public fun ofStored(
            order: List<String>?,
            hidden: List<String>?,
            hideBarOnScroll: Boolean,
            continueButton: Boolean,
            confirmExit: Boolean,
            pairs: List<String>? = null,
        ): NavLayout =
            NavLayout(
                order = orderOfNames(order),
                hidden = hiddenOfNames(hidden) + unseenExtras(order),
                hideBarOnScroll = hideBarOnScroll,
                continueButton = continueButton,
                confirmExit = confirmExit,
                pairs = pairsOfNames(pairs),
            )
    }
}
