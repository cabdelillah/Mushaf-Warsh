package com.mushaf.shared.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.mushaf.shared.db.QuranDb
import com.mushaf.shared.userdb.UserDb
import java.io.File
import java.util.Properties

/** The databases as files in [dir] (the app's data folder), made on first use. */
actual class DatabaseDriverFactory(private val dir: File) {
    actual fun createDriver(): SqlDriver = driver(DATABASE_NAME, QuranDb.Schema)

    actual fun createUserDriver(): SqlDriver = driver(USER_DATABASE_NAME, UserDb.Schema)

    private fun driver(name: String, schema: app.cash.sqldelight.db.SqlSchema<app.cash.sqldelight.db.QueryResult.Value<Unit>>): SqlDriver {
        dir.mkdirs()
        return JdbcSqliteDriver("jdbc:sqlite:${File(dir, name).absolutePath}", Properties(), schema)
    }
}
