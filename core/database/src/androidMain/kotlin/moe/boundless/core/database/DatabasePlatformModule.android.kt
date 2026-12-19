package moe.boundless.core.database

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

public actual val databasePlatformModule: Module =
    module {
        single<SqlDriver> { createAndroidDriver(androidContext(), DATABASE_FILE) }
    }

/** The driver of the app database: the schema as SQLDelight creates it, and the settings of [DatabaseConfig] on top. */
internal fun createAndroidDriver(
    context: Context,
    name: String?,
    logSettings: Boolean = context.isDebuggable(),
): SqlDriver =
    AndroidSqliteDriver(
        schema = BoundlessDatabase.Schema,
        context = context,
        name = name,
        callback = ConfiguredCallback(logSettings),
    )

private fun Context.isDebuggable(): Boolean = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/**
 * The schema callback of SQLDelight plus the three settings. The framework opens the database once and gives every connection
 * of its pool the foreign key setting from the configuration this sets, and only the primary connection writes, so the one
 * `synchronous` pragma on it covers every write.
 */
private class ConfiguredCallback(
    private val logSettings: Boolean,
) : AndroidSqliteDriver.Callback(BoundlessDatabase.Schema) {
    private val report: (String) -> Unit = { message -> Log.w(TAG, message) }

    override fun onConfigure(db: SupportSQLiteDatabase) {
        // Turning WAL on makes the framework reset the sync mode of the connection, so synchronous is set after it.
        applySetting("write ahead logging", report) { check(db.enableWriteAheadLogging()) { "the database refused it" } }
        applySetting("foreign keys", report) { db.setForeignKeyConstraintsEnabled(DatabaseConfig.FOREIGN_KEYS) }
        applySetting("synchronous", report) { db.execSQL(DatabaseConfig.SYNCHRONOUS_STATEMENT) }
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        if (logSettings) applySetting("the settings log", report) { logReadBack(db) }
    }

    // A transaction pins the reads to the primary connection, the one that writes: a bare query may use a pooled reader.
    private fun logReadBack(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            val settings =
                readDatabaseSettings { sql ->
                    db.query(sql).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                }
            Log.i(TAG, settings.describe())
            if (!settings.isAsConfigured) Log.w(TAG, "Expected ${DatabaseConfig.expected.describe()}")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private companion object {
        const val TAG = "BoundlessDatabase"
    }
}
