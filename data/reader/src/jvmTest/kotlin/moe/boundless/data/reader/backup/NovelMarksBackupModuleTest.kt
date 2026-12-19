package moe.boundless.data.reader.backup

import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.data.reader.readerDataModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class NovelMarksBackupModuleTest {
    @Test
    fun `the reader module binds the marks backup over the database as one instance`() {
        val app = koinApplication { modules(commonModule, databaseModule, readerDataModule) }

        assertIs<SqlNovelMarksBackup>(app.koin.get<NovelMarksBackup>())
        assertSame(app.koin.get<NovelMarksBackup>(), app.koin.get<NovelMarksBackup>())
        app.close()
    }
}
