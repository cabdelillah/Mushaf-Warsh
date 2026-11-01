package com.mushaf.shared.data

/**
 * Arabic text reduced to what a reader types: vowel and Qur'anic marks removed, the forms of alif,
 * yāʾ, wāw and tāʾ marbūṭa folded together, spaces kept. Both the Warsh text and a search query go
 * through it, so «الصراط» finds «اَ۬لصِّرَٰطَ». (tools/make-warsh-hafs.py folds the same way.)
 *
 * The small (dagger) alif is the one spelling choice: people type «العالمين» with an alif but
 * «إله» and «الرحمن» without, though the muṣḥaf writes all three with a dagger alif. So the text
 * is kept both ways — [plain] (as an alif) and [bare] (dropped) — and a query matches either.
 * A query mixing the two («ذلك الكتاب») falls back to [skeleton], with no alif inside a word.
 */
object ArabicText {
    private const val DAGGER_ALIF = 'ٰ'
    private val folds = mapOf(
        'ٱ' to 'ا', 'أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', DAGGER_ALIF to 'ا',
        'ى' to 'ي', 'ۦ' to 'ي', 'ے' to 'ي', 'ئ' to 'ي',
        'ؤ' to 'و', 'ۥ' to 'و', 'ة' to 'ه',
    )

    private fun isMark(c: Char) =
        c in 'ؐ'..'ؚ' || c in 'ً'..'ٟ' || c in 'ۖ'..'ۭ' ||
            c in '࣓'..'ࣿ' || c == 'ـ' || c == 'ء'

    /** With the dagger alif written as an alif. */
    fun plain(text: String): String = fold(text, daggerAsAlif = true)

    /** With the dagger alif dropped. */
    fun bare(text: String): String = fold(text, daggerAsAlif = false)

    /** [bare] with every alif inside a word dropped too (a word's first letter stays). */
    fun skeleton(text: String): String =
        bare(text).split(' ').joinToString(" ") { w -> w.take(1) + w.drop(1).replace("ا", "") }

    private fun fold(text: String, daggerAsAlif: Boolean): String {
        val out = StringBuilder(text.length)
        var space = true
        for (c in text) {
            if (isMark(c) || (c == DAGGER_ALIF && !daggerAsAlif)) continue
            val f = folds[c] ?: c
            when {
                f in 'ء'..'ي' -> { out.append(f); space = false }
                f.isWhitespace() -> if (!space) { out.append(' '); space = true }
            }
        }
        return out.toString().trimEnd()
    }
}
