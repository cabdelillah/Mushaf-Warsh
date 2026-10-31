package com.mushaf.shared.data

import com.mushaf.shared.db.QuranDb
import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Bayt
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.domain.MATN_TITLES
import com.mushaf.shared.domain.Matn
import com.mushaf.shared.domain.Narration
import com.mushaf.shared.domain.Surah

/**
 * SQLDelight-backed [QuranRepository]. On first use it seeds the DB from the bundled Warsh files
 * when present ([seedAyat] / [seedSurahs] / [seedMutun] / [seedGlyphs]), otherwise from [QuranSeed].
 */
class SqlDelightQuranRepository(
    driverFactory: DatabaseDriverFactory,
    private val seedAyat: String? = null,
    private val seedSurahs: String? = null,
    private val seedMutun: String? = null,
    private val seedGlyphs: String? = null,
) : QuranRepository {

    private val db = QuranDb(driverFactory.createDriver())
    private val queries get() = db.quranQueries

    init {
        seedIfEmpty()
    }

    private fun seedIfEmpty() {
        if (queries.countAyahs().executeAsOne() == 0L) {
            val ayahs = seedAyat?.let { TanzilParser.parse(it) }?.takeIf { it.isNotEmpty() }
                ?: QuranSeed.ayahs
            val surahs = seedSurahs?.let { SurahParser.parse(it) }?.takeIf { it.isNotEmpty() }
                ?: QuranSeed.surahs
            db.transaction {
                surahs.forEach { s ->
                    queries.insertSurah(s.number.toLong(), s.nameArabic, s.nameTransliteration, s.ayahCount.toLong())
                }
                ayahs.forEach { a ->
                    queries.insertAyah(a.surah.toLong(), a.number.toLong(), a.text, a.narration.name, a.page.toLong())
                }
            }
        }

        if (queries.countMatn().executeAsOne() == 0L) {
            seedMutun?.let { MutunParser.parse(it) }?.takeIf { it.isNotEmpty() }?.let { abyat ->
                db.transaction {
                    abyat.forEach { b -> queries.insertBayt(b.category.toLong(), b.number.toLong(), b.first, b.second) }
                }
            }
        }

        if (queries.countGlyphs().executeAsOne() == 0L) {
            seedGlyphs?.let { GlyphParser.parse(it) }?.takeIf { it.isNotEmpty() }?.let { boxes ->
                db.transaction {
                    boxes.forEach { g ->
                        queries.insertGlyph(
                            g.page.toLong(), g.surah.toLong(), g.ayah.toLong(),
                            g.minX.toLong(), g.maxX.toLong(), g.minY.toLong(), g.maxY.toLong(),
                        )
                    }
                }
            }
        }
    }

    private fun mapAyah(surah: Long, number: Long, text: String, narration: String, page: Long) =
        Ayah(surah.toInt(), number.toInt(), text, Narration.valueOf(narration), page.toInt())

    override fun surahs(): List<Surah> =
        queries.allSurahs { number, nameArabic, nameTranslit, ayahCount ->
            Surah(number.toInt(), nameArabic, nameTranslit, ayahCount.toInt())
        }.executeAsList()

    override fun ayahs(surah: Int): List<Ayah> =
        queries.ayahsBySurah(surah.toLong(), Narration.WARSH.name, ::mapAyah).executeAsList()

    override fun ayahsByPage(page: Int): List<Ayah> =
        queries.ayahsByPage(Narration.WARSH.name, page.toLong(), ::mapAyah).executeAsList()

    override fun pageCount(): Int = queries.pageCount().executeAsOne().toInt()

    override fun pageForSurah(surah: Int): Int =
        queries.firstPageOfSurah(surah.toLong(), Narration.WARSH.name).executeAsOne().toInt()

    override fun mutun(): List<Matn> =
        queries.mutunCategories { category, count ->
            Matn(category.toInt(), MATN_TITLES[category.toInt()] ?: "متن ${category.toInt()}", count.toInt())
        }.executeAsList()

    override fun abyat(category: Int): List<Bayt> =
        queries.abyatByCategory(category.toLong()) { cat, bayt, first, second ->
            Bayt(cat.toInt(), bayt.toInt(), first, second)
        }.executeAsList()

    override fun glyphsForPage(page: Int): List<GlyphBox> =
        queries.glyphsByPage(page.toLong()) { pg, surah, ayah, minX, maxX, minY, maxY ->
            GlyphBox(pg.toInt(), surah.toInt(), ayah.toInt(), minX.toInt(), maxX.toInt(), minY.toInt(), maxY.toInt())
        }.executeAsList()
}
