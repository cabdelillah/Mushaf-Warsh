package com.mushaf.android.data

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mushaf.shared.domain.GlyphBox
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A page image ready to draw, [height] glyph units tall (the image is one pixel per unit). On a
 * page laid out taller than printed, every line has moved down by the space opened above it.
 */
class LaidPage(val image: ImageBitmap, val height: Int, val shifts: LineShifts = LineShifts.NONE) {
    companion object {
        fun plain(bitmap: Bitmap) = LaidPage(bitmap.asImageBitmap(), bitmap.height)
    }
}

/** How far each line of a laid-out page moved down. */
class LineShifts(
    private val seamBelow: IntArray,   // per opened gap: the y of the next line's centre
    private val shift: IntArray,       // per opened gap: total space opened down to it
) {
    /** How far the line centred at [centreY] (glyph units) has moved down. */
    fun at(centreY: Float): Int {
        var moved = 0
        for (i in seamBelow.indices) if (seamBelow[i] <= centreY) moved = shift[i]
        return moved
    }

    companion object {
        val NONE = LineShifts(IntArray(0), IntArray(0))
    }
}

/**
 * Lays a page out taller than printed, the way the original app does: the lines move apart, but
 * nothing printed is stretched.
 *
 * In each ordinary gap between two lines a path of blank paper is traced from one side of the text
 * to the other, winding between the letters, āyah markers and marks that reach into the gap. The
 * new space opens along that path, so whatever lies below it moves down whole. The ornamental
 * border can't be opened that way, so it gets whole extra repeats of its pattern instead. Pages
 * whose gaps can't be traced (the ornate opening pages) keep their printed shape.
 */
internal object PageLayout {
    private const val BLANK = 45                 // colour distance from the paper still counted as paper
    private const val MIN_SEAMS = 6              // fewer traceable gaps than this: keep the printed shape
    private const val MAX_LINE_GAP = 70          // larger gaps hold banners or Basmalas: leave them be
    private const val FRAME_PERIOD = 31.83f      // the border ornament repeats every this many pixels
    private const val INF = 100_000_000

    fun lay(src: Bitmap, boxes: List<GlyphBox>, height: Int): LaidPage {
        val w = src.width
        val h = src.height
        if (height <= h) return LaidPage.plain(src)
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val result = lay(pixels, w, h, boxes, height) ?: return LaidPage.plain(src)
        val laid = Bitmap.createBitmap(result.pixels, w, height, Bitmap.Config.ARGB_8888)
        val compact = laid.copy(Bitmap.Config.RGB_565, false).also { laid.recycle() }
        return LaidPage(compact.asImageBitmap(), height, result.shifts)
    }

    class Result(val pixels: IntArray, val shifts: LineShifts, val opened: Int)

    /** [lay] on raw ARGB pixels: null when the page should keep its printed shape. */
    fun lay(pixels: IntArray, w: Int, h: Int, boxes: List<GlyphBox>, height: Int): Result? {
        val extra = height - h
        if (extra <= 0) return null
        // The text column, inside the border (which runs down both sides).
        val x0 = w * 38 / 1260
        val x1 = w * 1222 / 1260
        val paper = innerPaper(pixels, w, h, x0, x1)
        val blank = BooleanArray(w * h) { distance(pixels[it], paper) <= BLANK }

        class Seam(val top: Int, val bottom: Int, val rows: IntArray)
        val seams = lineBands(boxes).mapNotNull { (top, bottom) ->
            trace(blank, w, x0, x1, top, bottom.coerceAtMost(h))?.let { Seam(top, bottom, it) }
        }
        if (seams.size < MIN_SEAMS) return null

        // The same space at every seam, so the lines stay evenly spaced.
        val insert = IntArray(seams.size) { extra / seams.size + if (it < extra % seams.size) 1 else 0 }
        // The border's share: whole repeats of its ornament, keeping pace with the text's openings.
        val repeats = max(1, (extra / FRAME_PERIOD).roundToInt())
        val period = extra.toFloat() / repeats
        val block = IntArray(seams.size)
        var opened = 0
        var framed = 0
        for (i in seams.indices) {
            opened += insert[i]
            val upTo = ((opened / period).roundToInt() * period).roundToInt()
            block[i] = upTo - framed
            framed = upTo
        }
        val frameRow = IntArray(seams.size) { seams[it].top + seams[it].rows.average().roundToInt() }

        val out = IntArray(w * height)
        for (x in 0 until w) {
            var from = 0
            var to = 0
            fun copy(rows: IntRange) {
                for (y in rows) { out[to * w + x] = pixels[y * w + x]; to++ }
            }
            if (x in x0 until x1) {
                for (i in seams.indices) {
                    val at = seams[i].top + seams[i].rows[x - x0]
                    copy(from..at)
                    // Plain paper: a path pixel can carry a tint from the ink beside it, which
                    // repeated down the opening would show as a streak.
                    repeat(insert[i]) { out[to * w + x] = paper; to++ }
                    from = at + 1
                }
            } else {
                for (i in seams.indices) {
                    val at = frameRow[i]
                    copy(from..at)
                    // Repeat the ornament just below (or above, low on the page) the opening.
                    if (at < h / 2) copy(at + 1..at + block[i]) else copy(at - block[i] + 1..at)
                    from = at + 1
                }
            }
            copy(from until h)
        }
        val shift = IntArray(seams.size).also { var sum = 0; for (i in it.indices) { sum += insert[i]; it[i] = sum } }
        return Result(out, LineShifts(IntArray(seams.size) { seams[it].bottom }, shift), seams.size)
    }

    /** For each ordinary gap between lines: the band from one line's centre to the next's. */
    private fun lineBands(boxes: List<GlyphBox>): List<Pair<Int, Int>> {
        val lines = boxes.map { it.minY to it.maxY }.distinct().sortedBy { it.first }
        val merged = ArrayList<Pair<Int, Int>>()
        for (line in lines) {
            val last = merged.lastOrNull()
            if (last != null && line.first <= last.second) merged[merged.lastIndex] = last.first to max(last.second, line.second)
            else merged.add(line)
        }
        return merged.zipWithNext()
            .filter { (a, b) -> b.first - a.second in 1..MAX_LINE_GAP }
            .map { (a, b) -> (a.first + a.second) / 2 to (b.first + b.second) / 2 }
    }

    /**
     * A path of blank paper across the text column within rows [top, bottom), as one row per column
     * (relative to [top]) — the straightest there is — or null if letters close every way through.
     * The path may step up or down only through blank paper, so it never cuts between two touching
     * pixels of ink.
     */
    private fun trace(blank: BooleanArray, w: Int, x0: Int, x1: Int, top: Int, bottom: Int): IntArray? {
        val rows = bottom - top
        val cols = x1 - x0
        if (rows <= 0 || cols <= 1) return null
        fun open(c: Int, r: Int) = blank[(top + r) * w + x0 + c]
        // cost[c][r]: least vertical travel to reach row r of column c.
        val cost = Array(cols) { IntArray(rows) }
        for (r in 0 until rows) cost[0][r] = if (open(0, r)) 0 else INF
        for (c in 1 until cols) {
            val prev = cost[c - 1]
            val cur = cost[c]
            var r = 0
            while (r < rows) {
                if (!open(c, r)) { cur[r] = INF; r++; continue }
                val start = r
                while (r < rows && open(c, r)) r++
                for (i in start until r) cur[i] = prev[i]
                for (i in start + 1 until r) cur[i] = minOf(cur[i], cur[i - 1] + 1)
                for (i in r - 2 downTo start) cur[i] = minOf(cur[i], cur[i + 1] + 1)
            }
        }
        val middle = rows / 2
        var end = -1
        for (r in 0 until rows) {
            val c = cost[cols - 1][r]
            if (c >= INF) continue
            if (end < 0 || c < cost[cols - 1][end] || (c == cost[cols - 1][end] && abs(r - middle) < abs(end - middle))) end = r
        }
        if (end < 0) return null
        // Walk back: each column's row came from the nearest row of the column before it that
        // explains its cost, reached through blank paper in this column.
        val path = IntArray(cols)
        path[cols - 1] = end
        for (c in cols - 1 downTo 1) {
            val r = path[c]
            var lo = r
            while (lo > 0 && open(c, lo - 1)) lo--
            var hi = r
            while (hi < rows - 1 && open(c, hi + 1)) hi++
            var from = r
            for (d in 0..max(r - lo, hi - r)) {
                if (r - d >= lo && cost[c - 1][r - d] + d == cost[c][r]) { from = r - d; break }
                if (r + d <= hi && cost[c - 1][r + d] + d == cost[c][r]) { from = r + d; break }
            }
            path[c - 1] = from
        }
        return path
    }

    /** The paper inside the border (whiter than the margin outside it): the commonest colour there. */
    private fun innerPaper(pixels: IntArray, w: Int, h: Int, x0: Int, x1: Int): Int {
        val counts = HashMap<Int, Int>()
        for (y in 0 until h step 3) for (x in x0 until x1 step 3) {
            val c = pixels[y * w + x] or 0xFF000000.toInt()
            counts[c] = (counts[c] ?: 0) + 1
        }
        return counts.maxByOrNull { it.value }!!.key
    }

    private fun distance(a: Int, b: Int) =
        abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) + abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) + abs((a and 0xFF) - (b and 0xFF))
}
