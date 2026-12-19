package moe.boundless.feature.browse.paging

import moe.boundless.feature.browse.FeedChip
import moe.boundless.feature.browse.RailModule

// Hyphen, en dash, em dash: a source may name its feed with an en dash.
private const val DASH = "[-–—]"
private val AlphaPattern = Regex("(^|[^a-z])[az] *$DASH *[az]([^a-z]|$)")
private val ReversePattern = Regex("(^|[^a-z])z *$DASH *a([^a-z]|$)")
private val NonLetters = Regex("[^a-z]+")

private val ChapterStems = listOf("chapter", "complet", "finish")
private val ChapterPhrases = listOf("完结", "完結", "заверш")
private val RecentStems = listOf("latest", "newest", "newly", "recent", "updat", "releas", "added", "oldest", "fresh")
private val RecentWords = setOf("new", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
private val RecentPhrases = listOf("最新", "更新", "новы", "новинк", "обновл")
private val PopularStems =
    listOf("popular", "trend", "hot", "view", "follow", "favo", "bookmark", "rank", "bestseller", "seller", "weekly", "monthly", "daily")
private val PopularWords = setOf("top", "most", "best", "week", "month", "day")
private val PopularPhrases = listOf("топ", "en çok", "популяр", "热门", "人气", "排行")
private val CatalogWords =
    setOf("all", "name", "title", "catalog", "catalogue", "list", "browse", "series", "directory", "alphabet", "alphabetical", "az")
private val AlphaWords = setOf("alphabet", "alphabetical", "az")

private enum class Module { Ledger, Plates, Sheet }

/**
 * Which module of the modern List layout a feed asks for, from its name (the Flutter v4 rails): a ruled Ledger for chapter and
 * recency feeds, Plates for popularity and rating feeds, a Sheet for catalogs and A to Z. The lead, the first feed, is the Spotlight.
 */
internal object RailStyles {
    /** A feed whose name speaks of ratings or scores. */
    fun isRatingFeedName(name: String): Boolean {
        val words = wordsOf(name)
        return words.any { it == "rated" || it == "rating" || it == "ratings" } || words.any { it.startsWith("scor") }
    }

    /** A feed that is the catalog in alphabetical order. */
    fun isAlphaFeed(feed: FeedChip): Boolean = alphaTest(feed.name) || alphaTest(feed.id)

    /** An alphabetical feed that runs Z to A. */
    fun isReverseAlpha(feed: FeedChip): Boolean =
        ReversePattern.containsMatchIn(feed.name.lowercase()) || ReversePattern.containsMatchIn(feed.id.lowercase())

    /** The modules a feed's name asks for, best first, or none when nothing matches. */
    fun preferences(feed: FeedChip): List<RailModule> = prefsFor(feed.name).ifEmpty { prefsFor(feed.id) }.map { it.toPublic() }

    /**
     * One module per feed, the Spotlight for the lead at index 0. Neighbors never match, and the rail right under the lead is never
     * Plates. Scored over the whole page, not greedily, so one feed taking its fallback never costs a neighbor its first choice.
     */
    fun assign(feeds: List<FeedChip>): List<RailModule> {
        val n = feeds.size
        if (n == 0) return emptyList()
        val prefs = feeds.map { feed -> prefsFor(feed.name).ifEmpty { prefsFor(feed.id) } }
        val modules = Module.entries

        fun weight(
            index: Int,
            style: Module,
        ): Int =
            when {
                prefs[index].firstOrNull() == style -> 3
                prefs[index].getOrNull(1) == style -> 1
                else -> 0
            }

        fun rank(
            index: Int,
            style: Module,
        ): Int =
            (
                prefs[index] +
                    List(
                        modules.size,
                    ) { k -> modules[((index - 1 + k) % modules.size + modules.size) % modules.size] }
            ).indexOf(style)

        fun allowed(
            index: Int,
            style: Module,
            previous: Module?,
        ) = style != previous && !(index == 1 && style == Module.Plates)

        // best[i][previous] is the top score for the feeds from i on, given the module above.
        val previous = listOf<Module?>(null) + modules
        val best = List(n + 1) { HashMap<Module?, Int>() }
        val choice = List(n + 1) { HashMap<Module?, Module>() }
        for (p in previous) best[n][p] = 0
        for (i in n - 1 downTo 1) {
            for (p in previous) {
                var pick: Module? = null
                var top = -1
                for (style in modules) {
                    if (!allowed(i, style, p)) continue
                    val total = weight(i, style) + best[i + 1].getValue(style)
                    if (total > top || (total == top && rank(i, style) < rank(i, checkNotNull(pick)))) {
                        top = total
                        pick = style
                    }
                }
                best[i][p] = top
                choice[i][p] = checkNotNull(pick)
            }
        }
        val out = ArrayList<RailModule>(n)
        out += RailModule.Spotlight
        var last: Module? = null
        for (i in 1 until n) {
            val next = choice[i].getValue(last)
            out += next.toPublic()
            last = next
        }
        return out
    }

    private fun alphaTest(text: String): Boolean = AlphaPattern.containsMatchIn(text.lowercase()) || wordsOf(text).any(AlphaWords::contains)

    private fun wordsOf(text: String): List<String> = text.lowercase().split(NonLetters).filter { it.isNotEmpty() }

    private fun prefsFor(raw: String): List<Module> {
        val lower = raw.lowercase()
        val words = wordsOf(raw)

        fun stem(stems: List<String>) = words.any { word -> stems.any(word::startsWith) }

        fun word(set: Set<String>) = words.any(set::contains)

        fun has(phrases: List<String>) = phrases.any(lower::contains)
        return when {
            stem(ChapterStems) || has(ChapterPhrases) -> {
                listOf(Module.Ledger, Module.Sheet)
            }

            isRatingFeedName(raw) -> {
                listOf(Module.Plates, Module.Ledger)
            }

            stem(RecentStems) || word(RecentWords) || has(RecentPhrases) -> {
                listOf(Module.Ledger, Module.Sheet)
            }

            stem(PopularStems) || word(PopularWords) || has(PopularPhrases) -> {
                listOf(Module.Plates, Module.Ledger)
            }

            AlphaPattern.containsMatchIn(lower) || word(CatalogWords) || has(listOf("каталог")) -> {
                listOf(Module.Sheet, Module.Ledger)
            }

            else -> {
                emptyList()
            }
        }
    }

    private fun Module.toPublic(): RailModule =
        when (this) {
            Module.Ledger -> RailModule.Ledger
            Module.Plates -> RailModule.Plates
            Module.Sheet -> RailModule.Sheet
        }
}
