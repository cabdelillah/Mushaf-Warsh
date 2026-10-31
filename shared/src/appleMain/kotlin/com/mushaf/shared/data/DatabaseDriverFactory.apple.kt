package com.mushaf.shared.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.mushaf.shared.db.QuranDb
import com.mushaf.shared.userdb.UserDb

actual class DatabaseDriverFactory {
    actual fun createDriver(): SqlDriver =
        NativeSqliteDriver(QuranDb.Schema, DATABASE_NAME)

    actual fun createUserDriver(): SqlDriver =
        NativeSqliteDriver(UserDb.Schema, USER_DATABASE_NAME)
}
