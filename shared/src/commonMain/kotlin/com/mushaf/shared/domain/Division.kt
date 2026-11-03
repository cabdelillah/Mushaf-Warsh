package com.mushaf.shared.domain

/**
 * One of the muṣḥaf's 480 eighths (أثمان) — the Maghribi division of this Warsh muṣḥaf: 60 aḥzāb of
 * 8 eighths, two aḥzāb to a juzʾ; quarters and halves fall on every second and fourth eighth.
 * [number] runs 0–479 in order. It begins at [surah]:[ayah] — at the āyah's start, or [offset]
 * characters into its text where the muṣḥaf marks ۞ mid-āyah — on [page].
 */
data class Division(val number: Int, val surah: Int, val ayah: Int, val offset: Int, val page: Int) {
    /** 1–30. */
    val juz: Int get() = number / 16 + 1
    /** 1–60. */
    val hizb: Int get() = number / 8 + 1
    /** 1–8 within the ḥizb. */
    val eighth: Int get() = number % 8 + 1
    /** 1–4 within the ḥizb (each quarter is two eighths). */
    val quarter: Int get() = (eighth - 1) / 2 + 1
    val startsHizb: Boolean get() = eighth == 1
    val startsQuarter: Boolean get() = eighth % 2 == 1
}

/** The names a Maghribi reader uses for the places within a ḥizb. */
object DivisionNames {
    /** How the app writes a number (Western or Arabic-Indic digits, as the reader chose). */
    var digits: (Int) -> String = { it.toString() }

    /** Where in its ḥizb an eighth begins: «الحزب», «الثمن», «الربع», «ثلاثة أثمان», «النصف»… */
    fun eighth(eighth: Int): String = EIGHTHS[(eighth - 1).coerceIn(0, 7)]

    /** «الحزب 14 · الربع» — or «الحزب 14» at its start. */
    fun place(d: Division): String =
        if (d.startsHizb) hizb(d.hizb) else "${hizb(d.hizb)} · ${eighth(d.eighth)}"

    fun juz(n: Int): String = "الجزء ${digits(n)}"
    fun hizb(n: Int): String = "الحزب ${digits(n)}"

    private val EIGHTHS = listOf(
        "الحزب", "الثمن", "الربع", "ثلاثة أثمان", "النصف", "خمسة أثمان", "ثلاثة أرباع", "سبعة أثمان",
    )
}
