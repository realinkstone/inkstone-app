package moe.boundless.data.sources.state

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SettingsField
import moe.boundless.core.security.SecretStore
import moe.boundless.data.sources.SecretKeys

/**
 * [SourceSettingsRepository] over SQLite and the `SecretStore`. Whether a value is secret is decided at write time by
 * the installed source's schema: a field declared `secure` keeps its value in the `SecretStore` and a row with
 * `secret = 1` and an empty value in SQLite. Reads follow the row, so a key that became secure keeps working until its
 * next write moves it. No table ever holds a secure value.
 */
internal class SqlSourceSettingsRepository(
    database: BoundlessDatabase,
    private val secrets: SecretStore,
    private val installed: InstalledSourceRepository,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) : SourceSettingsRepository {
    private val queries = database.sourceSettingEntityQueries

    override fun observe(sourceId: String): Flow<Map<String, String>> =
        queries
            .selectForSource(sourceId)
            .asFlow()
            .mapToList(dispatchers.io)
            .map { rows -> resolve(sourceId, rows.map { Row(it.key, it.value_, it.secret != 0L) }) }
            .distinctUntilChanged()

    override suspend fun all(sourceId: String): Map<String, String> {
        val rows =
            withContext(dispatchers.io) {
                queries.selectForSource(sourceId).executeAsList().map { Row(it.key, it.value_, it.secret != 0L) }
            }
        return resolve(sourceId, rows)
    }

    override suspend fun get(
        sourceId: String,
        key: String,
    ): String? {
        val row = withContext(dispatchers.io) { queries.selectOne(sourceId, key).executeAsOneOrNull() } ?: return null
        return if (row.secret != 0L) secretValue(sourceId, key) else row.value_
    }

    override suspend fun set(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> =
        guarded(COULD_NOT_SAVE) {
            if (isSecure(sourceId, key)) setSecure(sourceId, key, value) else setPlain(sourceId, key, value)
        }

    override suspend fun clear(sourceId: String): Outcome<Unit> =
        guarded("Could not clear the settings.") {
            // Secrets first: a refusal leaves the rows, so the values are still all there and a repeat finishes the job.
            val removed = secrets.removeAllWithPrefix(SecretKeys.settingsOf(sourceId))
            if (removed is Outcome.Failure) return@guarded removed
            writeRows { queries.deleteForSource(sourceId) }
        }

    private suspend fun setSecure(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> {
        val stored = secrets.put(SecretKeys.setting(sourceId, key), value)
        if (stored is Outcome.Failure) return stored
        return writeRows { queries.upsert(sourceId, key, "", 1L) }
    }

    private suspend fun setPlain(
        sourceId: String,
        key: String,
        value: String,
    ): Outcome<Unit> {
        // A key that was secure and no longer is leaves no old secret behind.
        val previous = withContext(dispatchers.io) { queries.selectOne(sourceId, key).executeAsOneOrNull() }
        if (previous != null && previous.secret != 0L) {
            val removed = secrets.remove(SecretKeys.setting(sourceId, key))
            if (removed is Outcome.Failure) return removed
        }
        return writeRows { queries.upsert(sourceId, key, value, 0L) }
    }

    private suspend fun isSecure(
        sourceId: String,
        key: String,
    ): Boolean =
        installed
            .get(sourceId)
            ?.settingsSchema
            .orEmpty()
            .any { it is SettingsField.Text && it.key == key && it.secure }

    private suspend fun resolve(
        sourceId: String,
        rows: List<Row>,
    ): Map<String, String> =
        buildMap {
            for (row in rows) {
                val value = if (row.secret) secretValue(sourceId, row.key) else row.value
                if (value != null) put(row.key, value)
            }
        }

    /** A secret that cannot be read is logged and left out, so the source sees a setting that was never set. */
    private suspend fun secretValue(
        sourceId: String,
        key: String,
    ): String? =
        when (val read = secrets.get(SecretKeys.setting(sourceId, key))) {
            is Outcome.Success -> {
                read.value
            }

            is Outcome.Failure -> {
                errorLog.record("Could not read the secure setting \"$key\" of \"$sourceId\": ${read.error.message}", LogLevel.Warning)
                null
            }
        }

    private suspend fun writeRows(block: () -> Unit): Outcome<Unit> =
        withContext(dispatchers.io) {
            block()
            Outcome.Success(Unit)
        }

    /** A write SQLite refuses (a full disk) becomes the failure the caller sees; only cancellation is thrown. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun guarded(
        failureMessage: String,
        block: suspend () -> Outcome<Unit>,
    ): Outcome<Unit> =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("$failureMessage ${failure.message.orEmpty()}".trim(), LogLevel.Error)
            Outcome.Failure(AppError.Storage(failureMessage))
        }

    private class Row(
        val key: String,
        val value: String,
        val secret: Boolean,
    )

    private companion object {
        const val COULD_NOT_SAVE = "Could not save the setting. The device storage may be full."
    }
}
