package moe.boundless.ui.app.browse

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceManga
import moe.boundless.data.sources.runtime.SourceRuntime

/** What the hero knows of a title beyond its card: its tags and its synopsis. */
public data class TitleFacts(
    public val tags: List<String>,
    public val synopsis: String?,
) {
    /** The first three tags, as the hero shows them. */
    public val shownTags: List<String> get() = tags.map(String::trim).filter(String::isNotEmpty).take(SHOWN_TAGS)

    public companion object {
        private const val SHOWN_TAGS = 3
        private val TAG = Regex("<[^>]*>")
        private val SPACES = Regex("\\s+")

        /** A synopsis as plain words: no markup, one space between words, or null when nothing is left. */
        public fun clean(text: String?): String? =
            text
                ?.replace(TAG, " ")
                ?.replace("&amp;", "&")
                ?.replace("&quot;", "\"")
                ?.replace("&#39;", "'")
                ?.replace(SPACES, " ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        public fun of(manga: SourceManga): TitleFacts = TitleFacts(tags = manga.tags, synopsis = clean(manga.summary))
    }
}

/** Where the facts of one title stand. */
public sealed interface FactsPhase {
    public data object Loading : FactsPhase

    public data class Ready(
        public val facts: TitleFacts,
    ) : FactsPhase

    /** The source could not say, or the title is held back: the hero shows no more than its card does. */
    public data object Unavailable : FactsPhase
}

/** Where the hero finds the facts of a title: [request] asks once, [phase] reads where it stands and recomposes when it moves. */
@Stable
public interface TitleFactsSource {
    public fun phase(
        sourceId: String,
        mangaId: String,
    ): FactsPhase?

    public fun request(
        sourceId: String,
        mangaId: String,
    )
}

/**
 * The details of titles asked of their source once each, for the hero. The kept copy of the source is read first and the source is
 * asked only when it has none, so a hero that shows a title seen before costs no request. A failure is asked again the next time.
 */
@Stable
public class TitleFactsStore(
    private val runtime: SourceRuntime,
    private val scope: CoroutineScope,
) : TitleFactsSource {
    private val phases = mutableStateMapOf<String, FactsPhase>()

    override fun phase(
        sourceId: String,
        mangaId: String,
    ): FactsPhase? = phases[keyOf(sourceId, mangaId)]

    override fun request(
        sourceId: String,
        mangaId: String,
    ) {
        val key = keyOf(sourceId, mangaId)
        when (phases[key]) {
            FactsPhase.Loading, is FactsPhase.Ready -> return
            else -> Unit
        }
        phases[key] = FactsPhase.Loading
        scope.launch {
            val client = (runtime.clientFor(sourceId) as? Outcome.Success)?.value
            val manga =
                client?.let { source ->
                    source.cachedDetails(mangaId) ?: (source.details(mangaId) as? Outcome.Success)?.value
                }
            phases[key] = manga?.let { FactsPhase.Ready(TitleFacts.of(it)) } ?: FactsPhase.Unavailable
        }
    }

    private fun keyOf(
        sourceId: String,
        mangaId: String,
    ) = "$sourceId:$mangaId"
}

/** The facts the hosts look up for the hero. Null where a host has none, a test that draws without a graph: the hero shows its card. */
public val LocalTitleFacts: ProvidableCompositionLocal<TitleFactsSource?> = staticCompositionLocalOf { null }
