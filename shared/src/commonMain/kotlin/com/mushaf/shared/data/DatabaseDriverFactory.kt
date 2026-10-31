package com.mushaf.shared.data

import app.cash.sqldelight.db.SqlDriver

/** Bump the suffix whenever the bundled seed changes, to force a fresh dev DB. */
internal const val DATABASE_NAME = "mushaf_v4.db"

/** The reader's own data (bookmarks). Never renamed: reseeding content must not wipe it. */
internal const val USER_DATABASE_NAME = "mushaf_user.db"

/** Creates the platform SQLite drivers. Android needs a Context; Apple does not. */
expect class DatabaseDriverFactory {
    /** Qur'an content (reseedable). */
    fun createDriver(): SqlDriver

    /** User data (bookmarks), kept in its own file. */
    fun createUserDriver(): SqlDriver
}
