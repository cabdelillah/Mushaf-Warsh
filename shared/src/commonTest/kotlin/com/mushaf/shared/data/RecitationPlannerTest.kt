package com.mushaf.shared.data

import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Bayt
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.domain.Matn
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.Surah
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecitationPlannerTest {

    /** Sūrah 1: 3 āyāt on page 1. Sūrah 2: 4 āyāt, two on page 1 and two on page 2. */
    private class FakeRepository : QuranRepository {
        private val data = listOf(
            Ayah(1, 1, "a", page = 1), Ayah(1, 2, "b", page = 1), Ayah(1, 3, "c", page = 1),
            Ayah(2, 1, "d", page = 1), Ayah(2, 2, "e", page = 1),
            Ayah(2, 3, "f", page = 2), Ayah(2, 4, "g", page = 2),
        )
        override fun surahs(): List<Surah> = emptyList()
        override fun ayahs(surah: Int) = data.filter { it.surah == surah }
        override fun ayahsByPage(page: Int) = data.filter { it.page == page }
        override fun pageCount() = 2
        override fun pageForSurah(surah: Int) = data.first { it.surah == surah }.page
        override fun mutun(): List<Matn> = emptyList()
        override fun abyat(category: Int): List<Bayt> = emptyList()
        override fun glyphsForPage(page: Int): List<GlyphBox> = emptyList()
    }

    private val planner = RecitationPlanner(FakeRepository())
    private val reciter = Reciters.all.first()

    private fun keys(items: List<com.mushaf.shared.domain.RecitationItem>) = items.map { "${it.surah}:${it.ayah}" }

    @Test
    fun surahScopeRunsToTheEndOfTheSurah() {
        assertEquals(listOf("2:2", "2:3", "2:4"), keys(planner.playlist(2, 2, PlayScope.SURAH, reciter)))
    }

    @Test
    fun pageScopeStopsAtTheEndOfThePage() {
        assertEquals(listOf("1:3", "2:1", "2:2"), keys(planner.playlist(1, 3, PlayScope.PAGE, reciter)))
    }

    @Test
    fun continuousScopeCrossesIntoTheNextSurah() {
        assertEquals(listOf("1:3", "2:1", "2:2", "2:3", "2:4"),
            keys(planner.playlist(1, 3, PlayScope.CONTINUOUS, reciter)))
    }

    @Test
    fun repeatEachRepeatsEveryAyahInPlace() {
        assertEquals(listOf("2:3", "2:3", "2:4", "2:4"),
            keys(planner.playlist(2, 3, PlayScope.SURAH, reciter, repeatEach = 2)))
    }

    @Test
    fun roundsReplayTheWholePassage() {
        assertEquals(listOf("2:3", "2:3", "2:4", "2:4", "2:3", "2:3", "2:4", "2:4"),
            keys(planner.playlist(2, 3, PlayScope.SURAH, reciter, repeatEach = 2, rounds = 2)))
    }

    @Test
    fun timedRecitersStreamTheSurahFileAndKnowTheirTimingFeed() {
        val qazabri = Reciters.byId("qazabri-warsh")
        assertTrue(qazabri.isTimed)
        assertTrue(qazabri.url(2, 6).endsWith("/omar-kazabri/r1/002.mp3"), qazabri.url(2, 6))
        assertEquals("https://www.mp3quran.net/api/v3/ayat_timing?surah=2&read=80", qazabri.timingUrl(2))
    }

    @Test
    fun itemsCarryTheirPageAndAPaddedUrl() {
        val item = planner.playlist(2, 3, PlayScope.SURAH, reciter).first()
        assertEquals(2, item.page)
        assertTrue(item.url.endsWith("/002003.mp3"), item.url)
    }

    @Test
    fun positionFindsTheSameRecitationUnderNewCounts() {
        // On 1:2, second time through, first pass — now each āyah 3 times, the passage twice.
        val list = planner.playlist(1, 1, PlayScope.SURAH, reciter, repeatEach = 3, rounds = 2)
        val at = planner.position(list, 1, 2, repeat = 2, round = 1, repeatEach = 3, rounds = 2)
        assertEquals(4, at)                                        // 1:1 ×3, then 1:2's second
        assertEquals(listOf("1:2", "1:3", "1:3", "1:3", "1:1"), keys(list.drop(at + 1)).take(5))
    }

    @Test
    fun positionHoldsToLowerCounts() {
        // Was on the 4th repeat in pass 3; now only 2 repeats and 2 passes.
        val list = planner.playlist(1, 1, PlayScope.SURAH, reciter, repeatEach = 2, rounds = 2)
        val at = planner.position(list, 1, 3, repeat = 4, round = 3, repeatEach = 2, rounds = 2)
        assertEquals(list.size - 1, at)                            // the very last item: nothing re-plays
    }

    @Test
    fun positionIsMinusOneOutsideThePassage() {
        val list = planner.playlist(2, 3, PlayScope.PAGE, reciter)
        assertEquals(-1, planner.position(list, 1, 1, repeat = 1, round = 1, repeatEach = 1, rounds = 1))
    }
}
