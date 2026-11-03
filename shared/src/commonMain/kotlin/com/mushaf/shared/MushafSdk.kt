package com.mushaf.shared

import com.mushaf.shared.data.BookmarkRepository
import com.mushaf.shared.data.DatabaseDriverFactory
import com.mushaf.shared.data.DivisionIndex
import com.mushaf.shared.data.SeedFiles
import com.mushaf.shared.data.RecitationPlanner
import com.mushaf.shared.data.Reciters
import com.mushaf.shared.data.SqlDelightQuranRepository
import com.mushaf.shared.data.TafsirJson
import com.mushaf.shared.data.TafsirRepository
import com.mushaf.shared.data.Tafsirs
import com.mushaf.shared.domain.TafsirPassage
import com.mushaf.shared.domain.TafsirSource
import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Bayt
import com.mushaf.shared.domain.Bookmark
import com.mushaf.shared.domain.Division
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.domain.Matn
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.RecitationItem
import com.mushaf.shared.domain.Reciter
import com.mushaf.shared.domain.Surah

/**
 * Single entry point for the native UIs. Give it the bundled seed files ([SeedFiles], read via the
 * platform [com.mushaf.shared.data.ResourceReader]); it fills the database from them as needed.
 *   - Android: `MushafSdk(DatabaseDriverFactory(ctx)) { name -> reader.readText(name) }`
 *   - Swift:   `MushafSdk(driverFactory:ayatText:surahsText:mutunText:glyphsText:hafsMapText:muyassarText:divisionsText:)`
 */
class MushafSdk(
    driverFactory: DatabaseDriverFactory,
    seeds: SeedFiles?,
) {
    /** With the seed files' texts read up front (Swift: `MushafSdk(driverFactory:ayatText:…)`). */
    constructor(
        driverFactory: DatabaseDriverFactory,
        ayatText: String?,
        surahsText: String?,
        mutunText: String?,
        glyphsText: String?,
        hafsMapText: String?,
        muyassarText: String?,
        divisionsText: String?,
    ) : this(driverFactory, SeedFiles { name ->
        when (name) {
            SeedFiles.AYAT -> ayatText
            SeedFiles.SURAHS -> surahsText
            SeedFiles.MUTUN -> mutunText
            SeedFiles.GLYPHS -> glyphsText
            SeedFiles.HAFS_MAP -> hafsMapText
            SeedFiles.MUYASSAR -> muyassarText
            SeedFiles.DIVISIONS -> divisionsText
            else -> null
        }
    })

    // Explicit no-seed constructor so Swift/Kotlin get `MushafSdk(driverFactory:)`.
    constructor(driverFactory: DatabaseDriverFactory) : this(driverFactory, null as SeedFiles?)

    private val repository = SqlDelightQuranRepository(driverFactory, seeds)
    private val divisionIndex by lazy { DivisionIndex(repository.divisions()) }
    private val tafsirRepository = TafsirRepository(driverFactory).also { tafsirs ->
        // al-Muyassar comes with the app: store it the first time.
        if (!tafsirs.has(Tafsirs.MUYASSAR)) {
            seeds?.read(SeedFiles.MUYASSAR)?.let { tafsirs.import(Tafsirs.MUYASSAR, TafsirJson.parseTsv(it)) }
        }
    }

    /** Whether the content is all in place (the muṣḥaf text, glyphs, eighths, Ḥafṣ map). */
    fun isComplete(): Boolean = repository.isComplete()

    private val bookmarkRepository = BookmarkRepository(driverFactory)
    private val recitationPlanner = RecitationPlanner(repository) { divisionIndex }

    /** Available Warsh reciters (dev-only sources; see docs/roadmap.md). */
    fun reciters(): List<Reciter> = Reciters.all

    /**
     * What to recite from [surah]:[ayah] for [scope], streamed from the reciter with [reciterId]:
     * each āyah [repeatEach] times, the whole passage [rounds] times.
     */
    fun playlist(
        surah: Int, ayah: Int, scope: PlayScope, reciterId: String, repeatEach: Int, rounds: Int,
    ): List<RecitationItem> =
        recitationPlanner.playlist(surah, ayah, scope, Reciters.byId(reciterId), repeatEach, rounds)

    /**
     * Where a recitation in progress stands in [items] (made by [playlist] with [repeatEach] and
     * [rounds]): the index of [surah]:[ayah]'s [repeat]th recitation in pass [round], or -1 if that
     * āyah isn't in the passage. Lets new repeat settings take over mid-āyah.
     */
    fun playlistPosition(
        items: List<RecitationItem>, surah: Int, ayah: Int, repeat: Int, round: Int, repeatEach: Int, rounds: Int,
    ): Int = recitationPlanner.position(items, surah, ayah, repeat, round, repeatEach, rounds)

    // Ajzāʾ and aḥzāb

    /** The muṣḥaf's 480 eighths in order: 60 aḥzāb of 8, two aḥzāb to a juzʾ (Maghribi division). */
    fun divisions(): List<Division> = divisionIndex.all

    /** The eighth that [surah]:[ayah] begins in — its juzʾ, ḥizb and place in the ḥizb. */
    fun divisionAt(surah: Int, ayah: Int): Division? = divisionIndex.at(surah, ayah)

    /** The eighth [page] opens in (that of its first āyah). */
    fun divisionOfPage(page: Int): Division? =
        repository.ayahsByPage(page).firstOrNull()?.let { divisionIndex.at(it.surah, it.number) }

    /**
     * The opening words of every eighth (in the order of [divisions]) — for the ajzāʾ and aḥzāb
     * indexes, as printed indexes list them.
     */
    fun divisionOpenings(words: Int): List<String> {
        val bySurah = HashMap<Int, Map<Int, String>>()
        return divisionIndex.openings(words) { s, a ->
            bySurah.getOrPut(s) { repository.ayahs(s).associate { it.number to it.text } }[a]
        }
    }

    /** The 8 eighths of ḥizb [hizb] (1–60). */
    fun hizb(hizb: Int): List<Division> = divisionIndex.ofHizb(hizb)

    // Search

    /**
     * Āyāt containing [query] — vowels and Qur'anic marks ignored, letter forms folded — in muṣḥaf
     * order, at most [limit]. [searchCount] gives how many match in all.
     */
    fun search(query: String, limit: Int): List<Ayah> = repository.search(query, limit).first
    fun searchCount(query: String): Int = repository.search(query, 0).second

    // Tafsīr

    /** Every tafsīr the app knows, bundled first then smallest to largest. */
    fun tafsirSources(): List<TafsirSource> = Tafsirs.all

    /** Ids of the tafāsīr on the device. */
    fun installedTafsirs(): Set<String> = tafsirRepository.installed()

    /**
     * What tafsīr [sourceId] says on Warsh [surah]:[ayah]: one passage per Ḥafṣ āyah it covers (a
     * Warsh āyah can join or split Ḥafṣ ones). Empty if that tafsīr isn't on the device.
     */
    fun tafsir(sourceId: String, surah: Int, ayah: Int): List<TafsirPassage> {
        val (from, to) = repository.hafsRange(surah, ayah)
        return tafsirRepository.passages(sourceId, surah, from, to)
    }

    /** Store a downloaded tafsīr file ([json], as published); returns how many āyāt it covers. */
    fun importTafsir(sourceId: String, json: String): Int = tafsirRepository.import(sourceId, TafsirJson.parse(json))

    fun removeTafsir(sourceId: String) = tafsirRepository.remove(sourceId)

    // Downloads

    /**
     * Every audio file of a reciter, to keep on the device: one per āyah, or one per sūrah for a
     * timed reciter (whose timings are fetched alongside, [Reciter.timingUrl]).
     */
    fun audioFiles(reciterId: String): List<String> {
        val r = Reciters.byId(reciterId)
        val surahs = repository.surahs()
        return if (r.isTimed) surahs.map { r.surahUrl(it.number) }
        else surahs.flatMap { s -> (1..s.ayahCount).map { r.url(s.number, it) } }
    }

    /** Saved places, newest first. A page bookmark has `surah == ayah == 0`. */
    fun bookmarks(): List<Bookmark> = bookmarkRepository.all()
    fun isBookmarked(page: Int, surah: Int, ayah: Int): Boolean = bookmarkRepository.contains(page, surah, ayah)

    /** Saves the place if it isn't saved, removes it if it is; returns whether it is now saved. */
    fun toggleBookmark(page: Int, surah: Int, ayah: Int): Boolean = bookmarkRepository.toggle(page, surah, ayah)
    fun removeBookmark(page: Int, surah: Int, ayah: Int) = bookmarkRepository.remove(page, surah, ayah)

    fun platform(): String = platformName()

    fun surahs(): List<Surah> = repository.surahs()
    fun ayahs(surah: Int): List<Ayah> = repository.ayahs(surah)

    /** Authentic mushaf-page rendering: the āyāt that fall on [page] (1..[pageCount]). */
    fun ayahsByPage(page: Int): List<Ayah> = repository.ayahsByPage(page)
    fun pageCount(): Int = repository.pageCount()

    /** The mushaf page a sūrah begins on. */
    fun pageForSurah(surah: Int): Int = repository.pageForSurah(surah)

    /** Tajwīd / qirāʾāt mutūn (al-Jazariyya, Tuḥfat al-Aṭfāl, al-Shāṭibiyya). */
    fun mutun(): List<Matn> = repository.mutun()
    fun abyat(category: Int): List<Bayt> = repository.abyat(category)

    /** Āyah text regions on [page] for tap-to-select over the HD page image. */
    fun glyphsForPage(page: Int): List<GlyphBox> = repository.glyphsForPage(page)
}
