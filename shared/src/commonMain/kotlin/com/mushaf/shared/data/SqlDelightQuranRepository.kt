package com.mushaf.shared.data

import com.mushaf.shared.db.QuranDb
import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Bayt
import com.mushaf.shared.domain.Division
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.domain.MATN_TITLES
import com.mushaf.shared.domain.Matn
import com.mushaf.shared.domain.Narration
import com.mushaf.shared.domain.Surah

/**
 * SQLDelight-backed [QuranRepository], filled from the bundled files ([seeds]) as needed.
 */
class SqlDelightQuranRepository(
    driverFactory: DatabaseDriverFactory,
    private val seeds: SeedFiles? = null,
) : QuranRepository {

    private val db = QuranDb(driverFactory.createDriver())
    private val queries get() = db.quranQueries

    init {
        seedIfEmpty()
    }

    private fun seedIfEmpty() {
        // Each table is filled from its bundled file only when it's empty — or, for the text, short of
        // the whole muṣḥaf (a first launch cut off, or an older build's sample) — so a launch reads
        // nothing it doesn't need, and a half-filled database mends itself.
        val ayahCount = queries.countAyahs().executeAsOne()
        val ayahs = if (ayahCount < WARSH_AYAHS) seeds?.read(SeedFiles.AYAT)?.let { TanzilParser.parse(it) }.orEmpty() else emptyList()
        val surahs = if (ayahs.isNotEmpty()) seeds?.read(SeedFiles.SURAHS)?.let { SurahParser.parse(it) }.orEmpty() else emptyList()
        if (ayahs.isNotEmpty() && surahs.isNotEmpty()) {
            db.transaction {
                queries.clearAyahs()
                queries.clearSurahs()
                surahs.forEach { s ->
                    queries.insertSurah(s.number.toLong(), s.nameArabic, s.nameTransliteration, s.ayahCount.toLong())
                }
                ayahs.forEach { a ->
                    queries.insertAyah(
                        a.surah.toLong(), a.number.toLong(), a.text, a.narration.name, a.page.toLong(),
                        ArabicText.plain(a.text), ArabicText.bare(a.text), ArabicText.skeleton(a.text),
                    )
                }
            }
        }

        if (queries.countMatn().executeAsOne() == 0L) {
            seeds?.read(SeedFiles.MUTUN)?.let { MutunParser.parse(it) }?.takeIf { it.isNotEmpty() }?.let { abyat ->
                db.transaction {
                    abyat.forEach { b -> queries.insertBayt(b.category.toLong(), b.number.toLong(), b.first, b.second) }
                }
            }
        }

        if (queries.countDivisions().executeAsOne() == 0L) {
            seeds?.read(SeedFiles.DIVISIONS)?.let { DivisionIndex.parse(it) }?.takeIf { it.isNotEmpty() }?.let { divisions ->
                db.transaction {
                    divisions.forEach { d ->
                        queries.insertDivision(d.number.toLong(), d.surah.toLong(), d.ayah.toLong(), d.offset.toLong(), d.page.toLong())
                    }
                }
            }
        }

        if (queries.countHafsMap().executeAsOne() == 0L) {
            seeds?.read(SeedFiles.HAFS_MAP)?.let { tsv ->
                db.transaction {
                    tsv.lineSequence().forEach { line ->
                        val f = line.split('\t').mapNotNull { it.trim().toLongOrNull() }
                        if (f.size == 4) queries.insertHafsMap(f[0], f[1], f[2], f[3])
                    }
                }
            }
        }

        if (queries.countGlyphs().executeAsOne() == 0L) {
            seeds?.read(SeedFiles.GLYPHS)?.let { GlyphParser.parse(it) }?.takeIf { it.isNotEmpty() }?.let { boxes ->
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

    /** Whether every table is filled: the whole Warsh text, its pages' glyphs, the eighths and the Ḥafṣ map. */
    fun isComplete(): Boolean =
        queries.countAyahs().executeAsOne() >= WARSH_AYAHS && queries.countGlyphs().executeAsOne() > 0 &&
            queries.countDivisions().executeAsOne() > 0 && queries.countHafsMap().executeAsOne() > 0

    /**
     * Āyāt whose text contains [query] (compared as [ArabicText.plain]), in muṣḥaf order — at most
     * [limit] — and how many there are in all.
     */
    fun search(query: String, limit: Int): Pair<List<Ayah>, Int> {
        val q = ArabicText.bare(query)                 // a query has no dagger alifs to fold
        if (q.isEmpty()) return emptyList<Ayah>() to 0
        val narration = Narration.WARSH.name
        val total = queries.countSearch(narration, q).executeAsOne().toInt()
        if (total > 0) return queries.searchAyahs(narration, q, limit.toLong(), ::mapAyah).executeAsList() to total
        // Nothing as typed: try again with alifs inside words ignored («ذلك الكتاب»).
        val s = ArabicText.skeleton(query)
        val loose = queries.countSkeleton(narration, s).executeAsOne().toInt()
        return queries.searchSkeleton(narration, s, limit.toLong(), ::mapAyah).executeAsList() to loose
    }

    /** The muṣḥaf's eighths, in order (empty if not seeded). */
    fun divisions(): List<Division> =
        queries.allDivisions { number, surah, ayah, offset, page ->
            Division(number.toInt(), surah.toInt(), ayah.toInt(), offset.toInt(), page.toInt())
        }.executeAsList()

    /** The Ḥafṣ āyāt (first, last) that Warsh [surah]:[ayah] covers; itself if unknown. */
    fun hafsRange(surah: Int, ayah: Int): Pair<Int, Int> =
        queries.hafsRange(surah.toLong(), ayah.toLong()).executeAsOneOrNull()
            ?.let { it.hafsFrom.toInt() to it.hafsTo.toInt() } ?: (ayah to ayah)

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

    private companion object {
        const val WARSH_AYAHS = 6214L
    }
}
