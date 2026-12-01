package com.mushaf.shared.page

import com.mushaf.shared.domain.GlyphBox
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageLayoutTest {
    private val white = 0xFFFFFFFF.toInt()
    private val ink = 0xFF000000.toInt()

    /** A page [scale]× the glyph frame with 15 lines of solid ink, each 60 units tall, 120 apart. */
    private fun page(scale: Int): Triple<IntArray, Int, Int> {
        val w = 1260 * scale
        val h = 1929 * scale
        val pixels = IntArray(w * h) { white }
        for (line in 0 until 15) {
            val top = (100 + line * 120) * scale
            for (y in top until top + 60 * scale) for (x in 100 * scale until 1100 * scale) pixels[y * w + x] = ink
        }
        return Triple(pixels, w, h)
    }

    private val boxes = (0 until 15).map { line ->
        GlyphBox(page = 1, surah = 1, ayah = line + 1, minX = 63, maxX = 1063, minY = 100 + line * 120, maxY = 160 + line * 120)
    }

    /** First and last rows of ink in column [x]. */
    private fun inkRows(pixels: IntArray, w: Int, h: Int, x: Int): List<Int> =
        (0 until h).filter { pixels[it * w + x] == ink }

    @Test
    fun opensEveryGapEvenlyAndKeepsLinesWhole() {
        val (pixels, w, h) = page(1)
        val result = assertNotNull(PageLayout.lay(pixels, w, h, boxes, height = h + 280))
        assertEquals(14, result.opened)
        assertEquals(w * (h + 280), result.pixels.size)
        val rows = inkRows(result.pixels, w, h + 280, x = 600)
        assertEquals(15 * 60, rows.size)                                 // no line got taller or shorter
        val tops = rows.filterIndexed { i, y -> i == 0 || rows[i - 1] != y - 1 }
        assertEquals(15, tops.size)
        val gaps = tops.zipWithNext { a, b -> b - a }
        assertTrue(gaps.all { it == 140 }, "lines 120 apart + 20 opened each: $gaps")
        assertEquals(280f, result.shifts.at(130f + 14 * 120))           // the last line moved down by it all
        assertEquals(0f, result.shifts.at(130f))
    }

    @Test
    fun opensAPageWhoseFrameLinesFallInsideTheColumn() {
        // Pages 497 and 533: the frame sits a few pixels further in, its thin inner lines inside the
        // usual text column, running top to bottom across every gap.
        val (pixels, w, h) = page(1)
        for (y in 0 until h) for (x in listOf(40, 1219)) pixels[y * w + x] = ink
        val result = assertNotNull(PageLayout.lay(pixels, w, h, boxes, height = h + 280))
        assertEquals(14, result.opened)
        assertEquals(h + 280, inkRows(result.pixels, w, h + 280, x = 40).size)   // the frame line runs on, unbroken
    }

    @Test
    fun worksAtAnyResolution() {
        val (pixels, w, h) = page(2)
        val result = assertNotNull(PageLayout.lay(pixels, w, h, boxes, height = h + 560))
        assertEquals(14, result.opened)
        assertEquals(280f, result.shifts.at(130f + 14 * 120))           // shifts stay in glyph units
    }

    @Test
    fun leavesAPageAsPrintedWhenNotTaller() {
        val (pixels, w, h) = page(1)
        assertNull(PageLayout.lay(pixels, w, h, boxes, height = h))
    }
}
