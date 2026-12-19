package moe.boundless.feature.sources.catalog.support

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.hasUpdateFrom
import moe.boundless.core.model.isFromRepo
import moe.boundless.core.model.sortedForBrowsing
import moe.boundless.core.model.visible
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.LanguageOrder
import moe.boundless.feature.sources.catalog.ListingInstallStatus
import moe.boundless.feature.sources.catalog.ListingRow
import moe.boundless.feature.sources.catalog.RepoCatalogUiState
import moe.boundless.feature.sources.matches

/**
 * Turns a [CatalogModel] into the state the view shows. The work that grows with the manifest (the gate, the sort, one row
 * per listing) is done once per manifest and gate and kept, so a keystroke in the search field or a finished install only
 * filters and relabels. A manifest can list 5,000 sources, so one render of a keystroke has to stay cheap.
 *
 * Not thread safe: one render at a time, which is how the state holder's pipeline calls it.
 */
internal class CatalogRenderer {
    private var visible: VisibleListings? = null

    /** The state for [model]. */
    fun render(model: CatalogModel): RepoCatalogUiState {
        // The rows depend on the gate and on what is installed, so a Ready catalog waits until both have been read once.
        val ready = model.rulesLoaded && model.installedLoaded
        val phase = if (model.phase == CatalogPhase.Ready && !ready) CatalogPhase.Loading else model.phase
        val listed = if (ready) visibleListings(model) else null
        return RepoCatalogUiState(
            repoUrl = model.repoUrl,
            repoName = model.repoName,
            phase = phase,
            rows = if (listed == null) emptyList() else rowsFor(listed, model),
            totalListed = listed?.candidates?.size ?: 0,
            hiddenRestricted = listed?.hiddenRestricted ?: 0,
            query = model.query,
            mediumFilter = model.mediumFilter,
            languageOrder = model.languageOrder,
            error = model.error,
            message = model.message,
        )
    }

    private fun visibleListings(model: CatalogModel): VisibleListings {
        val showAdult = model.rules.settings.effectiveShowAdultSources
        visible?.let { kept -> if (kept.matches(model.fetched, showAdult)) return kept }
        val shown = model.fetched.visible(showAdult).sortedForBrowsing()
        val built =
            VisibleListings(
                source = model.fetched,
                showAdult = showAdult,
                candidates = shown.map { listing -> Candidate(listing, listing.toRow()) },
                hiddenRestricted = model.fetched.size - shown.size,
            )
        visible = built
        return built
    }

    private fun rowsFor(
        listed: VisibleListings,
        model: CatalogModel,
    ): List<ListingRow> {
        val installedById = model.installed.associateBy { it.id }
        val needle = model.query.trim()
        val kept = ArrayList<Candidate>(listed.candidates.size)
        for (candidate in listed.candidates) {
            val listing = candidate.listing
            if (!model.mediumFilter.matches(listing.medium)) continue
            if (needle.isNotEmpty() && !listing.matchesQuery(needle)) continue
            kept += candidate
        }

        fun rowOf(candidate: Candidate) =
            candidate.rowFor(installedById[candidate.listing.id], candidate.listing.id in model.installing, model.repoUrl)
        if (model.languageOrder == LanguageOrder.Off) return kept.map(::rowOf)
        // The shared order is safe first and then A to Z, and a grouping keeps that inside each language.
        val groups = kept.groupBy { languageKey(it.listing.language) }
        val keys = orderedLanguageKeys(groups.mapValues { it.value.size }, model.languageOrder)
        val rows = ArrayList<ListingRow>(kept.size)
        for (key in keys) {
            val members = groups.getValue(key)
            members.forEachIndexed { index, candidate ->
                val row = rowOf(candidate)
                rows += if (index == 0) row.copy(groupTitle = languageTitle(key), groupCount = members.size) else row
            }
        }
        return rows
    }

    /** The manifest the gate was applied to, and what came of it. Kept while neither the manifest nor the gate changes. */
    private class VisibleListings(
        val source: List<SourceListing>,
        val showAdult: Boolean,
        val candidates: List<Candidate>,
        val hiddenRestricted: Int,
    ) {
        fun matches(
            manifest: List<SourceListing>,
            adult: Boolean,
        ): Boolean = source === manifest && showAdult == adult
    }

    /** A listing with its row as it reads when nothing is installed, shared by every state that keeps it unchanged. */
    private class Candidate(
        val listing: SourceListing,
        val base: ListingRow,
    ) {
        fun rowFor(
            installedSource: InstalledSource?,
            installing: Boolean,
            repoUrl: String,
        ): ListingRow =
            when {
                installing -> {
                    base.copy(status = ListingInstallStatus.Installing, installedVersion = installedSource?.version)
                }

                installedSource == null -> {
                    base
                }

                !installedSource.isFromRepo(repoUrl) -> {
                    base.copy(
                        status = ListingInstallStatus.Installed,
                        installedVersion = installedSource.version,
                        installedFromOtherRepo = true,
                    )
                }

                installedSource.hasUpdateFrom(listing, repoUrl) -> {
                    base.copy(status = ListingInstallStatus.UpdateAvailable, installedVersion = installedSource.version)
                }

                else -> {
                    base.copy(status = ListingInstallStatus.Installed, installedVersion = installedSource.version)
                }
            }
    }
}

/** The search of the Dart `BrowseRepoScreen`: [needle] in the name, the description or a capability, ignoring case. */
private fun SourceListing.matchesQuery(needle: String): Boolean =
    name.contains(needle, ignoreCase = true) ||
        description?.contains(needle, ignoreCase = true) == true ||
        capabilities.any { it.contains(needle, ignoreCase = true) }

private fun SourceListing.toRow(): ListingRow =
    ListingRow(
        id = id,
        name = name,
        version = version,
        description = description,
        medium = medium,
        rating = contentRating,
        language = language,
        icon = iconUrl?.let { ImageRef(url = it, sourceId = id) },
        status = ListingInstallStatus.NotInstalled,
        installedVersion = null,
    )
