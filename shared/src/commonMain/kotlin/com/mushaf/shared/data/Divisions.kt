package com.mushaf.shared.data

import com.mushaf.shared.domain.Division

/**
 * The muṣḥaf's eighths in order, and which one an āyah falls in. An āyah inside which an eighth
 * begins (at a mid-āyah ۞) belongs to the eighth its first words are in — the one before.
 */
class DivisionIndex(val all: List<Division>) {
    /** The eighth that [surah]:[ayah] begins in. */
    fun at(surah: Int, ayah: Int): Division? {
        var lo = 0
        var hi = all.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val d = all[mid]
            val before = d.surah < surah || (d.surah == surah && (d.ayah < ayah || (d.ayah == ayah && d.offset == 0)))
            if (before) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return all.getOrNull(found)
    }

    /**
     * The first [words] words of each eighth (as printed, marks kept; the ۞ dropped), from the āyāt
     * the eighths begin in — [ayahText] gives an āyah's text. In the order of [all].
     */
    fun openings(words: Int, ayahText: (surah: Int, ayah: Int) -> String?): List<String> = all.map { d ->
        val text = ayahText(d.surah, d.ayah) ?: return@map ""
        text.substring(d.offset.coerceIn(0, text.length))
            .replace("۞", " ")
            .split(' ', '\u00A0').filter { it.isNotBlank() }
            .take(words)
            .joinToString(" ")
    }

    /** The eighths of ḥizb [hizb] (1–60). */
    fun ofHizb(hizb: Int): List<Division> = all.filter { it.hizb == hizb }

    companion object {
        /** `number \t sūrah \t āyah \t offset \t page` lines (tools/make-divisions.py). */
        fun parse(tsv: String): List<Division> = tsv.lineSequence().mapNotNull { line ->
            val f = line.split('\t').mapNotNull { it.trim().toIntOrNull() }
            if (f.size == 5) Division(f[0], f[1], f[2], f[3], f[4]) else null
        }.toList()
    }
}
