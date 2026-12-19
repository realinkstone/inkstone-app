package moe.boundless.data.library.backup.history

import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.data.library.libraryModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class HistoryBackupModuleTest {
    @Test
    fun `the library module binds the history backup over the database as one instance`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlHistoryBackup>(app.koin.get<HistoryBackup>())
        assertSame(app.koin.get<HistoryBackup>(), app.koin.get<HistoryBackup>())
        app.close()
    }
}
