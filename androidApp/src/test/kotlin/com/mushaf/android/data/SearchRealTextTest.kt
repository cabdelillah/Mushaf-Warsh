package com.mushaf.android.data

import com.mushaf.shared.data.ArabicText
import com.mushaf.shared.data.TanzilParser
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Search folding against the real Warsh text (dev-only, not in the repo: skipped without it).
 * Typical queries, typed without vowels, must find the āyāt they should.
 */
class SearchRealTextTest {
    @Test
    fun typicalQueriesFindTheirAyat() {
        val file = File("src/main/assets/quran-warsh.txt").takeIf { it.exists() } ?: return
        // As the database matches: either folding of the āyah may contain the query.
        val parsed = TanzilParser.parse(file.readText())
        val ayahs = parsed.map { Triple("${it.surah}:${it.number}", ArabicText.plain(it.text), ArabicText.bare(it.text)) }
        val skeletons = parsed.map { "${it.surah}:${it.number}" to ArabicText.skeleton(it.text) }
        fun find(q: String): List<String> {
            val p = ArabicText.bare(q)
            val exact = ayahs.filter { p in it.second || p in it.third }.map { it.first }
            if (exact.isNotEmpty()) return exact
            val s = ArabicText.skeleton(q)
            return skeletons.filter { s in it.second }.map { it.first }
        }

        val cases = mapOf(
            "الحمد لله رب العالمين" to "1:1",
            "الصراط المستقيم" to "1:5",
            "إياك نعبد" to "1:4",
            "قل هو الله أحد" to "112:1",
            "الله لا إله إلا هو الحي القيوم" to "2:253",     // Āyat al-Kursī (Ḥafṣ 255)
            "الرحمن الرحيم" to "1:2",
            "ذلك الكتاب لا ريب فيه" to "2:1",
            "والسابقون السابقون" to "56:12",
        )
        for ((q, expected) in cases) {
            val hits = find(q)
            println("«$q» → ${hits.size} hits, first ${hits.take(4)}")
            assertTrue(expected in hits, "«$q» should find $expected; got ${hits.take(8)}")
        }
    }
}
