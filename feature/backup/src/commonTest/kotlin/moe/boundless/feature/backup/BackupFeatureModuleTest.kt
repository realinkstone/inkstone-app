package moe.boundless.feature.backup

import moe.boundless.data.backup.backupDataModule
import okio.Path.Companion.toPath
import org.koin.core.context.startKoin
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals

class BackupFeatureModuleTest {
    @Test
    fun `graph of the existing backup modules resolves`() {
        val fake = BackupDirectories(cache = "/cache".toPath(), snapshots = "/snapshots".toPath())
        val koin =
            startKoin { modules(backupDataModule, backupFeatureModule, module { single { fake } }) }.koin
        try {
            assertEquals(fake, koin.get<BackupDirectories>())
        } finally {
            koin.close()
        }
    }
}
