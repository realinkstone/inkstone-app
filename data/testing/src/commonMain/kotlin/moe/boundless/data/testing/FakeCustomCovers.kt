package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.preferences.CustomCovers

/** [CustomCovers] a test reads and fills in memory. */
public class FakeCustomCovers : CustomCovers {
    /** The `file://` address of each cover by title key. */
    public val current: MutableStateFlow<Map<String, String>> = MutableStateFlow(emptyMap())

    /** Every picture adopted, with the title it was for. */
    public val adopted: MutableList<Pair<SeriesRef, String>> = mutableListOf()

    /** When set, [adopt] fails with this and changes nothing. */
    public var failWith: AppError? = null

    override val covers: Flow<Map<String, String>> = current

    override suspend fun adopt(
        series: SeriesRef,
        path: String,
    ): Outcome<Unit> {
        failWith?.let { return Outcome.Failure(it) }
        adopted += series to path
        current.value = current.value + (libraryKey(series) to "file://$path")
        return Outcome.Success(Unit)
    }

    override suspend fun reset(series: SeriesRef) {
        current.value = current.value - libraryKey(series)
    }

    override suspend fun carry(
        from: SeriesRef,
        to: SeriesRef,
    ) {
        current.value[libraryKey(from)]?.let { current.value = current.value + (libraryKey(to) to it) }
    }

    override suspend fun sizeBytes(): Long = 0L
}
