package moe.boundless.data.backup.importers

import moe.boundless.data.backup.importers.rn.RnImporter
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

// Bound as its own class and also as a ForeignImporter, so the opener's getAll finds every importer and none overrides another.
internal val rnImporterModule: Module =
    module {
        single { RnImporter() } bind ForeignImporter::class
    }
