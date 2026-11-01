package com.mushaf.android.data

import com.mushaf.shared.data.DivisionIndex
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The real eighths (dev-only, not in the repo: skipped without them) against known landmarks. */
class DivisionsRealDataTest {
    @Test
    fun landmarks() {
        val file = File("src/main/assets/divisions.tsv").takeIf { it.exists() } ?: return
        val index = DivisionIndex(DivisionIndex.parse(file.readText()))
        assertEquals(480, index.all.size)
        val hizbStarts = index.all.filter { it.startsHizb }.associate { it.hizb to "${it.surah}:${it.ayah}" }
        assertEquals("1:1", hizbStarts[1])
        assertEquals("15:1", hizbStarts[27])      // checked against the page headers
        assertEquals("16:51", hizbStarts[28])
        assertEquals("67:1", hizbStarts[57])      // al-Mulk
        assertEquals("78:1", hizbStarts[59])      // ʿAmma
        assertEquals("87:1", hizbStarts[60])      // al-Aʿlā
        assertEquals("17:1", hizbStarts[29])
        assertEquals("17:99", hizbStarts[30])
        assertEquals(30, index.at(114, 6)?.juz)
        assertEquals(16, index.all.count { it.juz == 30 })   // two aḥzāb of eight
    }
}
