package com.mushaf.shared.data

import app.cash.sqldelight.db.SqlDriver
import com.mushaf.shared.domain.Bookmark
import com.mushaf.shared.userdb.UserDb

/** Bookmarks, stored in the user database (separate from the reseedable Qur'an content). */
class BookmarkRepository internal constructor(driver: SqlDriver) {

    constructor(driverFactory: DatabaseDriverFactory) : this(driverFactory.createUserDriver())

    private val queries = UserDb(driver).bookmarkQueries

    /** Newest first. */
    fun all(): List<Bookmark> =
        queries.allBookmarks { id, page, surah, ayah ->
            Bookmark(id, page.toInt(), surah.toInt(), ayah.toInt())
        }.executeAsList()

    fun contains(page: Int, surah: Int, ayah: Int): Boolean =
        queries.countBookmark(page.toLong(), surah.toLong(), ayah.toLong()).executeAsOne() > 0

    fun add(page: Int, surah: Int, ayah: Int) {
        queries.insertBookmark(page.toLong(), surah.toLong(), ayah.toLong())
    }

    fun remove(page: Int, surah: Int, ayah: Int) {
        queries.deleteBookmark(page.toLong(), surah.toLong(), ayah.toLong())
    }

    /** Adds the bookmark if absent, removes it if present; returns whether it is now saved. */
    fun toggle(page: Int, surah: Int, ayah: Int): Boolean =
        if (contains(page, surah, ayah)) {
            remove(page, surah, ayah)
            false
        } else {
            add(page, surah, ayah)
            true
        }
}
