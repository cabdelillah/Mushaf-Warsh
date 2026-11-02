package com.mushaf.shared.data

/**
 * The bundled seed files, read on demand: the database is filled from one only when its table is
 * empty or incomplete, so most launches read none of them.
 */
fun interface SeedFiles {
    /** The text of the bundled file [name], or null if it isn't there. */
    fun read(name: String): String?

    companion object {
        const val AYAT = "quran-warsh.txt"
        const val SURAHS = "quran-surahs.txt"
        const val MUTUN = "mutun.tsv"
        const val GLYPHS = "glyphs.tsv"
        const val HAFS_MAP = "warsh-hafs.tsv"
        const val MUYASSAR = "tafsir-muyassar.tsv"
        const val DIVISIONS = "divisions.tsv"
    }
}
