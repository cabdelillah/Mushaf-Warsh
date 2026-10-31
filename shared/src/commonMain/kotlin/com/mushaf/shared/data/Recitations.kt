package com.mushaf.shared.data

import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.RecitationItem
import com.mushaf.shared.domain.Reciter

/**
 * Warsh recitations, one MP3 per āyah in Warsh numbering (matches our text exactly).
 * DEV-ONLY: these are unlicensed public sources found in the original app — stream for local
 * testing only, and replace with licensed or self-hosted audio before release (docs/roadmap.md).
 */
object Reciters {
    val all: List<Reciter> = listOf(
        Reciter("husary-warsh", "Mahmoud Khalil al-Husary", "محمود خليل الحصري",
            "https://raw.githubusercontent.com/brmhmh/alhosary-warsh/master"),
        Reciter("abdulbasit-warsh", "Abd al-Basit Abd al-Samad", "عبد الباسط عبد الصمد",
            "https://raw.githubusercontent.com/brmhmh/abd-albasset-warsh/master"),
        Reciter("koushi-warsh", "al-Uyun al-Koushi", "العيون الكوشي",
            "https://raw.githubusercontent.com/Iden09000/Laayoun_lkouchi/master"),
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

/** Builds what to play from a starting āyah. Pure logic over the repository — no playback here. */
class RecitationPlanner(private val repository: QuranRepository) {

    /**
     * The āyāt to recite starting at [surah]:[ayah], in order, each repeated [repeatEach] times:
     * to the end of the Qur'an ([PlayScope.CONTINUOUS]), the sūrah, or the page it sits on — and
     * the whole passage played [rounds] times (for memorization).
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
        }
        val times = repeatEach.coerceAtLeast(1)
        val once = ayahs.flatMap { a ->
            List(times) { RecitationItem(a.surah, a.number, a.page, reciter.url(a.surah, a.number)) }
        }
        return List(rounds.coerceAtLeast(1)) { once }.flatten()
    }

    private companion object {
        const val LAST_SURAH = 114
    }
}
