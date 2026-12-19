package moe.boundless.feature.settings.storage

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.preferences.ReadingCachePreferences
import moe.boundless.data.sources.catalog.CatalogCrawl
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.runtime.ChapterContentStore

/**
 * State holder of the Storage page: what the app keeps on this device by kind (downloads, imported titles, cached pictures, the
 * rest), the Reading Cache limit and emptying the picture caches. A measure that fails counts as nothing rather than failing the
 * page.
 */
public class StorageViewModel internal constructor(
    private val downloadedBytes: suspend () -> Long,
    private val importedBytes: suspend () -> Long,
    private val probe: StorageProbe,
    private val preferences: ReadingCachePreferences,
    private val chapters: ChapterContentStore? = null,
    private val catalogue: CatalogStore? = null,
    private val appearance: AppearancePreferences? = null,
    private val crawl: CatalogCrawl? = null,
) : ScreenViewModel<StorageUiState, StorageEvent>() {
    private val mutableState = MutableStateFlow(StorageUiState())
    override val state: StateFlow<StorageUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()

    init {
        viewModelScope.launch { preferences.limit.collect { limit -> mutableState.update { it.copy(limit = limit) } } }
        viewModelScope.launch {
            appearance?.settings?.collect { settings ->
                mutableState.update { it.copy(buildWholeCatalogue = settings.buildWholeCatalogue) }
            }
        }
        measure()
    }

    override fun onEvent(event: StorageEvent) {
        when (event) {
            is StorageEvent.SetLimit -> {
                viewModelScope.launch { preferences.setLimit(event.limit) }
            }

            StorageEvent.ClearReadingCache -> {
                clear()
            }

            StorageEvent.ClearCatalogue -> {
                clearCatalogue()
            }

            is StorageEvent.SetBuildWholeCatalogue -> {
                viewModelScope.launch { appearance?.update { it.copy(buildWholeCatalogue = event.on) } }
            }

            StorageEvent.Refresh -> {
                measure()
            }

            is StorageEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun measure() {
        viewModelScope.launch {
            val downloaded = safely { downloadedBytes() }
            val imported = safely { importedBytes() }
            val images = safely { probe.readingCacheBytes() }
            val kept = safely { chapters?.bytes() ?: 0L }
            val other = safely { probe.otherBytes() }
            val titles = runCatching { catalogue?.size() ?: 0 }.getOrDefault(0)
            val rows =
                listOf(
                    StorageRow(StorageBucket.Downloads, downloaded),
                    StorageRow(StorageBucket.Imports, imported),
                    StorageRow(StorageBucket.Images, images),
                    StorageRow(StorageBucket.Chapters, kept),
                    StorageRow(StorageBucket.Other, other),
                ).filter { it.bytes > 0 }.sortedByDescending { it.bytes }
            mutableState.update {
                it.copy(
                    isLoaded = true,
                    rows = rows,
                    totalBytes =
                        rows.sumOf { row ->
                            row.bytes
                        },
                    readingCacheBytes = images,
                    catalogueTitles = titles,
                )
            }
        }
    }

    private fun clearCatalogue() {
        viewModelScope.launch {
            catalogue?.clear()
            // The crawl keeps where it stood in memory: without this it would think every feed was read and leave the page empty.
            crawl?.restart()
            mutableState.update { it.copy(catalogueTitles = 0, message = UserMessage(ids.next(), CATALOGUE_CLEARED)) }
        }
    }

    private fun clear() {
        if (mutableState.value.isClearing) return
        mutableState.update { it.copy(isClearing = true) }
        viewModelScope.launch {
            // Both clear whatever the other does; the failure is told afterwards.
            val imagesFailed = runCatching { probe.clearReadingCache() }.isFailure
            val chaptersFailed = runCatching { chapters?.clear() }.isFailure
            val failed = imagesFailed || chaptersFailed
            mutableState.update { it.copy(isClearing = false, message = UserMessage(ids.next(), if (failed) CLEAR_FAILED else CLEARED)) }
            measure()
        }
    }

    private suspend fun safely(measure: suspend () -> Long): Long =
        try {
            measure().coerceAtLeast(0L)
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            0L
        }

    private companion object {
        const val CLEARED = "Reading cache cleared."
        const val CATALOGUE_CLEARED = "Merged catalogue cleared."
        const val CLEAR_FAILED = "The reading cache could not be cleared."
    }
}
