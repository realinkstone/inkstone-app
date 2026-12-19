package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/** One query SQLDelight sent to the driver: the text it generated and how it bound its parameters. */
class RecordedQuery(
    val sql: String,
    val parameters: Int,
    val binders: (SqlPreparedStatement.() -> Unit)?,
)

/**
 * Wraps a driver and remembers every query that ran through it. A plan test calls the generated query, then explains the
 * statement SQLDelight really produced from the `.sq` file, so editing a query cannot leave a copied string green.
 */
class RecordingSqlDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    val queries = mutableListOf<RecordedQuery>()

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        queries += RecordedQuery(sql, parameters, binders)
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }

    /** `EXPLAIN QUERY PLAN` of the most recent query, one line per step, bound exactly as the generated code bound it. */
    fun planOfLastQuery(): String {
        val last = queries.last()
        val steps = mutableListOf<String>()
        delegate.executeQuery(
            null,
            "EXPLAIN QUERY PLAN ${last.sql}",
            { cursor ->
                while (cursor.next().value) steps += cursor.getString(3).orEmpty()
                QueryResult.Unit
            },
            last.parameters,
            last.binders,
        )
        return steps.joinToString("\n")
    }
}
