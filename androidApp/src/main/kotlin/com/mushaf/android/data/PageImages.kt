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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.update
import java.io.File
import java.net.URL

/**
 * Mushaf page images: shipped with the app (tools/make-pages.py), so the book reads with no
 * connection from the first launch — or, in a build without them, fetched and kept on the device
 * once seen (and the whole muṣḥaf on request, from the downloads screen); laid out for the screen's shape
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

    /** The page being read: work on it goes first, then outwards from it. */
    private var focus = 1
    /** The way the reader is going (1 on, -1 back): the pages that way are made ready further. */
    private var heading = 1

    /** How many pages (on, then back) are kept downloaded around the reader: files, not memory. */
    private const val FETCH_ON = 12
    private const val FETCH_BACK = 4

    // Laying a page out and making its night copy are heavy: one at a time, nearest the page being
    // read first, so an older phone isn't swamped by the pages around it — and work for pages left
    // far behind by a jump is dropped.
    private val worker = Queue(1, Dispatchers.Default) { inReach(it, ahead, behind) }
    private val reader = Queue(2, Dispatchers.IO) { inReach(it, ahead, behind) }
    private val fetcher = Queue(2, Dispatchers.IO) { inReach(it, FETCH_ON, FETCH_BACK) }

    /** Whether [page] lies within [on] pages of the reader the way they're going, or [back] the other. */
    private fun inReach(page: Int, on: Int, back: Int) = (page - focus) * heading in -back - 1..on + 1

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

    /** Whether the pages came with the app (otherwise they're fetched as they're read). */
    private var shipped: Boolean? = null
    fun shipped(context: Context): Boolean =
        shipped ?: (context.assets.list("pages")?.size == PAGE_COUNT).also { shipped = it }

    /** Each page's glyph boxes; set by the app at start-up. */
    var glyphs: (Int) -> List<GlyphBox> = { emptyList() }

    /**
     * The page height (glyph units) the reader last asked for; prefetching lays pages out to it.
     * Remembered across launches, so the app can lay out the page it reopens on before it's drawn.
     */
    private var height = PRINTED_HEIGHT

    /** How pages look at night (chosen in the settings). */
    val tone: NightTone get() = Appearance.night.value.tone

    /** A page's night copy, in the night style chosen now: changing it makes new ones. */
    private fun nightKey(page: Int, height: Int) = "$page@$height#${Appearance.night.value}"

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
        return if (night) nights.get(nightKey(page, height)) else day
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
                val loaded = reader.run(page) { runCatching { load(app, page) }.getOrNull() }
                inFlight.remove("$page")
                if (loaded != null) {
                    Log.d("MushafStart", "page $page decoded in ${SystemClock.elapsedRealtime() - started} ms")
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
        val key = nightKey(page, height)
        if (!night || nights.get(key) != null) return
        val day = get(page, height) ?: return
        if (!inFlight.add("night $key")) return
        val tone = tone
        scope.launch {
            val started = SystemClock.elapsedRealtime()
            val image = worker.run(page) {
                runCatching { tone.render(day.image.asAndroidBitmap()).asImageBitmap() }.getOrNull()
            }
            inFlight.remove("night $key")
            if (image != null) {
                Log.d("MushafStart", "page $page night copy in ${SystemClock.elapsedRealtime() - started} ms")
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
            val result = worker.run(page) {
                runCatching { layOut(image, glyphs(page), height) }.getOrElse { LaidPage.plain(image) }
            }
            inFlight.remove(key)
            if (result == null) return@launch
            Log.d("MushafStart", "page $page laid out in ${SystemClock.elapsedRealtime() - started} ms")
            laid.put(key, result)
            _version.value++
            darken(page, height)
        }
    }

    /** Warm the pages a turn in either direction will reveal. */
    fun prefetch(context: Context, around: Int, night: Boolean = this.night) {
        // A turn or two back means reading back; anything else (on, or a jump) means reading on.
        if (around != focus) heading = if (around < focus && focus - around <= 2) -1 else 1
        focus = around
        // Nearest first: the page itself, then the next the way the reader is going, the one
        // behind, and so on outwards.
        val order = listOf(around) + (1..maxOf(ahead, behind)).flatMap { d ->
            listOfNotNull((around + heading * d).takeIf { d <= ahead }, (around - heading * d).takeIf { d <= behind })
        }
        for (p in order) want(context, p, height, night)
        fetchAround(context)
    }

    /**
     * Keep the pages around the reader on the device — further the way they're going — so a turn
     * never waits on the network, even before the whole muṣḥaf is downloaded.
     */
    private fun fetchAround(context: Context) {
        if (shipped(context)) return
        val app = context.applicationContext
        val pages = (1..FETCH_ON).map { focus + heading * it } + (1..FETCH_BACK).map { focus - heading * it }
        for (p in pages) {
            if (p !in 1..PAGE_COUNT || !inFlight.add("file $p")) continue
            scope.launch {
                fetcher.run(p) { runCatching { fetch(app, p) } }
                inFlight.remove("file $p")
            }
        }
    }

    /**
     * At start-up, before any screen is drawn: begin loading and laying out the page the app will
     * open on (at last launch's screen size), then its neighbours.
     */
    fun warm(context: Context, page: Int, night: Boolean, firstHeight: Int) {
        height = context.getSharedPreferences("pages", Context.MODE_PRIVATE).getInt("height", firstHeight)
        // Pages an earlier build downloaded aren't needed once they come with the app.
        if (shipped(context)) {
            val app = context.applicationContext
            scope.launch(Dispatchers.IO) { dir(app).listFiles()?.forEach { it.delete() } }
        }
        want(context, page, height, night)
        prefetch(context, page)
    }

    /** Whether [page] is ready to show as the reader last saw pages (size and day or night). */
    private fun ready(page: Int, night: Boolean) = get(page, height, night) != null

    /**
     * Make [page] ready to show — laid out, and in its night copy at night — before the book opens
     * on it, so the reader never sees it arrive. Gives up after [patience] ms (a page still to be
     * downloaded on a slow connection): the book then opens anyway and the page fades in.
     */
    suspend fun prepare(context: Context, page: Int, night: Boolean, patience: Long = 600) {
        val started = SystemClock.elapsedRealtime()
        prefetch(context, page, night)
        val made = withTimeoutOrNull(patience) { version.first { ready(page, night) } } != null
        Log.d("MushafStart", "page $page ${if (made) "ready" else "not ready yet"} after ${SystemClock.elapsedRealtime() - started} ms")
    }

    /**
     * Heavy work on pages, [slots] at a time on [dispatcher]: whichever page waiting is nearest the
     * one being read goes next, and work on a page no longer [near] it (left behind by a jump) is
     * dropped (null).
     * Called on the main thread, which keeps its bookkeeping.
     */
    private class Queue(
        private val slots: Int,
        private val dispatcher: CoroutineDispatcher,
        private val near: (page: Int) -> Boolean,
    ) {
        private val waiting = ArrayList<Pair<Int, CompletableDeferred<Boolean>>>()
        private var busy = 0

        suspend fun <T> run(page: Int, work: () -> T): T? {
            // The page being read never waits for a slot.
            if (busy < slots || page == focus) busy++
            else if (!CompletableDeferred<Boolean>().also { waiting.add(page to it) }.await()) return null
            try {
                return withContext(dispatcher) { work() }
            } finally {
                busy--
                next()
            }
        }

        /** Hand the free slot to the nearest page waiting; drop those out of reach. */
        private fun next() {
            waiting.removeAll { (page, turn) -> (!near(page)).also { if (it) turn.complete(false) } }
            val nearest = waiting.minByOrNull { abs(it.first - focus) } ?: return
            waiting.remove(nearest)
            busy++
            nearest.second.complete(true)
        }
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
        // Half the original size (most pages are 2360×3764 → 1180×1882), 16-bit: plenty for a phone
        // screen at a quarter of the memory. Shipped pages are made at that size; fetched ones are
        // decoded down to it.
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = requireNotNull(
            if (shipped(context)) context.assets.open("pages/$page.webp").use { BitmapFactory.decodeStream(it, null, options) }
            else BitmapFactory.decodeFile(fetch(context, page).path, options.apply { inSampleSize = 2 })
        )
        _paper.value = bitmap.getPixel(6, 6)
        return bitmap
    }
}
