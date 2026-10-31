package com.mushaf.shared.data

import com.mushaf.shared.domain.Ayah
import com.mushaf.shared.domain.Narration

/**
 * Parses Qur'an āyāt. Accepts both:
 *   - `surah|ayah|text`            (classic Tanzil verse-by-verse)
 *   - `surah|ayah|page|text`       (our Warsh export, carrying the mushaf page)
 * Blank lines and `#` comments are ignored.
 */
object TanzilParser {
    fun parse(content: String, narration: Narration = Narration.WARSH): List<Ayah> =
        content.lineSequence()
            .mapNotNull { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null

                val parts = line.split("|")
                if (parts.size < 3) return@mapNotNull null
                val surah = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
                val number = parts[1].trim().toIntOrNull() ?: return@mapNotNull null

                val page = if (parts.size >= 4) parts[2].trim().toIntOrNull() ?: 0 else 0
                // text is everything after the field(s); rejoin in case the text itself had '|'
                val text = if (parts.size >= 4) parts.drop(3).joinToString("|").trim()
                else parts.drop(2).joinToString("|").trim()

                Ayah(surah, number, text, narration, page)
            }
            .toList()
}
