package com.mushaf.android.data

import android.graphics.Bitmap
import kotlin.math.pow

/**
 * How a page looks at night: the paper goes dark and the ink light, each colour keeping its hue
 * (lightness is inverted, then hues turned back round) so tajwīd colours still read as themselves.
 * White paper lands on [paper], black ink on [ink] (ARGB). [saturation] below 1 calms the colours;
 * [weight] above 1 darkens the printed ink's soft edges first, so light strokes on dark paper don't
 * look thin.
 */
class NightTone(paper: Int, ink: Int, saturation: Float, weight: Float = 1f) {
    private val low = floatArrayOf(channel(paper, 16), channel(paper, 8), channel(paper, 0))
    private val high = floatArrayOf(channel(ink, 16), channel(ink, 8), channel(ink, 0))

    /** in (0..1) → weighted → less saturated → hues turned 180° with luminance kept. */
    private val curve = FloatArray(256) { (it / 255f).pow(weight) }
    private val matrix: FloatArray = run {
        val r = 0.213f; val g = 0.715f; val b = 0.072f      // Rec. 709 luminance weights
        val s = saturation
        val desaturate = floatArrayOf(
            r * (1 - s) + s, g * (1 - s), b * (1 - s),
            r * (1 - s), g * (1 - s) + s, b * (1 - s),
            r * (1 - s), g * (1 - s), b * (1 - s) + s,
        )
        val hueTurn = floatArrayOf(
            2 * r - 1, 2 * g, 2 * b,
            2 * r, 2 * g - 1, 2 * b,
            2 * r, 2 * g, 2 * b - 1,
        )
        FloatArray(9) { k -> (0..2).sumOf { m -> (hueTurn[k / 3 * 3 + m] * desaturate[m * 3 + k % 3]).toDouble() }.toFloat() }
    }

    /** [argb] at night. */
    fun apply(argb: Int): Int {
        val r = curve[argb shr 16 and 0xFF]
        val g = curve[argb shr 8 and 0xFF]
        val b = curve[argb and 0xFF]
        var out = 0xFF000000.toInt()
        for (row in 0..2) {
            val lum = matrix[row * 3] * r + matrix[row * 3 + 1] * g + matrix[row * 3 + 2] * b
            val v = ((high[row] - (high[row] - low[row]) * lum) * 255f).toInt().coerceIn(0, 255)
            out = out or (v shl (16 - row * 8))
        }
        return out
    }

    /**
     * The same as a 4×5 colour matrix (0..255 offsets), without the stroke [weight] — a quick
     * stand-in while a page's night copy is being made.
     */
    fun colorMatrix(): FloatArray = FloatArray(20).also { m ->
        for (row in 0..2) {
            val span = high[row] - low[row]
            for (col in 0..2) m[row * 5 + col] = -span * matrix[row * 3 + col]
            m[row * 5 + 4] = high[row] * 255f
        }
        m[18] = 1f
    }

    /** A night copy of a page image. */
    fun render(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        // Pages are mostly paper and a few inks: remember colours already worked out.
        val cache = HashMap<Int, Int>(4096)
        for (i in pixels.indices) {
            val c = pixels[i]
            pixels[i] = cache.getOrPut(c) { apply(c) }
        }
        val night = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return night.copy(Bitmap.Config.RGB_565, false).also { night.recycle() }
    }

    companion object {
        private fun channel(argb: Int, shift: Int) = (argb shr shift and 0xFF) / 255f

        /** Charcoal paper, bright off-white ink with the strokes given more weight — the app's night. */
        val Bold = NightTone(paper = 0xFF1C1B19.toInt(), ink = 0xFFECE7DC.toInt(), saturation = 0.92f, weight = 1.8f)

        /** Charcoal paper and dimmer off-white ink (about 11:1), strokes as printed. */
        val Soft = NightTone(paper = 0xFF1C1B19.toInt(), ink = 0xFFD9D2C3.toInt(), saturation = 0.85f)

        /** Near-black and near-white (about 16:1). */
        val HighContrast = NightTone(paper = 0xFF141414.toInt(), ink = 0xFFEFEFEF.toInt(), saturation = 1f)
    }
}
