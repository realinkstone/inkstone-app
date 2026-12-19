package moe.boundless.core.database

import moe.boundless.core.database.sql.BoundlessDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

/** Supplies the platform's SQLite driver: a file on Android and Apple, an in-memory database on the JVM. */
public expect val databasePlatformModule: Module

public val databaseModule: Module =
    module {
        includes(databasePlatformModule)
        single { BoundlessDatabase(get()) }
        // The driver is asked for when the state is first read, so a driver that cannot be made is an answer and not a crash.
        single { DatabaseHealth { get() } }
    }
