package com.mushaf.shared.data

import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Narration
import com.mushaf.shared.domain.Surah

/**
 * PLACEHOLDER seed — a handful of verses used only to exercise the DB pipeline end-to-end
 * before the real corpus is ingested. This is NOT the verified Warsh text; the full, accurate
 * mushaf is loaded via [TanzilParser] from the licensed/CC Warsh file (see docs/content-sourcing.md).
 * Do not treat these strings as an authoritative Warsh rasm.
 */
object QuranSeed {
    val surahs: List<Surah> = listOf(
        Surah(1, "الفاتحة", "Al-Fātiḥah", 7),
        Surah(112, "الإخلاص", "Al-Ikhlāṣ", 4),
    )

    val ayahs: List<Ayah> = listOf(
        Ayah(1, 1, "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ", Narration.WARSH),
        Ayah(1, 2, "ٱلۡحَمۡدُ لِلَّهِ رَبِّ ٱلۡعَٰلَمِينَ", Narration.WARSH),
        Ayah(1, 3, "ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ", Narration.WARSH),
        Ayah(112, 1, "قُلۡ هُوَ ٱللَّهُ أَحَدٌ", Narration.WARSH),
        Ayah(112, 2, "ٱللَّهُ ٱلصَّمَدُ", Narration.WARSH),
    )
}
