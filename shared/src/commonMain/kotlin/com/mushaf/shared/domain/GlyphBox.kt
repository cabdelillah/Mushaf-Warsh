package com.mushaf.shared.domain

/**
 * One āyah's text region on a mushaf page line, in the KFGQPC glyph coordinate frame
 * (x ≈ -37..1223, y ≈ 0..~1929). An āyah has several boxes (one per line it spans). Used to
 * map a tap on the HD page image to its āyah and to highlight the selection.
 */
data class GlyphBox(
    val page: Int,
    val surah: Int,
    val ayah: Int,
    val minX: Int,
    val maxX: Int,
    val minY: Int,
    val maxY: Int,
) {
    companion object {
        // Reference frame the coordinates are authored against (maps to the full page image).
        const val REF_MIN_X = -37.0
        const val REF_WIDTH = 1260.0
        const val REF_HEIGHT = 1929.0 // REF_WIDTH * (imageHeight/imageWidth = 3858/2520)
    }
}
