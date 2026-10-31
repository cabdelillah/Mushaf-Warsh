package com.mushaf.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/**
 * Mushaf page images: downloaded once to the cache folder, decoded at half size, and kept in memory
 * for the pages around where you're reading, so a turn never shows a spinner under the lifting page.
 */
object PageImages {
    /**
     * DEV-ONLY: KFGQPC proprietary page images on the original app's R2 bucket — never ship this.
     * Replace with licensed or self-hosted images before any release.
     */
    private const val BASE = "https://pub-2c9250476682477b9396d119c306fa11.r2.dev/warshHDAzra9"
    const val PAGE_COUNT = 604

    private val memory = LruCache<Int, ImageBitmap>(14)
    private val inFlight = HashSet<Int>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _version = MutableStateFlow(0)
    /** Bumps whenever a page finishes loading, so pages waiting for it redraw. */
    val version: StateFlow<Int> = _version

    private val _paper = MutableStateFlow(0xFFFEFDFA.toInt())
    /** The pages' paper colour (ARGB), sampled from an image corner — fills the screen around a page. */
    val paper: StateFlow<Int> = _paper

    fun get(page: Int): ImageBitmap? = memory.get(page)

    fun want(context: Context, page: Int) {
        if (page !in 1..PAGE_COUNT || memory.get(page) != null || !inFlight.add(page)) return
        val app = context.applicationContext
        scope.launch {
            val image = withContext(Dispatchers.IO) { runCatching { load(app, page) }.getOrNull() }
            inFlight.remove(page)
            if (image != null) {
                memory.put(page, image)
                _version.value++
            }
        }
    }

    /** Warm the pages a turn in either direction will reveal. */
    fun prefetch(context: Context, around: Int) {
        for (p in around - 2..around + 5) want(context, p)
    }

    private fun load(context: Context, page: Int): ImageBitmap {
        val file = File(context.cacheDir, "pages/$page.jpg")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            val partial = File(file.path + ".part")
            URL("$BASE/$page.jpg").openStream().use { input -> partial.outputStream().use { input.copyTo(it) } }
            partial.renameTo(file)
        }
        // 2520×3858 → 1260×1929, 16-bit: plenty for a phone screen at a quarter of the memory.
        val options = BitmapFactory.Options().apply {
            inSampleSize = 2
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, options))
        _paper.value = bitmap.getPixel(6, 6)
        return bitmap.asImageBitmap()
    }
}
