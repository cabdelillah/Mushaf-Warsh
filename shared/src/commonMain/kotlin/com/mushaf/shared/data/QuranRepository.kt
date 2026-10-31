package com.mushaf.shared.data

import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Bayt
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.domain.MATN_TITLES
import com.mushaf.shared.domain.Matn
import com.mushaf.shared.domain.Surah

/**
 * Reads Qur'an text and the tajwīd/qirāʾāt mutūn. The production implementation is
 * [SqlDelightQuranRepository]; [SampleQuranRepository] is an in-memory stand-in.
 */
interface QuranRepository {
    fun surahs(): List<Surah>
    fun ayahs(surah: Int): List<Ayah>
    fun ayahsByPage(page: Int): List<Ayah>
    fun pageCount(): Int
    fun pageForSurah(surah: Int): Int
    fun mutun(): List<Matn>
    fun abyat(category: Int): List<Bayt>
    fun glyphsForPage(page: Int): List<GlyphBox>
}

/** In-memory repository over [QuranSeed]; handy for tests and previews. */
class SampleQuranRepository : QuranRepository {
    override fun surahs(): List<Surah> = QuranSeed.surahs
    override fun ayahs(surah: Int): List<Ayah> = QuranSeed.ayahs.filter { it.surah == surah }
    override fun ayahsByPage(page: Int): List<Ayah> = QuranSeed.ayahs.filter { it.page == page }
    override fun pageCount(): Int = QuranSeed.ayahs.maxOfOrNull { it.page } ?: 0
    override fun pageForSurah(surah: Int): Int =
        QuranSeed.ayahs.filter { it.surah == surah }.minOfOrNull { it.page }?.coerceAtLeast(1) ?: 1
    override fun mutun(): List<Matn> = emptyList()
    override fun abyat(category: Int): List<Bayt> = emptyList()
    override fun glyphsForPage(page: Int): List<GlyphBox> = emptyList()
}
