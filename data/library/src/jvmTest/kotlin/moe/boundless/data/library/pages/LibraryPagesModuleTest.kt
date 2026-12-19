package moe.boundless.data.library.pages

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.libraryModule
import moe.boundless.data.testing.testNewEntry
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The library module binds the pages over the one database, and the graph resolves them with no extra binding. */
class LibraryPagesModuleTest {
    @Test
    fun `the module binds the real pages as one instance`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlLibraryPages>(app.koin.get<LibraryPages>())
        assertSame(app.koin.get<LibraryPages>(), app.koin.get<LibraryPages>())
        app.close()
    }

    @Test
    fun `a title saved through the graph is on the first page and the chips for other slices are empty`() =
        runTest {
            val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
            val library = app.koin.get<LibraryRepository>()
            val pages = app.koin.get<LibraryPages>()
            library.add(testNewEntry("a", title = "Alpha")).ok()
            library.add(testNewEntry("b", title = "Beta")).ok()
            val query = LibraryQuery(order = LibraryOrder.By(LibrarySortKey.Title, descending = true))

            val page = pages.page(query, null, 60).ok()

            assertEquals(listOf("ext:b", "ext:a"), page.rows.map { it.key })
            assertEquals(LibraryPage(emptyList(), null), pages.page(query.copy(progress = LibraryProgressFilter.Downloaded), null, 60).ok())
            assertEquals(listOf("ext:b", "ext:a"), pages.rows(listOf(page.rows[0].series, page.rows[1].series)).ok().map { it.key })
            app.close()
        }
}
