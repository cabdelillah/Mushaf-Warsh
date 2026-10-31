package com.mushaf.shared.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.mushaf.shared.userdb.UserDb
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BookmarkRepositoryTest {
    // In memory, so tests leave no files behind in Application Support.
    private val driver = NativeSqliteDriver(UserDb.Schema, "bookmark-test", onConfiguration = { it.copy(inMemory = true) })
    private val repo = BookmarkRepository(driver)

    @AfterTest
    fun close() = driver.close()

    @Test
    fun toggleSavesThenRemoves() {
        assertTrue(repo.toggle(page = 3, surah = 2, ayah = 6))
        assertTrue(repo.contains(3, 2, 6))
        assertFalse(repo.toggle(page = 3, surah = 2, ayah = 6))
        assertFalse(repo.contains(3, 2, 6))
    }

    @Test
    fun pageAndAyahBookmarksAreDistinctAndNewestFirst() {
        repo.add(page = 3, surah = 0, ayah = 0)   // whole page
        repo.add(page = 3, surah = 2, ayah = 6)   // an āyah on that page
        repo.add(page = 3, surah = 2, ayah = 6)   // duplicate is ignored

        val all = repo.all()
        assertEquals(2, all.size)
        assertEquals(6, all[0].ayah)               // newest first
        assertTrue(all[1].isPage)
    }
}
