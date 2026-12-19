package moe.boundless.data.library.updates

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.library.libraryModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The library module binds the status store over the one database, and the graph resolves it with no extra binding. */
class LibraryUpdateStatusModuleTest {
    @Test
    fun `the module binds the real store over the database`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlLibraryUpdateStatusStore>(app.koin.get<LibraryUpdateStatusStore>())
        app.close()
    }

    @Test
    fun `the store is one instance for the whole app`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertSame(app.koin.get<LibraryUpdateStatusStore>(), app.koin.get<LibraryUpdateStatusStore>())
        app.close()
    }

    @Test
    fun `a check recorded through the graph is read back through it`() =
        runTest {
            val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
            val store = app.koin.get<LibraryUpdateStatusStore>()
            assertNull(store.status.first())

            store.record(fullStatus(at = 5L))

            assertEquals(fullStatus(at = 5L), store.status.first())
            app.close()
        }
}
