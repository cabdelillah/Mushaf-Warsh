package com.mushaf.shared.page

import com.mushaf.shared.domain.GlyphBox
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

/** A laid-out page for Swift: its pixels (same format as given), its height, and how its lines moved. */
class LaidPixels(val data: NSData, val height: Int, val shifts: LineShifts)

/**
 * [PageLayout] and [NightTone] for Swift, on whole pixel buffers rather than one value at a time.
 * Pixels are 32-bit words 0xAARRGGBB in the machine's byte order — what a CGContext draws with
 * `premultipliedFirst | byteOrder32Little` (BGRA bytes) on Apple silicon and Intel.
 */
@OptIn(ExperimentalForeignApi::class)
object PagePixels {
    /** The page in [data] ([width]×[height]) laid out [targetHeight] tall, or null to keep it as printed. */
    fun layOut(data: NSData, width: Int, height: Int, boxes: List<GlyphBox>, targetHeight: Int): LaidPixels? {
        val result = PageLayout.lay(data.ints(width * height), width, height, boxes, targetHeight) ?: return null
        return LaidPixels(result.pixels.data(), targetHeight, result.shifts)
    }

    /** The page in [data] turned to night in [tone]. */
    fun darken(data: NSData, tone: NightTone): NSData =
        data.ints((data.length / 4u).toInt()).also(tone::darken).data()

    private fun NSData.ints(count: Int): IntArray {
        require(length.toLong() >= count * 4L) { "expected $count pixels, got ${length / 4u}" }
        return IntArray(count).also { out -> out.usePinned { memcpy(it.addressOf(0), bytes, (count * 4).convert()) } }
    }

    private fun IntArray.data(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = (size * 4).convert()) }
}
