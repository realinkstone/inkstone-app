package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.libraryModule
import moe.boundless.data.testing.testNewEntry
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The library module binds the two repositories over the one database, and the graph resolves them with no extra binding. */
class StoreModuleTest {
    @Test
    fun `the module binds the real repositories over the database`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlLibraryRepository>(app.koin.get<LibraryRepository>())
        assertIs<SqlCategoryRepository>(app.koin.get<CategoryRepository>())
        app.close()
    }

    @Test
    fun `each repository is one instance for the whole app`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertSame(app.koin.get<LibraryRepository>(), app.koin.get<LibraryRepository>())
        assertSame(app.koin.get<CategoryRepository>(), app.koin.get<CategoryRepository>())
        app.close()
    }

    @Test
    fun `a title saved through the graph is found on the shelf it was filed on`() =
        runTest {
            val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
            val library = app.koin.get<LibraryRepository>()
            val categories = app.koin.get<CategoryRepository>()

            val shelf = categories.create("Reading").value()
            library.add(testNewEntry("a", categoryIds = setOf(shelf.id))).value()

            assertEquals(setOf(shelf.id), library.get(SeriesRef("ext", "a"))?.categoryIds)
            app.close()
        }
}
