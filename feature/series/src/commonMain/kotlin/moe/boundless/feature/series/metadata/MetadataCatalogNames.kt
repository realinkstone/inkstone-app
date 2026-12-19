package moe.boundless.feature.series.metadata

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.catalog.CatalogNames
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.sources.catalog.CatalogNameLookup
import moe.boundless.data.sources.catalog.SearchNameLookup

/**
 * The title databases as the merged catalogue's source of alternate titles: the record found for a name gives the name it is best
 * known by first, then its native name and every other name. The repository already matches a name exactly (case and punctuation
 * ignored), so an answer is a record that carries the name asked.
 */
internal class MetadataCatalogNames(
    private val metadata: MetadataRepository,
) : CatalogNameLookup {
    override suspend fun namesOf(
        title: String,
        novel: Boolean,
    ): Outcome<CatalogNames?> =
        when (val result = metadata.forSeries(listOf(title), novel)) {
            is Outcome.Failure -> result
            is Outcome.Success -> Outcome.Success(result.value?.let { CatalogNames("${it.provider}:${it.id}", namesOf(it)) })
        }

    private fun namesOf(record: moe.boundless.data.metadata.SeriesMetadata): List<String> =
        (listOf(record.title) + listOfNotNull(record.nativeTitle) + record.alternateTitles)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
}

/** The title databases as the Search tab's source of other names: the work a typed name is close to, with every name it goes by. */
internal class MetadataSearchNames(
    private val metadata: MetadataRepository,
) : SearchNameLookup {
    override suspend fun namesFor(
        query: String,
        novel: Boolean,
    ): Outcome<List<String>?> = metadata.namesFor(query, novel)
}
