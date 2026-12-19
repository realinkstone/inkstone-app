package moe.boundless.data.library.pages

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope

/**
 * The statements of the Library tab's pages (design 7.4), built from closed enums because a `.sq` file cannot choose its
 * `ORDER BY`. Every identifier in a text comes from an enum ([SortIndex], [Direction], [KeysetForm]) or from a constant here,
 * and every value is bound: a title, a source id, a shelf id and a search text never reach the text. The table is aliased `e`
 * (and a shelf's membership `m`) in every statement, so one filter text serves every scope.
 *
 * `LibraryPageSqlTest` and `LibraryPlanTest` hold the texts to the shapes of `LibraryQueryPlanTest` in `core/database`.
 */
internal object LibraryPageSql {
    /** The columns of a full row, in the order [PageRows] reads them. */
    const val ROW_COLUMNS: String =
        "e.sourceId, e.mangaId, e.sourceLabel, e.title, e.titleKey, e.coverUrl, e.imageHeadersJson, e.contentRating, e.status, " +
            "e.medium, e.knownChapterCount, e.newChapterCount, e.readCount, e.unreadCount, e.progressPermille, e.pinned, " +
            "e.trackerScore, e.latestChapterAtEpochMillis, e.addedAtEpochMillis, e.lastReadAtEpochMillis, e.genresJson, " +
            "e.trackerStatus, e.trackerStatusAtEpochMillis"

    private const val TITLE_TABLE = "libraryEntryEntity e"
    private const val MEMBERS = "libraryEntryCategoryEntity"
    private const val TIE_BREAK = "titleKey, sourceId, mangaId"

    /** The pinned titles of the query's scope and filters (the first page only): the partial index, ordered in memory. */
    fun pinned(query: LibraryQuery): PageStatement {
        val scope = scopeOf(query.scope)
        val filters = PageFilters.of(query)
        return select(ROW_COLUMNS, scope, listOf("e.pinned = 1") + filters.conditions, filters.binds, tail = "")
    }

    /**
     * One batch of an indexed page: up to [count] unpinned rows after [after] (null for the first), in the order of [index] and
     * [direction]. A shelf starts from its members, Uncategorized adds the membership probe, and the filters of [query] ride
     * along as residual predicates. The caller asks for one more row than it wants, to learn whether the table goes on.
     */
    fun page(
        query: LibraryQuery,
        index: SortIndex,
        direction: Direction,
        form: KeysetForm,
        after: LibraryCursor?,
        count: Int,
    ): PageStatement {
        val scope = scopeOf(query.scope)
        val filters = PageFilters.of(query)
        val conditions = ArrayList<String>()
        val binds = ArrayList<Bind>()
        conditions += "e.pinned = 0"
        conditions += filters.conditions
        binds += filters.binds
        if (after != null) {
            val keyset = keyset(index, direction, form, after)
            conditions += keyset.condition
            binds += keyset.binds
        }
        binds += Bind.Integer(count.toLong())
        return select(ROW_COLUMNS, scope, conditions, binds, tail = " ORDER BY ${orderBy(index, direction)} LIMIT ?")
    }

    /**
     * The Continue Reading rail (design 7.4): titles with a history row or a read chapter, not finished, walking the last read
     * index backwards, pinned or not. Ties break descending like the sort, so the order is that of [moe.boundless.core.model.library.LibraryOrdering.continueReading].
     */
    fun continueRail(
        form: KeysetForm,
        after: LibraryCursor?,
        count: Int,
    ): PageStatement {
        val conditions = ArrayList<String>()
        val binds = ArrayList<Bind>()
        conditions += "(e.lastReadAtEpochMillis > 0 OR e.readCount > 0)"
        conditions += "NOT (e.knownChapterCount > 0 AND e.readCount >= e.knownChapterCount)"
        if (after != null) {
            val keyset = keyset(SortIndex.LastRead, Direction.Descending, form, after)
            conditions += keyset.condition
            binds += keyset.binds
        }
        binds += Bind.Integer(count.toLong())
        val tail = " ORDER BY ${orderBy(SortIndex.LastRead, Direction.Descending)} LIMIT ?"
        return select(ROW_COLUMNS, ScopeSql(TITLE_TABLE, emptyList(), emptyList()), conditions, binds, tail)
    }

    /**
     * The light columns of a scope for an ordering made in memory: the key, the title key, the pinned flag and one more column
     * the order needs (the sort column, the reading progress or the shelf position; NULL when it needs none). Pinned and unpinned
     * titles both, because the first page leads with the pinned ones.
     */
    fun light(
        query: LibraryQuery,
        order: LibraryOrder,
    ): PageStatement {
        val scope = scopeOf(query.scope)
        val filters = PageFilters.of(query)
        val extra =
            when (order) {
                is LibraryOrder.By -> SortIndex.of(order.key).takeUnless { it == SortIndex.Title }?.let { "e.${it.column}" } ?: "NULL"
                is LibraryOrder.Progress -> "e.progressPermille"
                is LibraryOrder.Custom -> if (query.scope is LibraryScope.Shelf) "m.position" else "NULL"
                is LibraryOrder.Shuffled -> "NULL"
            }
        return select("e.sourceId, e.mangaId, e.titleKey, e.pinned, $extra", scope, filters.conditions, filters.binds, tail = "")
    }

    /** One row by its primary key. */
    fun byKey(series: SeriesRef): PageStatement =
        PageStatement(
            "SELECT $ROW_COLUMNS FROM $TITLE_TABLE WHERE e.sourceId = ? AND e.mangaId = ?",
            listOf(Bind.Text(series.sourceId), Bind.Text(series.mangaId)),
        )

    /** The unfiltered title page with the row value predicate: the shape [KeysetProbe] explains. */
    fun probe(): PageStatement =
        page(
            query = LibraryQuery(),
            index = SortIndex.Title,
            direction = Direction.Ascending,
            form = KeysetForm.RowValue,
            after = LibraryCursor(),
            count = PROBE_COUNT,
        )

    private const val PROBE_COUNT: Int = 61

    /** What a keyset predicate is: its text and the values it binds. */
    class Keyset(
        val condition: String,
        val binds: List<Bind>,
    )

    /** "After [after]" in the order of [index] and [direction], in the given [form]. */
    fun keyset(
        index: SortIndex,
        direction: Direction,
        form: KeysetForm,
        after: LibraryCursor,
    ): Keyset {
        val columns = keyColumns(index).map { "e.$it" }
        val values = keyValues(index, after)
        return when (form) {
            KeysetForm.RowValue -> {
                val marks = columns.joinToString(", ") { "?" }
                Keyset("(${columns.joinToString(", ")}) ${direction.pastCursor} ($marks)", values)
            }

            KeysetForm.Portable -> {
                Keyset(portable(columns, direction), portableBinds(values))
            }
        }
    }

    // a >= ? AND (a > ? OR (a = ? AND (b > ? OR (b = ? AND c > ?)))): the leading term lets the planner start the range.
    private fun portable(
        columns: List<String>,
        direction: Direction,
    ): String {
        fun term(at: Int): String =
            if (at == columns.lastIndex) {
                "${columns[at]} ${direction.pastCursor} ?"
            } else {
                "(${columns[at]} ${direction.pastCursor} ? OR (${columns[at]} = ? AND ${term(at + 1)}))"
            }
        return "(${columns.first()} ${direction.pastOrSame} ? AND ${term(0)})"
    }

    private fun portableBinds(values: List<Bind>): List<Bind> {
        val out = ArrayList<Bind>()
        out += values.first()
        for (at in 0 until values.lastIndex) {
            out += values[at]
            out += values[at]
        }
        out += values.last()
        return out
    }

    /** The columns a cursor of [index] is made of: the sort column then the tie break; the title sort is its tie break. */
    fun keyColumns(index: SortIndex): List<String> =
        if (index == SortIndex.Title) {
            TIE_BREAK.split(", ")
        } else {
            listOf(index.column) + TIE_BREAK.split(", ")
        }

    private fun keyValues(
        index: SortIndex,
        cursor: LibraryCursor,
    ): List<Bind> {
        val tail = listOf(Bind.Text(cursor.titleKey), Bind.Text(cursor.sourceId), Bind.Text(cursor.mangaId))
        val lead =
            when {
                index == SortIndex.Title -> return tail
                index.isReal -> Bind.Real(cursor.sortValue)
                else -> Bind.Integer(cursor.sortValue.toLong())
            }
        return listOf(lead) + tail
    }

    private fun orderBy(
        index: SortIndex,
        direction: Direction,
    ): String = keyColumns(index).joinToString(", ") { "e.$it ${direction.keyword}" }

    /** The tables of a scope, and the conditions that restrict them to it. */
    private class ScopeSql(
        val from: String,
        val conditions: List<String>,
        val binds: List<Bind>,
    )

    private fun scopeOf(scope: LibraryScope): ScopeSql =
        when (scope) {
            LibraryScope.All -> {
                ScopeSql(TITLE_TABLE, emptyList(), emptyList())
            }

            LibraryScope.Uncategorized -> {
                val none = "NOT EXISTS (SELECT 1 FROM $MEMBERS m WHERE m.sourceId = e.sourceId AND m.mangaId = e.mangaId)"
                ScopeSql(TITLE_TABLE, listOf(none), emptyList())
            }

            is LibraryScope.Shelf -> {
                val from = "$MEMBERS m JOIN libraryEntryEntity e ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId"
                ScopeSql(from, listOf("m.categoryId = ?"), listOf(Bind.Text(scope.categoryId)))
            }
        }

    private fun select(
        columns: String,
        scope: ScopeSql,
        conditions: List<String>,
        binds: List<Bind>,
        tail: String,
    ): PageStatement {
        val all = scope.conditions + conditions
        val where = if (all.isEmpty()) "" else " WHERE ${all.joinToString(" AND ")}"
        return PageStatement("SELECT $columns FROM ${scope.from}$where$tail", scope.binds + binds)
    }
}
