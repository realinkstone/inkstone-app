package moe.boundless.data.testing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.data.sources.catalog.CatalogCrawl

/** A [CatalogCrawl] a test drives: set [progress] by hand and read how often the screen asked. */
public class FakeCatalogCrawl : CatalogCrawl {
    private val state = MutableStateFlow(CatalogProgress())

    override val progress: StateFlow<CatalogProgress> = state.asStateFlow()

    /** How many times the first pages were asked for on open. */
    public var requests: Int = 0
        private set

    /** How many times a pull to refresh asked for them again. */
    public var refreshes: Int = 0
        private set

    /** How many times the catalogue was emptied and the crawl asked to begin again. */
    public var restarts: Int = 0
        private set

    public fun set(progress: CatalogProgress) {
        state.value = progress
    }

    override fun requestFirstPages() {
        requests += 1
    }

    override fun refreshFirstPagesNow() {
        refreshes += 1
    }

    override fun restart() {
        restarts += 1
    }
}
