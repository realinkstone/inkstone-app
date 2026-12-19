package moe.boundless.data.sources.fakes

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.sources.state.InstalledSourceStore

/**
 * An in-memory [InstalledSourceStore] with the same ordering rules as the real one: pinned first, then the manual
 * order, a new install at the end, a reinstall in place keeping the switches.
 */
internal class FakeInstalledSourceStore : InstalledSourceStore {
    private val rows = MutableStateFlow<List<InstalledSource>>(emptyList())
    private val codes = mutableMapOf<String, String>()

    override val installed: Flow<List<InstalledSource>> =
        rows.map { list -> list.filter { it.pinned } + list.filterNot { it.pinned } }

    override suspend fun get(id: String): InstalledSource? = rows.value.firstOrNull { it.id == id }

    override suspend fun sourceCode(id: String): String? = codes[id]

    override suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = change(id) { it.copy(enabled = enabled) }

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) = change(id) { it.copy(pinned = pinned) }

    override suspend fun setAlwaysIncognito(
        id: String,
        value: Boolean,
    ) = change(id) { it.copy(alwaysIncognito = value) }

    override suspend fun setAllowAllHosts(
        id: String,
        value: Boolean,
    ) = change(id) { it.copy(allowAllHosts = value) }

    override suspend fun setRatingOverride(
        id: String,
        value: SourceContentRating?,
    ) = change(id) { it.copy(ratingOverride = value) }

    override suspend fun toggleFeedPinned(
        id: String,
        feedId: String,
    ) = change(id) { source ->
        val pinned = source.pinnedFeedIds
        source.copy(pinnedFeedIds = if (feedId in pinned) pinned - feedId else listOf(feedId) + pinned)
    }

    override suspend fun setOrder(orderedIds: List<String>) {
        val byId = rows.value.associateBy { it.id }
        val listed = orderedIds.mapNotNull { byId[it] }
        rows.value = listed + rows.value.filter { it.id !in orderedIds }
    }

    override suspend fun upsert(
        source: InstalledSource,
        sourceCode: String,
    ) {
        val existing = rows.value.firstOrNull { it.id == source.id }
        val merged =
            if (existing == null) {
                source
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
        rows.value = if (existing == null) rows.value + merged else rows.value.map { if (it.id == source.id) merged else it }
        codes[source.id] = sourceCode
    }

    override suspend fun delete(id: String) {
        rows.value = rows.value.filterNot { it.id == id }
        codes.remove(id)
    }

    private fun change(
        id: String,
        transform: (InstalledSource) -> InstalledSource,
    ) {
        rows.value = rows.value.map { if (it.id == id) transform(it) else it }
    }
}
