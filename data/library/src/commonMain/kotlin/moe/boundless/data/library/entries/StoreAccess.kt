package moe.boundless.data.library.entries

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.data.library.sql.storage

/**
 * How the SQL repositories of the library reach the database. Every call runs on the injected io dispatcher. A write is one
 * transaction and a refusal becomes an [Outcome.Failure]. A read that returns a plain value or a flow cannot fail that way, so
 * it gives the value its contract documents. Either way the detail goes to the [ErrorLog] and nothing is thrown out of the
 * module; cancellation is the one thing that is never swallowed.
 */
internal class StoreAccess(
    val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) {
    /** The dispatcher the generated query flows run their reads on. */
    val io: CoroutineDispatcher get() = dispatchers.io

    /** Runs [block] in one transaction. A refusal is logged under [what] and comes back as the storage failure. */
    suspend fun <T> outcome(
        what: String,
        block: () -> T,
    ): Outcome<T> = withContext(dispatchers.io) { storage { logged(what) { database.transactionWithResult { block() } } } }

    /** Like [outcome] for a block that can itself refuse, such as a validation. It must refuse before it writes. */
    suspend fun <T> outcomeOf(
        what: String,
        block: () -> Outcome<T>,
    ): Outcome<T> =
        when (val done = outcome(what, block)) {
            is Outcome.Success -> done.value
            is Outcome.Failure -> done
        }

    /** Reads [block] in one transaction, or gives [fallback] after logging why it could not. */
    suspend fun <T> read(
        what: String,
        fallback: T,
        block: () -> T,
    ): T =
        withContext(dispatchers.io) {
            try {
                database.transactionWithResult { block() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                report(what, failure)
                fallback
            }
        }

    /**
     * [source] with a refusal turned into [fallback], but only while nothing has been delivered: a flow that already told a
     * screen the real value keeps it, and the log has the reason. The flow ends after a refusal.
     */
    fun <T> guarded(
        what: String,
        fallback: T,
        source: Flow<T>,
    ): Flow<T> =
        flow {
            var delivered = false
            emitAll(
                source
                    .onEach { delivered = true }
                    .catch { cause ->
                        if (cause is CancellationException || cause !is Exception) throw cause
                        report(what, cause)
                        if (!delivered) emit(fallback)
                    },
            )
        }

    private inline fun <T> logged(
        what: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            report(what, failure)
            throw failure
        }

    private fun report(
        what: String,
        failure: Exception,
    ) {
        errorLog.record("The library could not do this: $what. ${failure.message.orEmpty()}".trim(), LogLevel.Error)
    }
}
