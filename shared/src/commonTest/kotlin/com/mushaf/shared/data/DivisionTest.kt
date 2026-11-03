package com.mushaf.shared.data

import com.mushaf.shared.domain.Division
import com.mushaf.shared.domain.DivisionNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DivisionTest {
    // The opening eighths of the muṣḥaf, and one that begins mid-āyah (2:84, at its ۞).
    private val index = DivisionIndex(
        DivisionIndex.parse(
            """
            0	1	1	0	1
            1	2	16	0	3
            2	2	25	0	4
            8	2	75	0	11
            10	2	84	150	13
            16	2	141	0	22
            """.trimIndent(),
        ),
    )

    @Test
    fun numbersGiveJuzHizbAndPlace() {
        val d = Division(number = 21, surah = 2, ayah = 177, offset = 0, page = 27)
        assertEquals(2, d.juz)
        assertEquals(3, d.hizb)
        assertEquals(6, d.eighth)
        assertEquals(3, d.quarter)
        assertEquals("الحزب 3 · خمسة أثمان", DivisionNames.place(d))
        assertEquals("الحزب 1", DivisionNames.place(Division(0, 1, 1, 0, 1)))
        assertTrue(Division(16, 2, 141, 0, 22).let { it.startsHizb && it.juz == 2 })
    }

    @Test
    fun anAyahIsInTheEighthItBeginsIn() {
        assertEquals(0, index.at(1, 7)?.number)
        assertEquals(1, index.at(2, 16)?.number)            // an eighth's first āyah
        assertEquals(1, index.at(2, 24)?.number)
        assertEquals(8, index.at(2, 84)?.number)            // the eighth starts inside it: still the one before
        assertEquals(10, index.at(2, 85)?.number)
        assertEquals(16, index.at(114, 6)?.number)          // past the last listed start
        assertNull(DivisionIndex(emptyList()).at(1, 1))
    }

    @Test
    fun eighthNamesFollowTheMaghribiCount() {
        assertEquals(
            listOf("الحزب", "الثمن", "الربع", "ثلاثة أثمان", "النصف", "خمسة أثمان", "ثلاثة أرباع", "سبعة أثمان"),
            (1..8).map(DivisionNames::eighth),
        )
    }

    @Test
    fun openingsStartWhereTheEighthDoes() {
        val texts = mapOf(
            (2 to 16) to "۞ مَثَلُهُمْ كَمَثَلِ اِ۬لذِے اِ۪سْتَوْقَدَ نَاراٗ",
            (2 to 84) to "ثُمَّ أَنتُمْ هَٰٓؤُلَآءِ ۞ وَإِنْ يَّاتُوكُمُۥٓ أُسَٰر۪يٰ",
        )
        val idx = DivisionIndex(listOf(Division(1, 2, 16, 0, 3), Division(10, 2, 84, texts[2 to 84]!!.indexOf('۞'), 13)))
        val openings = idx.openings(3) { s, a -> texts[s to a] }
        assertEquals("مَثَلُهُمْ كَمَثَلِ اِ۬لذِے", openings[0])
        assertEquals("وَإِنْ يَّاتُوكُمُۥٓ أُسَٰر۪يٰ", openings[1])     // mid-āyah: from the mark
    }
}
