package moe.boundless.desktop.ui.series

import moe.boundless.core.common.Outcome
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.metadata.SeriesMetadata

/** Metadata from memory, so no title test reaches the network. */
internal class FakeMetadata(
    var record: SeriesMetadata? = null,
) : MetadataRepository {
    val asked = mutableListOf<Pair<List<String>, Boolean>>()

    override suspend fun forSeries(
        titles: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> {
        asked += titles to novel
        return Outcome.Success(record)
    }
}
