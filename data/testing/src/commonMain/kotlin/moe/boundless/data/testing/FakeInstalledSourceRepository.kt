package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * An in-memory [InstalledSourceRepository] with the real ordering: pinned first, then the manual order, a new source at the
 * end. [add] and [remove] are for the installer fake and for arranging a test.
 */
public class FakeInstalledSourceRepository(
    initial: List<InstalledSource> = emptyList(),
) : InstalledSourceRepository {
    private val rows = MutableStateFlow(initial)

    override val installed: Flow<List<InstalledSource>> = rows.map { list -> list.filter { it.pinned } + list.filterNot { it.pinned } }

    /** The code a test stored for a source, if any. */
    public val codes: MutableMap<String, String> = mutableMapOf()

    /** Installs [source], or replaces its listing fields and keeps the reader's switches when it is already installed. */
    public fun add(source: InstalledSource) {
        val existing = rows.value.firstOrNull { it.id == source.id }
        rows.value =
            if (existing == null) {
                rows.value + source
            } else {
                rows.value.map {
                    if (it.id != source.id) {
                        it
                    } else {
                        source.copy(
                            enabled = existing.enabled,
                            pinned = existing.pinned,
                            alwaysIncognito = existing.alwaysIncognito,
                            allowAllHosts = existing.allowAllHosts,
                            ratingOverride = existing.ratingOverride,
                            pinnedFeedIds = existing.pinnedFeedIds,
                        )
                    }
                }
            }
    }

    /** Uninstalls the source with [id], if it is installed. */
    public fun remove(id: String) {
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun get(id: String): InstalledSource? = rows.value.firstOrNull { it.id == id }

    override suspend fun sourceCode(id: String): String? = codes[id]

    override suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ): Unit = change(id) { it.copy(enabled = enabled) }

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ): Unit = change(id) { it.copy(pinned = pinned) }

    override suspend fun setAlwaysIncognito(
        id: String,
        value: Boolean,
    ): Unit = change(id) { it.copy(alwaysIncognito = value) }

    override suspend fun setAllowAllHosts(
        id: String,
        value: Boolean,
    ): Unit = change(id) { it.copy(allowAllHosts = value) }

    override suspend fun setRatingOverride(
        id: String,
        value: SourceContentRating?,
    ): Unit = change(id) { it.copy(ratingOverride = value) }

    override suspend fun toggleFeedPinned(
        id: String,
        feedId: String,
    ): Unit =
        change(id) { source ->
            val pinned = source.pinnedFeedIds
            source.copy(pinnedFeedIds = if (feedId in pinned) pinned - feedId else listOf(feedId) + pinned)
        }

    override suspend fun setOrder(orderedIds: List<String>) {
        val byId = rows.value.associateBy { it.id }
        val listed = orderedIds.mapNotNull { byId[it] }
        rows.value = listed + rows.value.filter { it.id !in orderedIds }
    }

    private fun change(
        id: String,
        transform: (InstalledSource) -> InstalledSource,
    ) {
        rows.value = rows.value.map { if (it.id == id) transform(it) else it }
    }
}
