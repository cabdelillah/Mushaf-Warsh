package com.mushaf.android.data

import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.page.PageLayout
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Lays real pages out for a tall phone screen and saves the result for a look. The page images
 * are dev-only and not in the repo: point MUSHAF_PAGES at a folder of `<page>.argb` files (width,
 * height, then ARGB ints, big-endian — half-size pages) to run it; otherwise it does nothing.
 * Each result is written beside its source as `<page>.laid` (same format) and `<page>.boxes`
 * (each glyph box as laid out: x, y, width, height).
 */
class PageLayoutTest {
    @Test
    fun laysOutPagesWithoutStretchingThem() {
        val dir = System.getenv("MUSHAF_PAGES")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val glyphs = File("src/main/assets/glyphs.tsv").readLines().map { line ->
            val f = line.split('\t').map(String::toInt)
            GlyphBox(f[0], f[1], f[2], f[3], f[4], f[5], f[6])
        }.groupBy { it.page }
        val height = 2566                                     // a Galaxy S25, the page at 94% of the screen
        dir.listFiles { f -> f.extension == "argb" }!!.forEach { file ->
            val page = file.nameWithoutExtension.toInt()
            val (w, h, pixels) = DataInputStream(file.inputStream().buffered()).use { input ->
                val w = input.readInt()
                val h = input.readInt()
                Triple(w, h, IntArray(w * h) { input.readInt() })
            }
            val boxes = glyphs[page].orEmpty()
            val result = PageLayout.lay(pixels, w, h, boxes, height)
            val laidHeight = if (result == null) h else height
            result?.let { assertEquals(w * height, it.pixels.size) }
            DataOutputStream(File(dir, "$page.laid").outputStream().buffered()).use { out ->
                out.writeInt(w); out.writeInt(laidHeight)
                (result?.pixels ?: pixels).forEach(out::writeInt)
            }
            File(dir, "$page.boxes").writeText(boxes.joinToString("\n") { b ->
                val moved = (result?.shifts?.at((b.minY + b.maxY) / 2f) ?: 0f).toInt()
                "${b.minX + 37} ${b.minY + moved} ${b.maxX - b.minX} ${b.maxY - b.minY}"
            })
            println("page $page: ${if (result == null) "as printed" else "${result.opened} gaps opened"}")
        }
    }
}
