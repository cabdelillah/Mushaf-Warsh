package com.mushaf.desktop.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.page.LineShifts
import com.mushaf.shared.page.NightTone
import com.mushaf.shared.page.PageLayout
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * A page image ready to draw, [height] glyph units tall; on a page laid out taller than printed,
 * every line has moved down by [shifts].
 */
class LaidPage(val image: ImageBitmap, val height: Float, val shifts: LineShifts = LineShifts.NONE)

/**
 * The muṣḥaf's pages, shipped with the app (half the original size, WebP): decoded, laid out for the
 * window's shape by the shared [PageLayout] — the lines spread to fill a tall box, nothing stretched —
 * and made in the night tone when dark. The pages around the one being read are kept ready.
 */
object PageImages {
    const val PAGE_COUNT = 604
    private const val PRINTED_HEIGHT = 1929                // a page's height as printed, in glyph units

    /** Each page's glyph boxes; set at start-up. */
    var glyphs: (Int) -> List<GlyphBox> = { emptyList() }

    private val ready = object : LinkedHashMap<String, LaidPage>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LaidPage>?) = size > 24
    }
    private val inFlight = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.Default.limitedParallelism(2)

    private val _version = MutableStateFlow(0)
    /** Bumps whenever a page is ready, so pages waiting for it redraw. */
    val version: StateFlow<Int> = _version

    private fun key(page: Int, height: Int, night: NightTone?) = "$page@$height#${night?.hashCode() ?: 0}"

    /** [page] laid out [height] glyph units tall — in [night] if given — if it's ready. */
    fun get(page: Int, height: Int, night: NightTone?): LaidPage? = ready[key(page, height, night)]

    /** Make [page] ready to draw [height] tall (in [night] if given), in the background. */
    fun want(page: Int, height: Int, night: NightTone?) {
        if (page !in 1..PAGE_COUNT) return
        val key = key(page, height, night)
        if (ready.containsKey(key) || !inFlight.add(key)) return
        scope.launch {
            val laid = withContext(worker) { runCatching { make(page, height, night) }.getOrNull() }
            inFlight.remove(key)
            if (laid != null) {
                ready[key] = laid
                _version.value++
            }
        }
    }

    /** Ready the pages a turn either way will show. */
    fun prefetch(around: Int, height: Int, night: NightTone?) {
        for (d in listOf(0, 1, -1, 2, -2, 3)) want(around + d, height, night)
    }

    private fun make(page: Int, height: Int, night: NightTone?): LaidPage {
        val bytes = File(Paths.content, "pages/$page.webp").readBytes()
        val bitmap = Bitmap.makeFromImage(Image.makeFromEncoded(bytes))
        val w = bitmap.width
        val h = bitmap.height
        var pixels = bitmap.toArgb()
        var unitsHigh = GlyphBox.REF_HEIGHT.toFloat()
        var shifts = LineShifts.NONE
        var outHeight = h
        if (height > PRINTED_HEIGHT) {
            val target = (height * h / GlyphBox.REF_HEIGHT).toInt()
            PageLayout.lay(pixels, w, h, glyphs(page), target)?.let {
                pixels = it.pixels
                shifts = it.shifts
                outHeight = target
                unitsHigh = target / (h / GlyphBox.REF_HEIGHT.toFloat())
            }
        }
        night?.darken(pixels)
        return LaidPage(pixels.toImage(w, outHeight), unitsHigh, shifts)
    }

    /** ARGB pixels (0xAARRGGBB), as the shared layout and night tone work on. */
    private fun Bitmap.toArgb(): IntArray {
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bytes = readPixels(info, width * 4, 0, 0) ?: error("can't read the page's pixels")
        return IntArray(width * height).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) }
    }

    private fun IntArray.toImage(w: Int, h: Int): ImageBitmap {
        val bytes = ByteArray(size * 4)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(this)
        val bitmap = Bitmap()
        bitmap.allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
        bitmap.installPixels(bytes)
        bitmap.setImmutable()
        return bitmap.asComposeImageBitmap()
    }
}
