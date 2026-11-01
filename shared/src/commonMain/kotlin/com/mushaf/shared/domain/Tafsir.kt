package com.mushaf.shared.domain

/**
 * A tafsīr the reader can have: [bundled] ones come with the app, the others are downloaded from
 * [url] ([sizeBytes] to fetch) — JSON arrays of `{surah, aya, tafsir}` by Ḥafṣ numbering.
 */
data class TafsirSource(
    val id: String,
    val nameArabic: String,
    val url: String,
    val sizeBytes: Long,
    val bundled: Boolean = false,
)

/** A tafsīr's text for one Ḥafṣ āyah ([hafsAyah]) of what the reader is looking at. */
data class TafsirPassage(val hafsAyah: Int, val text: String)
