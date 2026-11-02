package com.mushaf.shared.page

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

class NightToneTest {
    private fun close(a: Int, b: Int) = (0..2).all { abs((a shr it * 8 and 0xFF) - (b shr it * 8 and 0xFF)) <= 1 }

    @Test
    fun paperGoesDarkAndInkGoesLight() {
        val tone = NightTone.Bold
        assertTrue(close(tone.apply(0xFFFFFFFF.toInt()), 0xFF1C1B19.toInt()), "white paper → charcoal")
        assertTrue(close(tone.apply(0xFF000000.toInt()), 0xFFECE7DC.toInt()), "black ink → off-white")
    }

    @Test
    fun coloursKeepTheirHue() {
        val green = NightTone.Soft.apply(0xFF1E8C3C.toInt())
        val g = green shr 8 and 0xFF
        assertTrue(g > (green shr 16 and 0xFF) && g > (green and 0xFF), "green stays green")
    }

    @Test
    fun darkenMatchesApply() {
        val pixels = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        NightTone.Bold.darken(pixels)
        assertTrue(pixels[0] == NightTone.Bold.apply(0xFFFFFFFF.toInt()) && pixels[0] == pixels[2])
    }
}

class NightTone565Test {
    @Test
    fun theTableAgreesWithTheExactColours() {
        // Colours a 16-bit image can hold, as Android expands them (5/6 bits, top bits repeated):
        // white, black, a green (g 48 → 0xC3), a pink (r 31, g 6, b 16 → FF 18 84).
        val colours = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF00C300.toInt(), 0xFFFF1884.toInt())
        val viaTable = colours.copyOf().also(NightTone.Bold::darken565)
        val exact = colours.map(NightTone.Bold::apply)
        assertTrue(viaTable.toList() == exact, "table $viaTable vs exact $exact")
    }
}
