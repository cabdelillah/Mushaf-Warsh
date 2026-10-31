package com.mushaf.shared.domain

/** A tajwīd/qirāʾāt didactic poem (matn). */
data class Matn(
    val category: Int,
    val title: String,
    val abyatCount: Int,
)

/** One bayt (couplet): two hemistichs. */
data class Bayt(
    val category: Int,
    val number: Int,
    val first: String,
    val second: String,
)

/** Titles for the bundled mutūn (classical, public-domain works). */
val MATN_TITLES: Map<Int, String> = mapOf(
    0 to "المقدمة الجزرية",
    1 to "تحفة الأطفال",
    2 to "الشاطبية (حرز الأماني)",
)
