package com.mushaf.shared.domain

/** The narration (riwāyah) a text/rendering belongs to. */
enum class Narration { WARSH, HAFS }

/** A sūrah of the Qur'an. */
data class Surah(
    val number: Int,
    val nameArabic: String,
    val nameTransliteration: String,
    val ayahCount: Int,
)

/** A single āyah of Qur'an text, in a given narration. [page] is the mushaf page (1-based, 0 = unknown). */
data class Ayah(
    val surah: Int,
    val number: Int,
    val text: String,
    val narration: Narration = Narration.WARSH,
    val page: Int = 0,
)
