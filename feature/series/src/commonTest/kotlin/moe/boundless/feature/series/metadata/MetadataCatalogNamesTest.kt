package moe.boundless.feature.series.metadata

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.catalog.CatalogAliases
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.metadata.SeriesMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private fun record(
    title: String,
    native: String?,
    alternates: List<String>,
    id: Int = 119257,
    provider: String = "AniList",
) = SeriesMetadata(
    id = id,
    title = title,
    nativeTitle = native,
    alternateTitles = alternates,
    type = null,
    status = null,
    originalLanguage = null,
    contentRating = null,
    synopsis = null,
    startDate = null,
    endDate = null,
    totalChapters = null,
    totalVolumes = null,
    licensedInEnglish = null,
    publishers = emptyList(),
    tags = emptyList(),
    scores = emptyList(),
    popularityRank = null,
    authors = emptyList(),
    artists = emptyList(),
    links = emptyList(),
    url = null,
    provider = provider,
)

private class Answering(
    var answer: Outcome<SeriesMetadata?>,
) : MetadataRepository {
    val asked = mutableListOf<Pair<List<String>, Boolean>>()

    override suspend fun forSeries(
        titles: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> {
        asked += titles to novel
        return answer
    }
}

class MetadataCatalogNamesTest {
    private val orv =
        record(
            "Omniscient Reader's Viewpoint",
            "전지적 독자 시점",
            listOf("Omniscient Reader", "ORV", "Omniscient Reader's Viewpoint", " "),
        )

    @Test
    fun `a record gives its main name first and then every other name once`() =
        runTest {
            val lookup = MetadataCatalogNames(Answering(Outcome.Success(orv)))

            val names = (lookup.namesOf("Omniscient Reader", novel = false) as Outcome.Success).value!!

            assertEquals("AniList:119257", names.record)
            assertEquals(
                listOf("Omniscient Reader's Viewpoint", "전지적 독자 시점", "Omniscient Reader", "ORV"),
                names.names,
            )
        }

    @Test
    fun `the names plan an alias from the title that was asked`() =
        runTest {
            val lookup = MetadataCatalogNames(Answering(Outcome.Success(orv)))
            val names = (lookup.namesOf("Omniscient Reader", novel = false) as Outcome.Success).value

            val alias = CatalogAliases.plan("Omniscient Reader", names)!!

            assertEquals("omniscientreader", alias.compact)
            assertEquals("omniscientreadersviewpoint", alias.canonical)
        }

    @Test
    fun `the title and its kind go to the repository as asked`() =
        runTest {
            val repository = Answering(Outcome.Success(orv))

            MetadataCatalogNames(repository).namesOf("Lord of Mysteries", novel = true)

            assertEquals(listOf(listOf("Lord of Mysteries") to true), repository.asked)
        }

    @Test
    fun `no record is no names and a failure stays a failure`() =
        runTest {
            val none = MetadataCatalogNames(Answering(Outcome.Success(null)))
            assertNull((none.namesOf("Nothing Known", novel = false) as Outcome.Success).value)

            val failing = MetadataCatalogNames(Answering(Outcome.Failure(AppError.Network("offline"))))
            assertIs<Outcome.Failure>(failing.namesOf("Anything Here", novel = false))
        }
}
