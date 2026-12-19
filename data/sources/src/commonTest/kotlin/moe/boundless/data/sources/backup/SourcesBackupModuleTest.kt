package moe.boundless.data.sources.backup

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.sourcesBackupModule
import moe.boundless.data.sources.state.InstalledSourceRepository
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class SourcesBackupModuleTest {
    @Test
    fun `the module binds the sources backup over the stores the sources layer owns`() {
        val installed = MemoryInstalled()
        val needs =
            module {
                single<SavedRepoRepository> { MemoryRepos() }
                single<InstalledSourceRepository> { installed }
                single<SourceCatalogRepository> { ScriptedCatalog() }
                single<SourceInstaller> { RecordingInstaller(installed) }
                single<ErrorLog> { NoErrorLog }
            }
        val app = koinApplication { modules(needs, sourcesBackupModule) }

        assertIs<DefaultSourcesBackup>(app.koin.get<SourcesBackup>())
        assertSame(app.koin.get<SourcesBackup>(), app.koin.get<SourcesBackup>())
        app.close()
    }
}
