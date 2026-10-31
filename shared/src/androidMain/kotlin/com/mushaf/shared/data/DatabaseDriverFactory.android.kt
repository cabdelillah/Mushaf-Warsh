package com.mushaf.shared.data

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.mushaf.shared.db.QuranDb
import com.mushaf.shared.userdb.UserDb

actual class DatabaseDriverFactory(private val context: Context) {
    actual fun createDriver(): SqlDriver =
        AndroidSqliteDriver(QuranDb.Schema, context, DATABASE_NAME)

    actual fun createUserDriver(): SqlDriver =
        AndroidSqliteDriver(UserDb.Schema, context, USER_DATABASE_NAME)
}
