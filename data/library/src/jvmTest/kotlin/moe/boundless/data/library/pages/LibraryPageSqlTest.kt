package moe.boundless.data.library.pages

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.StatusNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The statements of design 7.4 as text. Every identifier comes from an enum and every value is bound, so a title, a source id
 * or a shelf id with a quote in it changes a bind and never the text; the number of `?` marks always equals the number of
 * values; and the filters spell the rules of `LibraryOrdering` the way the plan tests of `core/database` expect.
 */
class LibraryPageSqlTest {
    private val cursor = LibraryCursor(sortValue = 12.0, titleKey = "t", sourceId = "s", mangaId = "m")
    private val title = LibraryOrder.By(LibrarySortKey.Title, descending = false)

    private fun page(
        query: LibraryQuery = LibraryQuery(),
        index: SortIndex = SortIndex.Title,
        direction: Direction = Direction.Ascending,
        form: KeysetForm = KeysetForm.RowValue,
        after: LibraryCursor? = null,
        count: Int = 61,
    ) = LibraryPageSql.page(query, index, direction, form, after, count)

    @Test
    fun `the first page of the title sort is the index walk with the pinned flag and a limit`() {
        val statement = page()

        assertEquals(
            "SELECT ${LibraryPageSql.ROW_COLUMNS} FROM libraryEntryEntity e WHERE e.pinned = 0 " +
                "ORDER BY e.titleKey ASC, e.sourceId ASC, e.mangaId ASC LIMIT ?",
            statement.sql,
        )
        assertEquals(listOf<Bind>(Bind.Integer(61)), statement.binds)
    }

    @Test
    fun `a later page adds the row value predicate in the direction of the sort`() {
        val statement = page(index = SortIndex.LastRead, direction = Direction.Descending, after = cursor)

        assertTrue(
            statement.sql.contains(
                "WHERE e.pinned = 0 AND (e.lastReadAtEpochMillis, e.titleKey, e.sourceId, e.mangaId) < (?, ?, ?, ?) " +
                    "ORDER BY e.lastReadAtEpochMillis DESC, e.titleKey DESC, e.sourceId DESC, e.mangaId DESC LIMIT ?",
            ),
            statement.sql,
        )
        assertEquals(
            listOf<Bind>(Bind.Integer(12), Bind.Text("t"), Bind.Text("s"), Bind.Text("m"), Bind.Integer(61)),
            statement.binds,
        )
    }

    @Test
    fun `the tracker score binds as a real and every other sort column as an integer`() {
        val score = page(index = SortIndex.Score, after = cursor)
        val added = page(index = SortIndex.Added, after = cursor)

        assertEquals(Bind.Real(12.0), score.binds.first())
        assertEquals(Bind.Integer(12), added.binds.first())
    }

    @Test
    fun `a shelf starts from its members and binds its id first`() {
        val statement = page(query = LibraryQuery(scope = LibraryScope.Shelf("s1")), after = cursor)

        assertTrue(
            statement.sql.contains(
                "FROM libraryEntryCategoryEntity m JOIN libraryEntryEntity e ON e.sourceId = m.sourceId AND e.mangaId = m.mangaId " +
                    "WHERE m.categoryId = ? AND e.pinned = 0",
            ),
            statement.sql,
        )
        assertEquals(Bind.Text("s1"), statement.binds.first())
    }

    @Test
    fun `uncategorized adds the membership probe`() {
        val statement = page(query = LibraryQuery(scope = LibraryScope.Uncategorized))

        assertTrue(
            statement.sql.contains(
                "WHERE NOT EXISTS (SELECT 1 FROM libraryEntryCategoryEntity m WHERE m.sourceId = e.sourceId AND m.mangaId = e.mangaId) " +
                    "AND e.pinned = 0",
            ),
            statement.sql,
        )
    }

    @Test
    fun `the progress chips are the rules of the reference ordering`() {
        fun condition(chip: LibraryProgressFilter) = page(query = LibraryQuery(progress = chip)).sql

        assertTrue(condition(LibraryProgressFilter.Unread).contains("AND e.readCount = 0 ORDER"))
        assertTrue(
            condition(LibraryProgressFilter.Started)
                .contains("AND e.readCount > 0 AND NOT (e.knownChapterCount > 0 AND e.readCount >= e.knownChapterCount) ORDER"),
        )
        assertTrue(
            condition(LibraryProgressFilter.Completed).contains("AND e.knownChapterCount > 0 AND e.readCount >= e.knownChapterCount ORDER"),
        )
    }

    @Test
    fun `the downloaded and tracked chips and the all chip add nothing to the text`() {
        val plain = page().sql

        for (chip in listOf(LibraryProgressFilter.All, LibraryProgressFilter.Downloaded, LibraryProgressFilter.Tracked)) {
            assertEquals(plain, page(query = LibraryQuery(progress = chip)).sql)
        }
    }

    @Test
    fun `a status filter matches the shown status against the names of the picked statuses`() {
        val statement = page(query = LibraryQuery(filters = LibraryFilters(statuses = setOf(MangaStatus.Cancelled))))

        assertTrue(statement.sql.contains("(${StatusSql.shown("e")}) IN (?)"), statement.sql)
        assertEquals(listOf<Bind>(Bind.Text("Cancelled")), statement.binds.dropLast(1))
    }

    @Test
    fun `the shown status reads every raw text the parser reads`() {
        val source = StatusSql.source("e")

        for (status in MangaStatus.entries) {
            for (raw in StatusNames.rawNames(status)) assertTrue(source.contains("'$raw'"), "$raw in $source")
        }
        assertTrue(source.endsWith("ELSE 'Unknown' END"), source)
    }

    @Test
    fun `several statuses are one list in a fixed order`() {
        val statement =
            page(query = LibraryQuery(filters = LibraryFilters(statuses = setOf(MangaStatus.Unknown, MangaStatus.Ongoing))))

        assertTrue(statement.sql.contains(") IN (?, ?)"), statement.sql)
        assertEquals(listOf<Bind>(Bind.Text("Ongoing"), Bind.Text("Unknown")), statement.binds.dropLast(1))
    }

    @Test
    fun `the type filter binds the stored medium names`() {
        val comics = page(query = LibraryQuery(filters = LibraryFilters(contentType = LibraryContentType.Comics)))
        val novels = page(query = LibraryQuery(filters = LibraryFilters(contentType = LibraryContentType.Novels)))

        assertTrue(comics.sql.contains("e.medium IS NOT ?"))
        assertEquals(listOf<Bind>(Bind.Text("novel"), Bind.Integer(61)), comics.binds)
        assertTrue(novels.sql.contains("e.medium IN (?, ?)"))
        assertEquals(listOf<Bind>(Bind.Text("novel"), Bind.Text("both"), Bind.Integer(61)), novels.binds)
    }

    @Test
    fun `the search trims lower cases and escapes the like characters`() {
        val statement = page(query = LibraryQuery(search = "  50%_Off\\Now "))

        assertTrue(statement.sql.contains("e.titleKey LIKE ? ESCAPE '\\'"), statement.sql)
        assertEquals(Bind.Text("%50\\%\\_off\\\\now%"), statement.binds.first())
    }

    @Test
    fun `a blank search adds no condition`() {
        assertEquals(page().sql, page(query = LibraryQuery(search = "   ")).sql)
    }

    @Test
    fun `escaping a title with the like characters makes each mean itself`() {
        assertEquals("100\\% pure a\\_b back\\\\slash", PageFilters.escapeLike("100% pure a_b back\\slash"))
    }

    @Test
    fun `a source filter binds at most two hundred ids and cuts the rest by id`() {
        val many = (0 until 250).map { "src%03d".format(it) }.toSet()
        val statement = page(query = LibraryQuery(filters = LibraryFilters(sourceIds = many)))

        val sources = statement.binds.filterIsInstance<Bind.Text>()
        assertEquals(200, sources.size)
        assertEquals(many.sorted().take(200).map { Bind.Text(it) }, sources)
        assertEquals(
            200,
            statement.sql
                .substringAfter("e.sourceId IN (")
                .substringBefore(")")
                .count { it == '?' },
        )
        assertEquals(200, PageFilters.cutSources(many).size)
    }

    @Test
    fun `hostile values change the binds and never the text`() {
        val hostile = "x'; DROP TABLE libraryEntryEntity; /*"
        val query =
            LibraryQuery(
                scope = LibraryScope.Shelf(hostile),
                filters = LibraryFilters(sourceIds = setOf(hostile)),
                search = hostile,
            )
        val plain = LibraryQuery(scope = LibraryScope.Shelf("a"), filters = LibraryFilters(sourceIds = setOf("a")), search = "a")
        val after = LibraryCursor(1.0, hostile, hostile, hostile)

        for (statement in listOf(
            page(query, after = after),
            LibraryPageSql.pinned(query),
            LibraryPageSql.light(query, title),
            LibraryPageSql.byKey(SeriesRef(hostile, hostile)),
        )) {
            assertFalse("DROP" in statement.sql, statement.sql)
            assertFalse("'" in statement.sql.replace("ESCAPE '\\'", ""), statement.sql)
        }
        assertEquals(page(plain, after = cursor).sql, page(query, after = after).sql)
        assertTrue(page(query, after = after).binds.contains(Bind.Text(hostile)))
    }

    @Test
    fun `the marks of every statement are as many as its values`() {
        for (scope in Narrowings.scopes) {
            for (narrowing in Narrowings.all) {
                val query = query(scope, title, narrowing)
                for (index in SortIndex.entries) {
                    for (direction in Direction.entries) {
                        for (form in KeysetForm.entries) {
                            for (after in listOf(null, cursor)) {
                                val statement = page(query, index, direction, form, after)
                                assertEquals(statement.binds.size, statement.sql.count { it == '?' }, statement.sql)
                            }
                        }
                    }
                }
                for (order in listOf(title, LibraryOrder.Progress(true), LibraryOrder.Shuffled(1L), LibraryOrder.Custom(false))) {
                    val light = LibraryPageSql.light(query, order)
                    assertEquals(light.binds.size, light.sql.count { it == '?' }, light.sql)
                }
                val pinned = LibraryPageSql.pinned(query)
                assertEquals(pinned.binds.size, pinned.sql.count { it == '?' }, pinned.sql)
            }
        }
        for (form in KeysetForm.entries) {
            val rail = LibraryPageSql.continueRail(form, cursor, 13)
            assertEquals(rail.binds.size, rail.sql.count { it == '?' }, rail.sql)
        }
    }

    @Test
    fun `no filter hints an index`() {
        for (narrowing in Narrowings.all) {
            val sql = page(query(LibraryScope.All, title, narrowing), after = cursor).sql
            assertFalse("INDEXED BY" in sql || "NOT INDEXED" in sql, sql)
        }
    }

    @Test
    fun `the continue rail walks the last read index backwards with the shape of the design`() {
        val statement = LibraryPageSql.continueRail(KeysetForm.RowValue, null, 13)

        assertEquals(
            "SELECT ${LibraryPageSql.ROW_COLUMNS} FROM libraryEntryEntity e WHERE (e.lastReadAtEpochMillis > 0 OR e.readCount > 0) " +
                "AND NOT (e.knownChapterCount > 0 AND e.readCount >= e.knownChapterCount) " +
                "ORDER BY e.lastReadAtEpochMillis DESC, e.titleKey DESC, e.sourceId DESC, e.mangaId DESC LIMIT ?",
            statement.sql,
        )
    }

    @Test
    fun `the pinned titles read the partial index shape`() {
        assertEquals(
            "SELECT ${LibraryPageSql.ROW_COLUMNS} FROM libraryEntryEntity e WHERE e.pinned = 1",
            LibraryPageSql.pinned(LibraryQuery()).sql,
        )
    }

    @Test
    fun `the light list carries one more column for the order that needs it`() {
        fun extra(
            order: LibraryOrder,
            scope: LibraryScope = LibraryScope.All,
        ) = LibraryPageSql
            .light(
                LibraryQuery(scope = scope, order = order),
                order,
            ).sql
            .substringAfter("e.pinned, ")
            .substringBefore(" FROM")

        assertEquals("NULL", extra(title))
        assertEquals("e.addedAtEpochMillis", extra(LibraryOrder.By(LibrarySortKey.DateAdded, false)))
        assertEquals("e.progressPermille", extra(LibraryOrder.Progress(false)))
        assertEquals("NULL", extra(LibraryOrder.Shuffled(1L)))
        assertEquals("m.position", extra(LibraryOrder.Custom(false), LibraryScope.Shelf("x")))
        assertEquals("NULL", extra(LibraryOrder.Custom(false), LibraryScope.All))
    }
}
