package com.mushaf.android.data

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.page.LineShifts
import com.mushaf.shared.page.NightTone
import com.mushaf.shared.page.PageLayout

/**
 * A page image ready to draw, [height] glyph units tall. Page images aren't all the glyph frame's
 * shape (most are 2360×3764 against its 2520×3858): each is drawn stretched to the frame, so its
 * height is kept in units, not pixels. On a page laid out taller than printed, every line has
 * moved down by the space opened above it.
 */
class LaidPage(val image: ImageBitmap, val height: Float, val shifts: LineShifts = LineShifts.NONE) {
    companion object {
        fun plain(bitmap: Bitmap) = LaidPage(bitmap.asImageBitmap(), GlyphBox.REF_HEIGHT.toFloat())
    }
}

/** [PageLayout] for a decoded page: [height] glyph units tall, or as printed if it can't be. */
fun layOut(src: Bitmap, boxes: List<GlyphBox>, height: Int): LaidPage {
    val w = src.width
    val h = src.height
    val pixelsPerUnit = h / GlyphBox.REF_HEIGHT.toFloat()
    val target = (height * pixelsPerUnit).toInt()
    if (target <= h) return LaidPage.plain(src)
    val result = PageLayout.lay(src.pixels(), w, h, boxes, target) ?: return LaidPage.plain(src)
    return LaidPage(result.pixels.toBitmap(w, target).asImageBitmap(), target / pixelsPerUnit, result.shifts)
}

/** A night copy of a page image in this tone (pages are 16-bit here: darkened by table). */
fun NightTone.render(src: Bitmap): Bitmap = src.pixels().also(::darken565).toBitmap(src.width, src.height)

private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/** ARGB pixels as a 16-bit bitmap: plenty for a page on a phone at half the memory. */
private fun IntArray.toBitmap(w: Int, h: Int): Bitmap {
    val full = Bitmap.createBitmap(this, w, h, Bitmap.Config.ARGB_8888)
    return full.copy(Bitmap.Config.RGB_565, false).also { full.recycle() }
}
