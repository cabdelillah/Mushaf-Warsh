package com.mushaf.shared.data

import com.mushaf.shared.domain.Narration
import kotlin.test.Test
import kotlin.test.assertEquals

class TanzilParserTest {

    @Test
    fun parsesVerseLinesAndSkipsCommentsAndBlanks() {
        val input = """
            # Tanzil Quran Text (Warsh)
            1|1|بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ

            1|2|ٱلۡحَمۡدُ لِلَّهِ رَبِّ ٱلۡعَٰلَمِينَ
            # footer note
        """.trimIndent()

        val ayahs = TanzilParser.parse(input)

        assertEquals(2, ayahs.size)
        assertEquals(1, ayahs[0].surah)
        assertEquals(1, ayahs[0].number)
        assertEquals(Narration.WARSH, ayahs[0].narration)
        assertEquals(2, ayahs[1].number)
    }

    @Test
    fun ignoresMalformedLines() {
        val input = "1|1|text\ngarbage line\n2|x|bad-number\n2|5|ok"
        val ayahs = TanzilParser.parse(input)
        assertEquals(2, ayahs.size)
        assertEquals(5, ayahs[1].number)
    }
}
