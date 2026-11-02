package com.mushaf.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mushaf.shared.domain.GlyphBox
import com.mushaf.shared.page.NightTone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.app.ActivityManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.update
import java.io.File
import java.net.URL

/**
 * Mushaf page images: kept on the device once seen (and the whole muṣḥaf on request, from the
 * downloads screen, so reading never waits on the network), decoded at half size, laid out for the screen's shape
 * ([PageLayout]), and kept in memory for the pages around where you're reading, so a turn never
 * shows a spinner under the lifting page.
 */
object PageImages {
    /**
     * DEV-ONLY: KFGQPC proprietary page images on the original app's R2 bucket — never ship this.
     * Replace with licensed or self-hosted images before any release.
     */
    private const val BASE = "https://pub-2c9250476682477b9396d119c306fa11.r2.dev/warshHDAzra9"
    const val PAGE_COUNT = 604
    private const val PRINTED_HEIGHT = 1929        // a decoded page, in pixels = glyph units

    // Sized for the phone in configure(): fewer pages kept on a phone with little memory.
    private var images = LruCache<Int, Bitmap>(10)
    private var laid = LruCache<String, LaidPage>(8)
    private var nights = LruCache<String, LaidPage>(8)
    private val inFlight = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Laying a page out and making its night copy are heavy: one at a time, in the order asked —
    // the page on screen first — so an older phone isn't swamped by the pages around it.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.Default.limitedParallelism(1)
    @OptIn(ExperimentalCoroutinesApi::class)
    private val reader = Dispatchers.IO.limitedParallelism(2)

    /** How far ahead and behind pages are prepared: less on a phone with little memory. */
    private var ahead = 5
    private var behind = 2

    /** Size the caches and look-ahead for this phone (at start-up). */
    fun configure(context: Context) {
        val am = context.getSystemService(ActivityManager::class.java)
        if (am.isLowRamDevice || am.memoryClass < 256) {
            images = LruCache(5)
            laid = LruCache(4)
            nights = LruCache(4)
            ahead = 2
            behind = 1
        }
    }

    /** Each page's glyph boxes; set by the app at start-up. */
    var glyphs: (Int) -> List<GlyphBox> = { emptyList() }

    /**
     * The page height (glyph units) the reader last asked for; prefetching lays pages out to it.
     * Remembered across launches, so the app can lay out the page it reopens on before it's drawn.
     */
    private var height = PRINTED_HEIGHT

    /** How pages look at night. */
    val tone: NightTone = NightTone.Bold

    /** Whether the reader is in dark mode: pages are then also made in [tone]. */
    private var night = false

    private val _saved = MutableStateFlow(0)
    /** How many pages are on the device. */
    val saved: StateFlow<Int> = _saved
    private val _downloading = MutableStateFlow(false)
    /** Whether the whole muṣḥaf is being downloaded. */
    val downloading: StateFlow<Boolean> = _downloading
    private var download: Job? = null

    private val _version = MutableStateFlow(0)
    /** Bumps whenever a page finishes loading, so pages waiting for it redraw. */
    val version: StateFlow<Int> = _version

    private val _paper = MutableStateFlow(0xFFFEFDFA.toInt())
    /** The pages' paper colour (ARGB), sampled from an image corner — fills the screen around a page. */
    val paper: StateFlow<Int> = _paper

    /** [page] laid out [height] glyph units tall — in the night [tone] if [night] — if it's ready. */
    fun get(page: Int, height: Int, night: Boolean = false): LaidPage? {
        val image = images.get(page) ?: return null
        val day = if (height <= PRINTED_HEIGHT) LaidPage.plain(image) else laid.get("$page@$height") ?: return null
        return if (night) nights.get("$page@$height") else day
    }

    fun want(context: Context, page: Int, height: Int, night: Boolean = this.night) {
        this.night = night
        if (height != this.height) {
            this.height = height
            context.getSharedPreferences("pages", Context.MODE_PRIVATE).edit().putInt("height", height).apply()
        }
        if (page !in 1..PAGE_COUNT) return
        val image = images.get(page)
        if (image == null) {
            if (!inFlight.add("$page")) return
            val app = context.applicationContext
            scope.launch {
                val started = SystemClock.elapsedRealtime()
                val loaded = withContext(reader) { runCatching { load(app, page) }.getOrNull() }
                Log.d("MushafStart", "page $page decoded in ${SystemClock.elapsedRealtime() - started} ms")
                inFlight.remove("$page")
                if (loaded != null) {
                    images.put(page, loaded)
                    layOut(page, loaded, this@PageImages.height)
                    _version.value++
                }
            }
        } else {
            layOut(page, image, height)
        }
    }

    /** Once a page is laid out, make its night copy too while the reader is in dark mode. */
    private fun darken(page: Int, height: Int) {
        val key = "$page@$height"
        if (!night || nights.get(key) != null) return
        val day = get(page, height) ?: return
        if (!inFlight.add("night $key")) return
        scope.launch {
            val started = SystemClock.elapsedRealtime()
            val image = withContext(worker) {
                runCatching { tone.render(day.image.asAndroidBitmap()).asImageBitmap() }.getOrNull()
            }
            Log.d("MushafStart", "page $page night copy in ${SystemClock.elapsedRealtime() - started} ms")
            inFlight.remove("night $key")
            if (image != null) {
                nights.put(key, LaidPage(image, day.height, day.shifts))
                _version.value++
            }
        }
    }

    private fun layOut(page: Int, image: Bitmap, height: Int) {
        val key = "$page@$height"
        if (height <= PRINTED_HEIGHT || laid.get(key) != null) return darken(page, height)
        if (!inFlight.add(key)) return
        scope.launch {
            val started = SystemClock.elapsedRealtime()
            val result = withContext(worker) {
                runCatching { layOut(image, glyphs(page), height) }.getOrElse { LaidPage.plain(image) }
            }
            Log.d("MushafStart", "page $page laid out in ${SystemClock.elapsedRealtime() - started} ms")
            inFlight.remove(key)
            laid.put(key, result)
            _version.value++
            darken(page, height)
        }
    }

    /** Warm the pages a turn in either direction will reveal. */
    fun prefetch(context: Context, around: Int, night: Boolean = this.night) {
        // Nearest first: the page itself, then the next, the one before, and so on outwards.
        val order = listOf(around) + (1..maxOf(ahead, behind)).flatMap { d ->
            listOfNotNull((around + d).takeIf { d <= ahead }, (around - d).takeIf { d <= behind })
        }
        for (p in order) want(context, p, height, night)
    }

    /**
     * At start-up, before any screen is drawn: begin loading and laying out the page the app will
     * open on (at last launch's screen size), then its neighbours.
     */
    fun warm(context: Context, page: Int, night: Boolean) {
        height = context.getSharedPreferences("pages", Context.MODE_PRIVATE).getInt("height", PRINTED_HEIGHT)
        want(context, page, height, night)
        prefetch(context, page)
    }

    /** Count the pages on the device (for [saved]). */
    fun countSaved(context: Context) {
        val dir = dir(context.applicationContext)
        _saved.value = (1..PAGE_COUNT).count { File(dir, "$it.jpg").exists() }
    }

    /** Fetch every page not yet on the device — about 240 MB — a few at a time, in the background. */
    fun downloadAll(context: Context) {
        if (_downloading.value) return
        val app = context.applicationContext
        val dir = dir(app)
        val missing = (1..PAGE_COUNT).filter { !File(dir, "$it.jpg").exists() }.toMutableList()
        _downloading.value = true
        download = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    coroutineScope {
                        repeat(3) {
                            launch {
                                while (isActive) {
                                    val page = synchronized(missing) { missing.removeFirstOrNull() } ?: break
                                    val had = File(dir, "$page.jpg").exists()
                                    if (runCatching { fetch(app, page) }.isSuccess && !had) _saved.update { it + 1 }
                                }
                            }
                        }
                    }
                }
            } finally {
                _downloading.value = false
            }
        }
    }

    fun stopDownload() { download?.cancel() }

    /** Remove the downloaded pages (they come back one by one as they're read). */
    fun deleteAll(context: Context) {
        stopDownload()
        dir(context.applicationContext).listFiles()?.forEach { it.delete() }
        _saved.value = 0
    }

    /** Where the pages are kept: app storage, which (unlike the cache) the system never clears. */
    private fun dir(context: Context): File = File(context.filesDir, "pages").also { dir ->
        if (!dir.exists()) {
            dir.mkdirs()
            // Pages fetched by earlier builds sit in the cache folder: move them over.
            File(context.cacheDir, "pages").listFiles { f -> f.extension == "jpg" }?.forEach { it.renameTo(File(dir, it.name)) }
        }
    }

    /** Download [page] unless it's already on the device. */
    private fun fetch(context: Context, page: Int): File {
        val file = File(dir(context), "$page.jpg")
        if (file.exists()) return file
        // A unique partial name: a page being read and the background download may fetch it at once.
        val partial = File(file.path + ".${Thread.currentThread().id}.part")
        URL("$BASE/$page.jpg").openStream().use { input -> partial.outputStream().use { input.copyTo(it) } }
        partial.renameTo(file)
        return file
    }

    private fun load(context: Context, page: Int): Bitmap {
        val file = fetch(context, page)
        // Half size (most pages are 2360×3764 → 1180×1882), 16-bit: plenty for a phone screen at a quarter of the memory.
        val options = BitmapFactory.Options().apply {
            inSampleSize = 2
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, options))
        _paper.value = bitmap.getPixel(6, 6)
        return bitmap
    }
}
