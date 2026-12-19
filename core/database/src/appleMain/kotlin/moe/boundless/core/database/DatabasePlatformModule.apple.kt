package moe.boundless.core.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.JournalMode
import co.touchlab.sqliter.SynchronousFlag
import moe.boundless.core.database.sql.BoundlessDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSLog
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

public actual val databasePlatformModule: Module =
    module {
        single<SqlDriver> { createNativeDriver(DATABASE_FILE) }
    }

/**
 * The driver of the app database, with the settings of [DatabaseConfig]. SQLiter applies the configuration to every
 * connection its pool opens, the reader connections included. [basePath] is the folder of the file: null is the driver's own
 * folder, which the app uses; a test passes a temporary one.
 */
@OptIn(ExperimentalNativeApi::class)
internal fun createNativeDriver(
    name: String,
    basePath: String? = null,
    logSettings: Boolean = Platform.isDebugBinary,
): SqlDriver {
    val driver =
        NativeSqliteDriver(
            schema = BoundlessDatabase.Schema,
            name = name,
            onConfiguration = { it.withSettings(basePath) },
        )
    if (logSettings) logReadBack(driver)
    return driver
}

// SQLiter has enums where DatabaseConfig has text; the Apple test reads the settings back, so the two cannot disagree unseen.
private fun DatabaseConfiguration.withSettings(basePath: String?): DatabaseConfiguration =
    copy(
        journalMode = JournalMode.WAL,
        extendedConfig =
            extendedConfig.copy(
                foreignKeyConstraints = DatabaseConfig.FOREIGN_KEYS,
                synchronousFlag = SynchronousFlag.NORMAL,
                basePath = basePath ?: extendedConfig.basePath,
            ),
    )

// Debug builds only: this opens the database now, on the thread that built the driver.
private fun logReadBack(driver: SqlDriver) {
    applySetting("the settings log", ::log) {
        val settings = driver.readSettings()
        log("BoundlessDatabase ${settings.describe()}")
        if (!settings.isAsConfigured) log("BoundlessDatabase expected ${DatabaseConfig.expected.describe()}")
    }
}

// The message is the format itself, with its percent signs doubled: Kotlin strings passed as NSLog arguments crash Kotlin/Native.
private fun log(message: String) {
    NSLog(message.replace("%", "%%"))
}
