package com.mushaf.shared.domain

/**
 * A reciter, published one of two ways:
 *  - one MP3 per āyah, `SSSAAA.mp3` (when [timingRead] is 0), or
 *  - one MP3 per sūrah, `SSS.mp3`, with each āyah's start/end time served by MP3Quran's
 *    timing API for read [timingRead] — the player follows the āyāt by playback time.
 */
data class Reciter(
    val id: String,
    val name: String,
    val nameArabic: String,
    val baseUrl: String,
    val timingRead: Int = 0,
    val photo: ReciterPhoto? = null,
) {
    val isTimed: Boolean get() = timingRead != 0

    /** Where to stream an āyah from: its own file, or (timed reciters) its sūrah's file. */
    fun url(surah: Int, ayah: Int): String =
        if (isTimed) surahUrl(surah) else "$baseUrl/${pad(surah)}${pad(ayah)}.mp3"

    fun surahUrl(surah: Int): String = "$baseUrl/${pad(surah)}.mp3"

    /** MP3Quran's āyah timings (milliseconds into the sūrah file) for a timed reciter. */
    fun timingUrl(surah: Int): String =
        "https://www.mp3quran.net/api/v3/ayat_timing?surah=$surah&read=$timingRead"

    private fun pad(n: Int) = n.toString().padStart(3, '0')
}

/**
 * A portrait of a reciter: where to fetch it, and how far down it the face is (0 = top, 1 =
 * bottom), so a round crop can centre on it.
 */
data class ReciterPhoto(val url: String, val faceY: Float = 0.4f)

/**
 * How far to keep reciting from the starting āyah: to the end of the Qur'an, the sūrah, the page,
 * or the juzʾ, ḥizb, quarter or eighth it's in. (Saved by position: add new ones at the end.)
 */
enum class PlayScope { CONTINUOUS, SURAH, PAGE, JUZ, HIZB, QUARTER, EIGHTH }

/** One step of a recitation: an āyah, the page it sits on, and where to stream it from. */
data class RecitationItem(
    val surah: Int,
    val ayah: Int,
    val page: Int,
    val url: String,
)
