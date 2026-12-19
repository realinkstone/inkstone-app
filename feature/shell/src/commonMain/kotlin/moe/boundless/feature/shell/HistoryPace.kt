package moe.boundless.feature.shell

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.library.ReadingHistory
import kotlin.time.Duration

/** The first value at once, then the latest one at most once per [gap]; a quiet flow adds no delay. */
internal fun <T> Flow<T>.paced(gap: Duration): Flow<T> =
    conflate().transform {
        emit(it)
        delay(gap)
    }

/**
 * Every row of the history, read at most once per [gap]. Every page turn writes a row, and [ReadingHistory.records] maps all 3000
 * again each time, so the cheap head is what is followed and the rows are read once per pace.
 */
internal fun ReadingHistory.recordsEvery(gap: Duration): Flow<List<HistoryRecord>> = head.paced(gap).map { records.first() }
