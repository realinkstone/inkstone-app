package moe.boundless.data.library.pages

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/** One value bound to a `?` of a page statement. Values are always bound, never written into the text. */
internal sealed interface Bind {
    data class Text(
        val value: String,
    ) : Bind

    data class Integer(
        val value: Long,
    ) : Bind

    data class Real(
        val value: Double,
    ) : Bind
}

/** The text of a statement and the values of its `?` marks, in order. */
internal data class PageStatement(
    val sql: String,
    val binds: List<Bind>,
)

/** Runs [PageStatement]s straight on the driver, giving each distinct text its own statement cache identifier. */
internal class StatementRunner(
    private val driver: SqlDriver,
    private val ids: StatementIds,
) {
    /** Runs [statement] and maps its rows with [read], which must finish with the cursor before it returns. */
    fun <R> query(
        statement: PageStatement,
        read: (SqlCursor) -> R,
    ): R =
        driver
            .executeQuery(
                identifier = ids.of(statement.sql),
                sql = statement.sql,
                mapper = { cursor -> QueryResult.Value(read(cursor)) },
                parameters = statement.binds.size,
                binders = bindAll(statement.binds),
            ).value
}

/** The binder that gives each of [binds] to its `?`, counting from zero as SQLDelight does. */
internal fun bindAll(binds: List<Bind>): SqlPreparedStatement.() -> Unit =
    {
        binds.forEachIndexed { index, bind ->
            when (bind) {
                is Bind.Text -> bindString(index, bind.value)
                is Bind.Integer -> bindLong(index, bind.value)
                is Bind.Real -> bindDouble(index, bind.value)
            }
        }
    }
