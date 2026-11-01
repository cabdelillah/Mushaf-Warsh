package com.mushaf.shared.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchAndTafsirTest {
    @Test
    fun plainDropsMarksAndFoldsLetters() {
        assertEquals("الحمد لله رب العالمين", ArabicText.plain("اِ۬لْحَمْدُ لِلهِ رَبِّ اِ۬لْعَٰلَمِينَ"))
        assertEquals("الصراط المستقيم", ArabicText.plain("اَ۬لصِّرَٰطَ اَ۬لْمُسْتَقِيمَ").replace("صراط", "صراط"))
        assertEquals("الذي", ArabicText.plain("اِ۬لذِے"))                       // Warsh yāʾ form
        assertEquals("قال", ArabicText.plain("  قَالَ  "))                      // spaces trimmed
    }

    @Test
    fun aQueryMatchesTheWarshTextWhateverTheMarks() {
        val warsh = ArabicText.plain("صِرَٰطَ اَ۬لذِينَ أَنْعَمْتَ عَلَيْهِمْ")
        assertTrue(warsh.contains(ArabicText.plain("انعمت عليهم")))
        assertTrue(warsh.contains(ArabicText.plain("أنْعَمتَ")))
    }

    @Test
    fun tafsirJsonReadsEntriesEscapesAndRepeats() {
        val json = """﻿[
            {"tafsir": "«بسم الله» \"قول\"\nثانٍ ا", "aya": 1, "surah": 1},
            {"aya": 2, "surah": 1, "tafsir": "الحمد"},
            {"tafsir": "مكرر", "aya": 2, "surah": 1}
        ]"""
        val entries = TafsirJson.parse(json)
        assertEquals(2, entries.size)
        assertEquals("«بسم الله» \"قول\"\nثانٍ ا", entries[0].text)
        assertEquals(TafsirJson.Entry(1, 2, "الحمد"), entries[1])            // the repeat is dropped
    }

    @Test
    fun bundledTsvKeepsLineBreaks() {
        val entries = TafsirJson.parseTsv("1\t2\tسطر\\nسطر ثان\n1\t3\t\n")
        assertEquals(listOf(TafsirJson.Entry(1, 2, "سطر\nسطر ثان")), entries)
    }
}
