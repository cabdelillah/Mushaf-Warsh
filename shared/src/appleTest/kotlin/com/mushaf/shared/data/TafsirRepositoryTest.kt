package com.mushaf.shared.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.mushaf.shared.domain.TafsirPassage
import com.mushaf.shared.userdb.UserDb
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TafsirRepositoryTest {
    private val driver = NativeSqliteDriver(UserDb.Schema, "tafsir-test", onConfiguration = { it.copy(inMemory = true) })
    private val repo = TafsirRepository(driver)

    @AfterTest
    fun close() = driver.close()

    @Test
    fun importsLooksUpByHafsRangeAndRemoves() {
        repo.import("t", listOf(TafsirJson.Entry(1, 6, "ستة"), TafsirJson.Entry(1, 7, "سبعة"), TafsirJson.Entry(2, 1, "الم")))
        assertEquals(setOf("t"), repo.installed())
        // Warsh 1:6 is Ḥafṣ 1:7; a Warsh āyah over Ḥafṣ 6–7 gets both, in order.
        assertEquals(listOf(TafsirPassage(7, "سبعة")), repo.passages("t", 1, 7, 7))
        assertEquals(listOf(6, 7), repo.passages("t", 1, 6, 7).map { it.hafsAyah })
        repo.remove("t")
        assertTrue(repo.installed().isEmpty())
    }

    @Test
    fun reimportReplaces() {
        repo.import("t", listOf(TafsirJson.Entry(1, 1, "قديم")))
        repo.import("t", listOf(TafsirJson.Entry(1, 2, "جديد")))
        assertEquals(emptyList(), repo.passages("t", 1, 1, 1))
        assertEquals("جديد", repo.passages("t", 1, 2, 2).single().text)
    }
}
