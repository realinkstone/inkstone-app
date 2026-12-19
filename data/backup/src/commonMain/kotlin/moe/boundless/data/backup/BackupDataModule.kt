package moe.boundless.data.backup

import moe.boundless.data.backup.importers.mihonImporterModule
import moe.boundless.data.backup.importers.foreignLibraryImporterModule
import moe.boundless.data.backup.importers.paperbackImporterModule
import moe.boundless.data.backup.importers.rnImporterModule
import moe.boundless.data.backup.open.openModule
import org.koin.core.module.Module
import org.koin.dsl.module

/** Wires the backup data layer: the importers and the file opening. Listed by the composition roots. */
public val backupDataModule: Module =
    module {
        includes(mihonImporterModule, paperbackImporterModule, foreignLibraryImporterModule, rnImporterModule, openModule)
    }
