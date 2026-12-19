package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.LibraryMatch
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.library.SourceBinding
import moe.boundless.core.model.library.linkTitleKey
import moe.boundless.data.library.LinkedSources

/**
 * [LinkedSources] in memory, following the rules of the database one: an owner has to be saved among its titles, a link to the owner's
 * own title or one that is there is ignored, and the match is the first saved title with the same normalized title from another
 * source. With no titles nothing is saved, so every add is ignored and no title matches.
 */
public class FakeLinkedSources(
    private val titles: () -> List<LibraryEntry> = { emptyList() },
) : LinkedSources {
    public constructor(library: FakeLibrary) : this({ library.savedEntries() })

    public constructor(library: FakeLibraryBackup) : this({ library.titles })

    private val links = MutableStateFlow<Map<SeriesRef, List<LinkedSource>>>(emptyMap())

    private fun saved(series: SeriesRef): Boolean = titles().any { it.series == series }

    /** Binds without the saved check, for a test that sets up the state a database would hold. */
    public fun seed(
        owner: SeriesRef,
        vararg link: LinkedSource,
    ) {
        links.value = links.value + (owner to links.value[owner].orEmpty() + link)
    }

    override fun observe(owner: SeriesRef): Flow<List<LinkedSource>> = links.map { it[owner].orEmpty() }.distinctUntilChanged()

    override fun observeBinding(series: SeriesRef): Flow<SourceBinding?> =
        links
            .map { all ->
                val owner = if (saved(series)) series else all.entries.firstOrNull { (_, list) -> list.any { it.series == series } }?.key
                val label = owner?.let { target -> titles().firstOrNull { it.series == target }?.sourceLabel }
                if (owner == null || label == null) null else SourceBinding(owner, label, all[owner].orEmpty())
            }.distinctUntilChanged()

    override suspend fun add(
        owner: SeriesRef,
        link: LinkedSource,
    ): Outcome<Boolean> {
        val current = links.value[owner].orEmpty()
        if (!saved(owner) || link.series == owner || current.any { it.series == link.series }) return Outcome.Success(false)
        links.value = links.value + (owner to current + link)
        return Outcome.Success(true)
    }

    override suspend fun remove(
        owner: SeriesRef,
        link: SeriesRef,
    ): Outcome<Boolean> {
        val current = links.value[owner].orEmpty()
        val next = current.filterNot { it.series == link }
        if (next.size == current.size) return Outcome.Success(false)
        links.value = links.value + (owner to next)
        return Outcome.Success(true)
    }

    override suspend fun matchFromOtherSource(
        title: String,
        sourceId: String,
    ): Outcome<LibraryMatch?> {
        val key = linkTitleKey(title)
        val match =
            titles().firstOrNull { it.series.sourceId != sourceId && linkTitleKey(it.title) == key && key.isNotEmpty() }
        return Outcome.Success(match?.let { LibraryMatch(it.series, it.sourceLabel, it.title) })
    }

    override suspend fun ownerOf(copy: SeriesRef): SeriesRef? =
        links.value.entries
            .firstOrNull { (_, list) -> list.any { it.series == copy } }
            ?.key

    override suspend fun all(): Outcome<Map<SeriesRef, List<LinkedSource>>> = Outcome.Success(links.value.filterValues { it.isNotEmpty() })
}
