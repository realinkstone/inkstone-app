package moe.boundless.feature.sources.catalog.support

import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.LanguageOrder

/**
 * Everything the catalog is made of before it is rendered: the manifest, the gate, the installed list and what the reader did.
 * The state holder changes this one value and [CatalogRenderer] renders it off the main thread, so a store emitting while the
 * reader types never loses either.
 */
internal data class CatalogModel(
    val repoUrl: String,
    val repoName: String,
    val phase: CatalogPhase = CatalogPhase.Loading,
    /** The manifest's listings with the first listing of each id kept, in the manifest's order. Kept through a refresh. */
    val fetched: List<SourceListing> = emptyList(),
    val error: ScreenError? = null,
    val rules: ContentRules = ContentRules(),
    val rulesLoaded: Boolean = false,
    val installed: List<InstalledSource> = emptyList(),
    val installedLoaded: Boolean = false,
    /** The ids whose install or update is running. */
    val installing: Set<String> = emptySet(),
    val query: String = "",
    val mediumFilter: MediumFilter = MediumFilter.All,
    val languageOrder: LanguageOrder = LanguageOrder.Off,
    val message: UserMessage? = null,
)
