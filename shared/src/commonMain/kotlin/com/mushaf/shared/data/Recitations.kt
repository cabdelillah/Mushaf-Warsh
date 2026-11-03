package com.mushaf.shared.data

import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.RecitationItem
import com.mushaf.shared.domain.Reciter
import com.mushaf.shared.domain.ReciterPhoto

/**
 * Warsh recitations, one MP3 per āyah in Warsh numbering (matches our text exactly).
 * DEV-ONLY: these are unlicensed public sources found in the original app — stream for local
 * testing only, and replace with licensed or self-hosted audio before release (docs/roadmap.md).
 */
object Reciters {
    val all: List<Reciter> = listOf(
        Reciter("husary-warsh", "Mahmoud Khalil al-Husary", "محمود خليل الحصري",
            "https://raw.githubusercontent.com/brmhmh/alhosary-warsh/master",
            photo = ReciterPhoto("$COMMONS/thumb/7/70/Hussary.jpg/330px-Hussary.jpg", faceY = 0.26f)),
        Reciter("abdulbasit-warsh", "Abd al-Basit Abd al-Samad", "عبد الباسط عبد الصمد",
            "https://raw.githubusercontent.com/brmhmh/abd-albasset-warsh/master",
            photo = ReciterPhoto(
                "https://upload.wikimedia.org/wikipedia/ar/thumb/7/73/" +
                    "%D8%B5%D9%88%D8%B1%D8%A9_%D8%B4%D8%AE%D8%B5%D9%8A%D8%A9_%D8%B9%D8%A8%D8%AF_%D8%A7%D9%84%D8%A8%D8%A7%D8%B3%D8%B7_%D8%B9%D8%A8%D8%AF_%D8%A7%D9%84%D8%B5%D9%85%D8%AF.png/" +
                    "330px-%D8%B5%D9%88%D8%B1%D8%A9_%D8%B4%D8%AE%D8%B5%D9%8A%D8%A9_%D8%B9%D8%A8%D8%AF_%D8%A7%D9%84%D8%A8%D8%A7%D8%B3%D8%B7_%D8%B9%D8%A8%D8%AF_%D8%A7%D9%84%D8%B5%D9%85%D8%AF.png",
                faceY = 0.45f,
            )),
        Reciter("koushi-warsh", "al-Uyun al-Koushi", "العيون الكوشي",
            "https://raw.githubusercontent.com/Iden09000/Laayoun_lkouchi/master",
            photo = ReciterPhoto(
                "$COMMONS/thumb/5/5e/" +
                    "%D8%B5%D9%88%D8%B1%D8%A9_%D9%84%D9%84%D9%82%D8%A7%D8%B1%D8%A6_%D8%A7%D9%84%D8%B4%D9%8A%D8%AE_%D8%A7%D9%84%D8%B9%D9%8A%D9%88%D9%86_%D8%A7%D9%84%D9%83%D9%88%D8%B4%D9%8A.jpeg/" +
                    "330px-%D8%B5%D9%88%D8%B1%D8%A9_%D9%84%D9%84%D9%82%D8%A7%D8%B1%D8%A6_%D8%A7%D9%84%D8%B4%D9%8A%D8%AE_%D8%A7%D9%84%D8%B9%D9%8A%D9%88%D9%86_%D8%A7%D9%84%D9%83%D9%88%D8%B4%D9%8A.jpeg",
                faceY = 0.36f,
            )),
        Reciter("dosary-warsh", "Ibrahim al-Dosary", "إبراهيم الدوسري",
            "https://everyayah.com/data/warsh/warsh_ibrahim_aldosary_128kbps"),
        // One file per sūrah + MP3Quran āyah timings (Warsh numbering, matches our text).
        Reciter("qazabri-warsh", "Omar al-Qazabri", "عمر القزابري",
            "https://cdn.mp3quran.net/audio/omar-kazabri/r1", timingRead = 80),
        Reciter("yassin-warsh", "Yassin al-Jazairi", "ياسين الجزائري",
            "https://cdn.mp3quran.net/audio/yassen-jazairi/r1", timingRead = 14),
        // Not added: MP3Quran read 134 (Muhammad Saayed) is labelled Warsh but its timings use
        // Ḥafṣ numbering (al-Baqarah 286), so its highlight would drift from our text.
    )

    fun byId(id: String): Reciter = all.firstOrNull { it.id == id } ?: all.first()
}

/**
 * Reciter portraits from Wikipedia / Wikimedia Commons. DEV-ONLY like the audio: Commons photos
 * need attribution and Abd al-Basit's is a non-free Wikipedia image — sort out licences before
 * release. Reciters with no free portrait (al-Dosary, al-Qazabri, Yassin) show their initial.
 */
private const val COMMONS = "https://upload.wikimedia.org/wikipedia/commons"

/**
 * Builds what to play from a starting āyah. Pure logic over the repository and the muṣḥaf's
 * eighths ([divisions]) — no playback here.
 */
class RecitationPlanner(
    private val repository: QuranRepository,
    private val divisions: () -> DivisionIndex = { DivisionIndex(emptyList()) },
) {

    /**
     * The āyāt to recite starting at [surah]:[ayah], in order, each repeated [repeatEach] times:
     * to the end of the Qur'an ([PlayScope.CONTINUOUS]), the sūrah, the page it sits on, or the
     * juzʾ, ḥizb, quarter or eighth it's in — and the whole passage played [rounds] times (for
     * memorization).
     */
    fun playlist(
        surah: Int,
        ayah: Int,
        scope: PlayScope,
        reciter: Reciter,
        repeatEach: Int = 1,
        rounds: Int = 1,
    ): List<RecitationItem> {
        val ayahs: List<Ayah> = when (scope) {
            PlayScope.SURAH -> repository.ayahs(surah).filter { it.number >= ayah }
            PlayScope.PAGE -> {
                val page = repository.ayahs(surah).firstOrNull { it.number == ayah }?.page ?: return emptyList()
                repository.ayahsByPage(page).dropWhile { it.surah != surah || it.number != ayah }
            }
            PlayScope.CONTINUOUS -> (surah..LAST_SURAH).flatMap { s ->
                repository.ayahs(s).filter { s > surah || it.number >= ayah }
            }
            PlayScope.JUZ, PlayScope.HIZB, PlayScope.QUARTER, PlayScope.EIGHTH -> toEndOfPart(surah, ayah, scope)
        }
        val times = repeatEach.coerceAtLeast(1)
        val once = ayahs.flatMap { a ->
            List(times) { RecitationItem(a.surah, a.number, a.page, reciter.url(a.surah, a.number)) }
        }
        return List(rounds.coerceAtLeast(1)) { once }.flatten()
    }

    /**
     * Where a recitation in progress stands in [items] — a [playlist] made with [repeatEach] and
     * [rounds] — so new settings can take over without restarting the āyah being recited: the
     * index of [surah]:[ayah]'s [repeat]th recitation in pass [round], each held to what the new
     * counts allow. -1 if that āyah isn't in the passage at all.
     */
    fun position(
        items: List<RecitationItem>,
        surah: Int,
        ayah: Int,
        repeat: Int,
        round: Int,
        repeatEach: Int,
        rounds: Int,
    ): Int {
        val passes = rounds.coerceAtLeast(1)
        val times = repeatEach.coerceAtLeast(1)
        if (items.isEmpty()) return -1
        val passLength = items.size / passes
        val first = (0 until passLength).firstOrNull { items[it].surah == surah && items[it].ayah == ayah } ?: return -1
        return (round.coerceIn(1, passes) - 1) * passLength + first + (repeat.coerceIn(1, times) - 1)
    }

    /**
     * From [surah]:[ayah] to the end of the juzʾ, ḥizb, quarter or eighth it's in: up to the āyah
     * before the next one begins — or through the āyah it begins in, where that's mid-āyah (at a
     * ۞), since the āyah is recited whole. An eighth beginning inside the starting āyah counts as
     * begun there, so reciting "this ḥizb" from its first āyah recites that ḥizb.
     */
    private fun toEndOfPart(surah: Int, ayah: Int, scope: PlayScope): List<Ayah> {
        val index = divisions()
        val first = index.all.lastOrNull { it.surah == surah && it.ayah == ayah } ?: index.at(surah, ayah)
            ?: return emptyList()
        val end = index.all.drop(first.number + 1).firstOrNull {
            when (scope) {
                PlayScope.JUZ -> it.juz != first.juz
                PlayScope.HIZB -> it.hizb != first.hizb
                PlayScope.QUARTER -> it.hizb != first.hizb || it.quarter != first.quarter
                else -> true
            }
        }
        fun within(a: Ayah) = end == null || a.surah < end.surah ||
            (a.surah == end.surah && (a.number < end.ayah || (a.number == end.ayah && end.offset > 0)))
        val last = end?.surah ?: LAST_SURAH
        return (surah..last).flatMap { s -> repository.ayahs(s).filter { (s > surah || it.number >= ayah) && within(it) } }
    }

    private companion object {
        const val LAST_SURAH = 114
    }
}
