package moe.boundless.data.library.backup.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase

/**
 * How the backup port reaches the database: one transaction on the io dispatcher, a refusal turned into an [Outcome] with a
 * sentence that is safe to show, the detail in the [ErrorLog], and cancellation never swallowed.
 */
internal class LibraryBackupAccess(
    val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) {
    /** Reads in one transaction, so the statements agree. A refusal is logged under [what] and comes back as [READ_FAILURE]. */
    suspend fun <T> read(
        what: String,
        block: () -> T,
    ): Outcome<T> = run(what, READ_FAILURE, inTransaction = true, block)

    /**
     * Reads without a transaction, for a scan that can run long: a transaction on a device takes the write lock, and a preview
     * must not hold it while it walks a whole file. Each statement sees the database as it is when it runs.
     */
    suspend fun <T> scan(
        what: String,
        block: () -> T,
    ): Outcome<T> = run(what, READ_FAILURE, inTransaction = false, block)

    /** Writes in one transaction that rolls back on any failure. A refusal comes back as [WRITE_FAILURE]. */
    suspend fun <T> write(
        what: String,
        block: () -> T,
    ): Outcome<T> = run(what, WRITE_FAILURE, inTransaction = true, block)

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
                errorLog.record("The library backup could not do this: $what. ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Storage(sentence))
            }
        }

    companion object {
        /** The sentence for a read the database refused. */
        const val READ_FAILURE: String = "Your library could not be read for the backup. Try again."

        /** The sentence for a write the database refused. */
        const val WRITE_FAILURE: String = "Your library could not be restored from the backup. Try again."
    }
}
