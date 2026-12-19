package moe.boundless.data.library

import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.data.library.backup.history.TrackedTitleMarks
import moe.boundless.data.library.sql.SqlReadMarks
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LibraryModuleTest {
    @Test
    fun `the module binds the real read marks over the database`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlReadMarks>(app.koin.get<ReadMarks>())
        app.close()
    }

    @Test
    fun `the module binds the tracked title facts and one incognito switch`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<TrackedTitleMarks>(app.koin.get<TitleMarks>())
        assertSame(app.koin.get<IncognitoSession>(), app.koin.get<IncognitoSession>())
        app.close()
    }

    @Test
    fun `the incognito switch starts off and is flipped by set`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
        val session = app.koin.get<IncognitoSession>()

        assertFalse(session.active.value)
        session.set(true)
        assertTrue(session.active.value)
        app.close()
    }
}
