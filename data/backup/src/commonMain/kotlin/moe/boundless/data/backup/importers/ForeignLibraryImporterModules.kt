package moe.boundless.data.backup.importers

import moe.boundless.data.backup.importers.mangayomi.MangayomiImporter
import moe.boundless.data.backup.importers.sumizuri.SumizuriImporter
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

// Sumizuri and Mangayomi backups, each bound as a ForeignImporter so the opener finds them next to Mihon and Paperback.
internal val foreignLibraryImporterModule: Module =
    module {
        single { SumizuriImporter() } bind ForeignImporter::class
        single { MangayomiImporter() } bind ForeignImporter::class
    }
