package moe.boundless.data.library.pages

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CancellationException

/**
 * How a keyset page says "after this row". The row value comparison `(a, b, c) > (?, ?, ?)` is one index range on a current
 * SQLite and, on some versions, a range on the first column and then a sort. The portable form spells the same thing with
 * plain comparisons that every version turns into the range (design 7.4). Both give the same pages.
 */
internal enum class KeysetForm {
    /** `(a, b, c) > (?, ?, ?)`. */
    RowValue,

    /** `a >= ? AND (a > ? OR (a = ? AND (b > ? OR (b = ? AND c > ?))))`. */
    Portable,
    ;

    companion object {
        /**
         * The form to use given the plan the database chose for the row value title page: the row value form when it walks
         * the title index without sorting, the portable one when the plan sorts or does not use the index at all.
         */
        fun forPlan(plan: String): KeysetForm = if (SORTS in plan || TITLE_INDEX !in plan) Portable else RowValue

        private const val SORTS = "TEMP B-TREE"
        private const val TITLE_INDEX = "libraryByTitle"
    }
}

/**
 * Asks the database once how it plans the unfiltered title page with the row value predicate (a filtered shape is never
 * probed, because the source filter sorts by design), and answers with the [KeysetForm] the process uses from then on. It takes
 * the driver, so a test hands it a driver that answers `EXPLAIN` with the plan it wants to see.
 */
internal class KeysetProbe(
    private val driver: SqlDriver,
) {
    /** The form for this database. A probe that cannot run answers with the portable form, which is right everywhere. */
    fun detect(): KeysetForm =
        try {
            KeysetForm.forPlan(explain(LibraryPageSql.probe()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            KeysetForm.Portable
        }

    private fun explain(statement: PageStatement): String {
        val steps = ArrayList<String>()
        driver.executeQuery(
            identifier = null,
            sql = "EXPLAIN QUERY PLAN ${statement.sql}",
            mapper = { cursor ->
                while (cursor.next().value) steps += cursor.getString(PLAN_DETAIL).orEmpty()
                QueryResult.Unit
            },
            parameters = statement.binds.size,
            binders = bindAll(statement.binds),
        )
        return steps.joinToString("\n")
    }

    private companion object {
        /** The fourth column of `EXPLAIN QUERY PLAN`: the sentence that names the index and the sort. */
        const val PLAN_DETAIL: Int = 3
    }
}
