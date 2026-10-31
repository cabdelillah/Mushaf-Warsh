package com.mushaf.shared

import com.mushaf.shared.data.BookmarkRepository
import com.mushaf.shared.data.DatabaseDriverFactory
import com.mushaf.shared.data.QuranRepository
import com.mushaf.shared.data.RecitationPlanner
import com.mushaf.shared.data.Reciters
import com.mushaf.shared.data.SqlDelightQuranRepository
import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Bayt
import com.mushaf.shared.domain.Bookmark
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.domain.Matn
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.RecitationItem
import com.mushaf.shared.domain.Reciter
import com.mushaf.shared.domain.Surah

/**
 * Single entry point for the native UIs. Pass the bundled seed files (read via platform
 * [com.mushaf.shared.data.ResourceReader]) to populate the DB on first run.
 *   - Android: `MushafSdk(DatabaseDriverFactory(ctx), ayat, surahs, mutun, glyphs)`
 *   - Swift:   `MushafSdk(driverFactory:ayatText:surahsText:mutunText:glyphsText:)`
 */
class MushafSdk(
    driverFactory: DatabaseDriverFactory,
    ayatText: String?,
    surahsText: String?,
    mutunText: String?,
    glyphsText: String?,
) {
    // Explicit no-seed constructor so Swift/Kotlin get `MushafSdk(driverFactory:)`.
    constructor(driverFactory: DatabaseDriverFactory) : this(driverFactory, null, null, null, null)

    private val repository: QuranRepository =
        SqlDelightQuranRepository(driverFactory, ayatText, surahsText, mutunText, glyphsText)

    private val bookmarkRepository = BookmarkRepository(driverFactory)
    private val recitationPlanner = RecitationPlanner(repository)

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
