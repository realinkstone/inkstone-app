package moe.boundless.data.sources.catalog

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.catalog.CatalogAliases
import moe.boundless.core.model.catalog.CatalogNames
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What the title databases (MangaBaka, AniList) know about a title: the names of its work. A failure is the network or a server. */
public fun interface CatalogNameLookup {
    public suspend fun namesOf(
        title: String,
        novel: Boolean,
    ): Outcome<CatalogNames?>
}

/**
 * The names of the work a typed search is close to, from the title databases, so a search finds the sources that list it under
 * another name. Looser than [CatalogNameLookup]: the query need not be one of the names exactly.
 */
public fun interface SearchNameLookup {
    public suspend fun namesFor(
        query: String,
        novel: Boolean,
    ): Outcome<List<String>?>
}

/** A title name the catalogue would like the databases asked about, and whether it is a novel's. */
public data class WantedName(
    val title: String,
    val novel: Boolean,
)

/**
 * Alternate titles for the merged catalogue (docs/design/merged-catalogue.md, section 3): the titles the reader is looking at are asked
 * of the title databases, and a title the databases know under another name joins the work of that name. Quiet work in the
 * background, one name at a time.
 */
public interface CatalogIdentity {
    /** Asks about [titles] soon, the first ones first. A name already asked is not asked again. */
    public fun want(titles: List<WantedName>)

    /** Emits each time a name was joined to another, so the groups are read again. */
    public val learned: Flow<Unit>
}

/** The identity of a graph without a database or without a title database, and of a test: asks nothing. */
public object NoCatalogIdentity : CatalogIdentity {
    override fun want(titles: List<WantedName>) {}

    override val learned: Flow<Unit> = MutableSharedFlow()
}

/**
 * Asks [lookup] about the wanted names, one at a time, [gap] apart, only while [enabled] and the app is in front. A name a database
 * knew is never asked again; one it did not know is asked again after [RETRY_UNKNOWN]. A failure is not kept: three in a row wait
 * [PAUSE_AFTER_FAILURES] before the next try. Everything runs on [scope], one coroutine at a time.
 */
internal class CatalogIdentityResolver(
    private val store: CatalogStore,
    private val lookup: CatalogNameLookup,
    private val enabled: Flow<Boolean>,
    private val inFront: StateFlow<Boolean>,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val gap: kotlin.time.Duration = 1.5.seconds,
) : CatalogIdentity {
    private val queue = ArrayDeque<WantedName>()
    private val queued = HashSet<String>()
    private var working = false
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val learned: Flow<Unit> = changes

    override fun want(titles: List<WantedName>) {
        scope.launch {
            // The newest wants go to the front: they are what the reader is looking at now.
            for (wanted in titles.asReversed()) {
                val words = CatalogAliases.compactOf(wanted.title)
                if (words.length < MIN_WORDS) continue
                val id = "${wanted.novel}:$words"
                if (queued.add(id)) queue.addFirst(wanted)
            }
            while (queue.size > MAX_QUEUE) dropLast()
            if (!working) {
                working = true
                try {
                    drain()
                } finally {
                    working = false
                }
            }
        }
    }

    private fun dropLast() {
        val last = queue.removeAt(queue.lastIndex)
        queued.remove("${last.novel}:${CatalogAliases.compactOf(last.title)}")
    }

    private suspend fun drain() {
        var failures = 0
        while (queue.isNotEmpty()) {
            combine(enabled, inFront) { on, front -> on && front }.first { it }
            val wanted = queue.removeAt(0)
            val words = CatalogAliases.compactOf(wanted.title)
            queued.remove("${wanted.novel}:$words")
            if (alreadyAnswered(words, wanted.novel)) continue
            when (val answer = lookup.namesOf(wanted.title, wanted.novel)) {
                is Outcome.Failure -> {
                    failures += 1
                    if (failures >= FAILURES_BEFORE_PAUSE) {
                        failures = 0
                        delay(PAUSE_AFTER_FAILURES)
                    }
                }

                is Outcome.Success -> {
                    failures = 0
                    val names = answer.value
                    store.rememberAsked(words, wanted.novel, found = names != null)
                    val alias = CatalogAliases.plan(wanted.title, names)
                    if (alias != null && store.learnAlias(alias, wanted.novel)) changes.tryEmit(Unit)
                }
            }
            if (queue.isNotEmpty()) delay(gap)
        }
    }

    private suspend fun alreadyAnswered(
        words: String,
        novel: Boolean,
    ): Boolean {
        val asked = store.askedAbout(words, novel) ?: return false
        return asked.found || clock.now().toEpochMilliseconds() - asked.askedAt < RETRY_UNKNOWN.inWholeMilliseconds
    }

    internal companion object {
        const val MIN_WORDS = 4
        const val MAX_QUEUE = 400
        const val FAILURES_BEFORE_PAUSE = 3
        val RETRY_UNKNOWN = 30.days
        val PAUSE_AFTER_FAILURES = 10.minutes
    }
}
