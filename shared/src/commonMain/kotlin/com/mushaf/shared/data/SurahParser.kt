package com.mushaf.shared.data

import com.mushaf.shared.domain.Surah

/** Parses `number|nameArabic|ayahCount` lines (blank/`#` lines ignored). */
object SurahParser {
    fun parse(content: String): List<Surah> =
        content.lineSequence()
            .mapNotNull { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
                val p = line.split("|", limit = 3)
                if (p.size < 3) return@mapNotNull null
                val number = p[0].trim().toIntOrNull() ?: return@mapNotNull null
                val count = p[2].trim().toIntOrNull() ?: 0
                Surah(number, p[1].trim(), "", count)
            }
            .toList()
}
