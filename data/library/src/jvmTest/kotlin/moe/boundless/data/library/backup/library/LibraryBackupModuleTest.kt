package moe.boundless.data.library.backup.library

import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.data.library.libraryModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class LibraryBackupModuleTest {
    @Test
    fun `the library module binds the backup port over the database`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlLibraryBackup>(app.koin.get<LibraryBackup>())
        assertSame(app.koin.get<LibraryBackup>(), app.koin.get<LibraryBackup>())
        app.close()
    }
}
