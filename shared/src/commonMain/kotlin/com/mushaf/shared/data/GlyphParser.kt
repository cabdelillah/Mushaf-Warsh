package com.mushaf.shared.data

import com.mushaf.shared.domain.GlyphBox

/** Parses the glyph TSV: `page\tsura\tayah\tminX\tmaxX\tminY\tmaxY`. */
object GlyphParser {
    fun parse(content: String): List<GlyphBox> =
        content.lineSequence()
            .mapNotNull { raw ->
                if (raw.isBlank()) return@mapNotNull null
                val p = raw.split("\t")
                if (p.size < 7) return@mapNotNull null
                val ints = p.map { it.trim().toIntOrNull() ?: return@mapNotNull null }
                GlyphBox(ints[0], ints[1], ints[2], ints[3], ints[4], ints[5], ints[6])
            }
            .toList()
}
