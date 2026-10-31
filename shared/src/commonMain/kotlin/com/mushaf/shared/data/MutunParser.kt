package com.mushaf.shared.data

import com.mushaf.shared.domain.Bayt

/** Parses the mutūn TSV: `category\tbayt\tfirstHemistich\tsecondHemistich`. */
object MutunParser {
    fun parse(content: String): List<Bayt> =
        content.lineSequence()
            .mapNotNull { raw ->
                if (raw.isBlank()) return@mapNotNull null
                val p = raw.split("\t")
                if (p.size < 4) return@mapNotNull null
                val category = p[0].trim().toIntOrNull() ?: return@mapNotNull null
                val bayt = p[1].trim().toIntOrNull() ?: return@mapNotNull null
                Bayt(category, bayt, p[2].trim(), p[3].trim())
            }
            .toList()
}
