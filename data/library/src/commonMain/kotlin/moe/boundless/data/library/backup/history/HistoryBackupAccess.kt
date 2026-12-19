package moe.boundless.data.library.backup.history

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase

/**
 * How the history and link ports reach the database: a block on the io dispatcher, inside one transaction or not, a refusal
 * turned into an [Outcome] with a sentence that is safe to show, the detail in the [ErrorLog], and cancellation never swallowed.
 * [subject] is the plain name of the data in the sentences ("reading history", "tracker links").
 */
internal class HistoryBackupAccess(
    val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val subject: String,
) {
    /** Reads in one transaction, so the statements agree. */
    suspend fun <T> read(
        what: String,
        block: () -> T,
    ): Outcome<T> = run(what, "Your $subject could not be read for the backup. Try again.", inTransaction = true, block)

    /** Reads without a transaction, for a scan that can run long and must not hold the write lock. */
    suspend fun <T> scan(
        what: String,
        block: () -> T,
    ): Outcome<T> = run(what, "Your $subject could not be read for the backup. Try again.", inTransaction = false, block)

    /** Writes in one transaction that rolls back on any failure. */
    suspend fun <T> write(
        what: String,
        block: () -> T,
    ): Outcome<T> = run(what, "Your $subject could not be restored from the backup. Try again.", inTransaction = true, block)

    /** Like [scan] for a read that cannot fail for the reader: the [fallback] after the log has the reason. */
    suspend fun <T> scanOr(
        what: String,
        fallback: T,
        block: () -> T,
    ): T =
        when (val done = scan(what, block)) {
            is Outcome.Success -> done.value
            is Outcome.Failure -> fallback
        }

    private suspend fun <T> run(
        what: String,
        sentence: String,
        inTransaction: Boolean,
        block: () -> T,
    ): Outcome<T> =
        withContext(dispatchers.io) {
            try {
                Outcome.Success(if (inTransaction) database.transactionWithResult { block() } else block())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("The $subject backup could not do this: $what. ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Storage(sentence))
            }
        }
}
