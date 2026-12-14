package com.mushaf.desktop.audio

import com.mushaf.desktop.data.Paths
import com.mushaf.desktop.ui.numeral
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.Reciters
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.RecitationItem
import com.mushaf.shared.domain.Reciter
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.prefs.Preferences
import javazoom.jl.decoder.Bitstream
import javazoom.jl.decoder.Decoder
import javazoom.jl.decoder.SampleBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Recitation on the desktop: the shared core decides *what* to play ([MushafSdk.playlist]); this plays
 * it, one āyah after another, and reports which is being recited. Files are kept on disk once heard
 * (a repeat, or a recitation heard again, plays from there):
 *  - one-file-per-āyah reciters: the āyah's own MP3;
 *  - one-file-per-sūrah reciters (al-Qazābrī…): the stretch of the sūrah's file MP3Quran's timings give.
 * The sound goes on unbroken from one āyah to the next: the output stays open, and a sūrah's file is
 * read straight on rather than opened again for each āyah. Pausing holds the very spot; carrying on
 * picks up there. Whatever was playing has stopped before anything new begins.
 */
class RecitationController(private val sdk: MushafSdk) {

    /** The āyah being recited: which time through it ([repeat]), in which pass of the passage ([round]). */
    data class Playing(val surah: Int, val ayah: Int, val page: Int, val repeat: Int = 1, val round: Int = 1)

    val reciters: List<Reciter> = sdk.reciters()
    val scopes = PlayScope.entries

    private val prefs = Preferences.userRoot().node("mushafwarsh/recitation")
    private val _playing = MutableStateFlow<Playing?>(null)
    private val _paused = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)
    private val _reciterId = MutableStateFlow(
        prefs.get("reciterId", null)?.takeIf { id -> reciters.any { it.id == id } } ?: reciters.first().id,
    )
    private val _scope = MutableStateFlow(prefs.getInt("scope", 0).coerceIn(0, PlayScope.entries.lastIndex))
    private val _repeatEach = MutableStateFlow(prefs.getInt("repeatEach", 1).coerceAtLeast(1))
    private val _rounds = MutableStateFlow(prefs.getInt("rounds", 1).coerceAtLeast(0))   // 0 = nonstop

    val playing: StateFlow<Playing?> = _playing
    val isPaused: StateFlow<Boolean> = _paused
    val error: StateFlow<String?> = _error
    val reciterId: StateFlow<String> = _reciterId
    val scopeIndex: StateFlow<Int> = _scope
    val repeatEach: StateFlow<Int> = _repeatEach
    val rounds: StateFlow<Int> = _rounds

    val reciter: Reciter get() = Reciters.byId(_reciterId.value)

    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var items: List<RecitationItem> = emptyList()
    private var index = 0
    private var start: Pair<Int, Int>? = null
    private val timings = HashMap<String, Map<Int, LongRange>>()
    private val frameMs = HashMap<String, Float>()

    // Only the playing coroutine touches these: the file being read, how far into it, and the sound out.
    private var source: Source? = null
    private var device: Out? = null
    private val decoder = Decoder()
    /** Where a pause stopped, as last heard: the frame to carry on from. Set by the playing side. */
    private var pausedAt: Int? = null
    /** The frame the āyah now starting begins from, if not its own start (carrying on after a pause). */
    private var resumeAt: Int? = null

    // MARK: Control

    /** Start reciting at [surah]:[ayah], using the current reciter and repeat settings. */
    fun play(surah: Int, ayah: Int) {
        start = surah to ayah
        items = plan(surah, ayah)
        index = 0
        run()
    }

    /** Recite from [surah]:[ayah] to the end of [scope] — a ḥizb, say — which becomes the setting. */
    fun play(surah: Int, ayah: Int, scope: PlayScope) {
        setScope(scopes.indexOf(scope))
        play(surah, ayah)
    }

    fun pause() {
        if (_playing.value == null || _paused.value) return
        _paused.value = true
        halt()
    }

    fun resume() {
        if (_playing.value == null) return
        run(resume = true)
    }

    fun togglePause() { if (_paused.value) resume() else pause() }

    fun next() {
        if (index + 1 >= items.size) return
        index++
        run()
    }

    fun previous() {
        index = (index - 1).coerceAtLeast(0)
        run()
    }

    fun stop() {
        halt()
        _playing.value = null
        _paused.value = false
        // Let go of the file and the sound output once the playing coroutine has finished with them; a
        // recitation started next waits for this.
        val last = job
        job = io.launch { last?.join(); closeAll() }
    }

    fun clearError() { _error.value = null }

    fun setReciter(id: String) = update(_reciterId, id) { prefs.put("reciterId", it) }
    fun setScope(i: Int) = update(_scope, i.coerceIn(0, scopes.lastIndex)) { prefs.putInt("scope", it) }
    fun setRepeatEach(n: Int) = update(_repeatEach, n.coerceAtLeast(1)) { prefs.putInt("repeatEach", it) }
    fun setRounds(n: Int) = update(_rounds, n.coerceAtLeast(0)) { prefs.putInt("rounds", it) }

    /** Save a setting; while reciting, carry on from the same āyah under it. */
    private fun <T> update(flow: MutableStateFlow<T>, value: T, save: (T) -> Unit) {
        if (flow.value == value) return
        flow.value = value
        save(value)
        val now = _playing.value ?: return
        val from = start ?: (now.surah to now.ayah)
        items = plan(from.first, from.second)
        val at = sdk.playlistPosition(items, now.surah, now.ayah, now.repeat, now.round, _repeatEach.value, maxOf(_rounds.value, 1))
        if (at >= 0) index = at else { start = now.surah to now.ayah; items = plan(now.surah, now.ayah); index = 0 }
        if (!_paused.value) run()
    }

    private fun plan(surah: Int, ayah: Int): List<RecitationItem> =
        sdk.playlist(surah, ayah, scopes[_scope.value], _reciterId.value, _repeatEach.value, maxOf(_rounds.value, 1))

    // MARK: Playing

    /** Stop playing now. The next start waits for this one to have stopped, so two never sound together. */
    private fun halt() {
        job?.cancel()
    }

    private fun run(resume: Boolean = false) {
        val previous = job
        previous?.cancel()
        _paused.value = false
        _error.value = null
        val r = reciter
        job = io.launch {
            previous?.join()
            resumeAt = if (resume) pausedAt else null
            pausedAt = null
            while (isActive && index < items.size) {
                val item = items[index]
                _playing.value = Playing(item.surah, item.ayah, item.page, repeatOf(index), roundOf(index))
                prefetch(r, index + 1)
                val ok = runCatching { recite(r, item) }
                if (!isActive) return@launch                      // paused, stopped, or moved on
                if (ok.isFailure) {
                    if (ok.exceptionOrNull() is CancellationException) return@launch
                    _error.value = "تعذّر تشغيل التلاوة — تحقّق من الاتصال بالإنترنت."
                    closeAll()
                    withContext(Dispatchers.Main) { stop() }
                    return@launch
                }
                resumeAt = null
                index++
                if (index >= items.size && _rounds.value == 0) index = 0     // nonstop: round again
            }
            if (isActive) {
                device?.flush()                                   // let the last āyah's end be heard
                closeAll()
                withContext(Dispatchers.Main) { stop() }
            }
        }
    }

    /** Which time through its āyah item [i] is, and which pass of the passage. */
    private fun repeatOf(i: Int): Int {
        var n = 1
        var j = i
        while (j > 0 && items[j - 1].surah == items[i].surah && items[j - 1].ayah == items[i].ayah) { n++; j-- }
        return n
    }

    private fun roundOf(i: Int): Int = i / maxOf(items.size / maxOf(_rounds.value, 1), 1) + 1

    /** Fetch the next āyah's file while this one plays, so there's no wait between them. */
    private fun prefetch(r: Reciter, i: Int) {
        val next = items.getOrNull(i) ?: return
        if (r.isTimed) return                                    // the sūrah's file is already here
        io.launch { runCatching { cached(r, next.url) } }
    }

    /**
     * Play [item] to its end: its own file, or its stretch of the sūrah's file. Suspends until done.
     * A sūrah's file not yet on disk (tens of megabytes) isn't waited for: the stretch is streamed from
     * where it lies in the file on the server, while the whole file comes down in the background.
     */
    private suspend fun recite(r: Reciter, item: RecitationItem) {
        if (!r.isTimed) {
            val file = cached(r, item.url)
            return playFrames(file.path, resumeAt ?: 0, Int.MAX_VALUE, frameMs.getOrPut(file.path) { msPerFrame(file) }) { Source.local(file) }
        }
        val span = timingsFor(r, item.surah)[item.ayah] ?: error("no timing for ${item.surah}:${item.ayah}")
        val file = fileFor(r, item.url)
        val remote = if (file.exists()) null else layout(item.url)
        if (!file.exists() && remote == null) cached(r, item.url)          // can't stream it: fetch it first
        val ms = remote?.ms ?: frameMs.getOrPut(file.path) { msPerFrame(file) }
        if (remote != null) downloadLater(r, item.url)
        val from = if (item.ayah == 1) 0 else (span.first / ms).toInt()   // āyah 1 keeps the opening istiʿādha / Basmala
        playFrames(file.path, resumeAt ?: from, (span.last / ms).toInt(), ms, remote != null) { at ->
            if (remote == null) Source.local(file)
            else Source(file.path, range(item.url, remote.start + (at * remote.bytesPerFrame).toLong()), at, remote = true)
        }
    }

    /**
     * Sound frames [from]..[to] of the file [key], opened by [open] at a frame. Reading on from where
     * the last āyah ended needs no seeking; anywhere else, a file on disk is read again up to [from]
     * (frame headers only — quick), and one on the server is asked for from there.
     */
    private suspend fun playFrames(
        key: String, from: Int, to: Int, ms: Float, streamed: Boolean = false, open: (Int) -> Source,
    ) = coroutineScope {
        var src = source
        // Within a couple of frames of where the last āyah stopped counts as reading straight on; a
        // stream a little behind reads on to it, rather than asking the server again.
        val readOn = src != null && src.key == key && src.frame <= from + 2 &&
            (!src.remote || from - src.frame < 400)
        if (!readOn) {
            src?.close()
            src = open(if (streamed) from else 0)
            source = src
        }
        src!!
        while (src.frame < from) {
            ensureActive()
            if (!src.skip()) return@coroutineScope
        }
        while (src.frame <= to) {
            if (!isActive) {
                // Stopped (a pause, the next āyah, stop): silence now, and note the frame last heard,
                // which is behind the frames read by what the output still held.
                val out = device
                val unheard = if (out == null) 0 else maxOf(0, out.frames - (out.heardMs() / ms).toInt())
                pausedAt = maxOf(from, src.frame - unheard)
                out?.close(); device = null
                return@coroutineScope
            }
            val header = src.bitstream.readFrame() ?: break
            val samples = decoder.decodeFrame(header, src.bitstream) as SampleBuffer
            src.bitstream.closeFrame()
            src.frame++
            val out = device?.takeIf { it.fits(samples) } ?: run {
                device?.close()
                Out(samples.sampleFrequency, samples.channelCount).also { device = it }
            }
            out.write(samples)
        }
        ensureActive()
    }

    /**
     * The sound output: a quarter of a second held ahead, so a pause or the next āyah is heard at once
     * and the āyah shown is the one heard. [frames] counts the MP3 frames written to it.
     */
    private class Out(val rate: Int, val channels: Int) {
        private val format = AudioFormat(rate.toFloat(), 16, channels, true, false)
        private val line: SourceDataLine = AudioSystem.getSourceDataLine(format).apply {
            open(format, rate * channels * 2 / 4)
            start()
        }
        private var bytes = ByteArray(0)
        var frames = 0
        fun fits(s: SampleBuffer) = s.sampleFrequency == rate && s.channelCount == channels
        fun write(s: SampleBuffer) {
            val n = s.bufferLength
            if (bytes.size < n * 2) bytes = ByteArray(n * 2)
            val b = s.buffer
            for (i in 0 until n) { val v = b[i].toInt(); bytes[2 * i] = v.toByte(); bytes[2 * i + 1] = (v shr 8).toByte() }
            line.write(bytes, 0, n * 2)
            frames++
        }
        fun heardMs(): Long = line.microsecondPosition / 1000
        fun flush() = line.drain()
        fun close() { line.stop(); line.flush(); line.close() }
    }

    /** Close the file and the sound output (on the playing side, once playing has stopped). */
    private fun closeAll() {
        source?.close(); source = null
        device?.close(); device = null
    }

    /** An MP3 being read, from disk or the server ([remote]): [frame] is the next frame to come. */
    private class Source(val key: String, input: java.io.InputStream, var frame: Int, val remote: Boolean = false) {
        val bitstream = Bitstream(BufferedInputStream(input, 1 shl 16))
        companion object {
            fun local(file: File) = Source(file.path, file.inputStream(), 0)
        }
        fun skip(): Boolean {
            bitstream.readFrame() ?: return false
            bitstream.closeFrame()
            frame++
            return true
        }
        fun close() { runCatching { bitstream.close() } }
    }

    private fun msPerFrame(file: File): Float = BufferedInputStream(file.inputStream()).use { input ->
        val stream = Bitstream(input)
        try { stream.readFrame()?.ms_per_frame() ?: 26.12f } finally { stream.close() }
    }

    private fun fileFor(r: Reciter, url: String) = File(Paths.data, "recitations/${r.id}/${url.substringAfterLast('/')}")

    /** The file at [url], kept on disk the first time; one download of a file at a time. */
    private fun cached(r: Reciter, url: String): File {
        val file = fileFor(r, url)
        synchronized(file.path.intern()) {
            if (!file.exists()) {
                file.parentFile.mkdirs()
                val part = File(file.path + ".part")
                open(url).use { input -> part.outputStream().use { input.copyTo(it) } }
                part.renameTo(file)
            }
        }
        return file
    }

    private val downloading = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Bring a sūrah's file down in the background, for the next time it's heard. */
    private fun downloadLater(r: Reciter, url: String) {
        if (!downloading.add(url)) return
        io.launch { try { runCatching { cached(r, url) } } finally { downloading.remove(url) } }
    }

    /**
     * Where the frames lie in a constant-bitrate MP3 on the server: after its tag, so many bytes each.
     * Null when it can't be streamed that way (a variable bitrate, a server that won't send part of it).
     */
    private class Layout(val start: Long, val bytesPerFrame: Double, val ms: Float)
    private val layouts = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<Layout>>()

    private fun layout(url: String): Layout? = layouts.getOrPut(url) {
        java.util.Optional.ofNullable(runCatching {
            val head = range(url, 0, 9).use { it.readNBytes(10) }
            var start = 0L
            if (head.size == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                val size = (6..9).fold(0L) { acc, i -> (acc shl 7) or (head[i].toLong() and 0x7f) }
                start = 10 + size + (if (head[5].toInt() and 0x10 != 0) 10 else 0)
            }
            range(url, start, start + 16383).use { input ->
                val stream = Bitstream(BufferedInputStream(input))
                val h = stream.readFrame()
                if (h == null || h.vbr()) null
                else Layout(start, h.bitrate() / 8.0 * h.ms_per_frame() / 1000.0, h.ms_per_frame())
            }
        }.getOrNull())
    }.orElse(null)

    /** Part of the file at [url], from byte [from] (to [to]); fails if the server sends all of it instead. */
    private fun range(url: String, from: Long, to: Long? = null): java.io.InputStream {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "MushafWarsh/1.0 (desktop)")
        c.setRequestProperty("Range", "bytes=$from-${to ?: ""}")
        c.connectTimeout = 15000
        c.readTimeout = 30000
        if (c.responseCode != 206) { c.disconnect(); error("no partial content from the server") }
        return c.inputStream
    }

    private fun open(url: String) = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "MushafWarsh/1.0 (desktop)")
        connectTimeout = 15000
        readTimeout = 30000
    }.inputStream

    /** MP3Quran's āyah timings for one sūrah: āyah → start..end (ms). Kept on disk after the first fetch. */
    private fun timingsFor(r: Reciter, surah: Int): Map<Int, LongRange> = timings.getOrPut("${r.id}/$surah") {
        val file = File(Paths.data, "timings/${r.id}-$surah.json")
        val text = if (file.exists()) file.readText() else open(r.timingUrl(surah)).bufferedReader().readText().also {
            file.parentFile.mkdirs()
            file.writeText(it)
        }
        // [{"ayah":1,"start_time":0,"end_time":6150, ...}, ...]
        Regex("""\{[^}]*\}""").findAll(text).mapNotNull { m ->
            fun field(name: String) = Regex("\"$name\"\\s*:\\s*(-?\\d+)").find(m.value)?.groupValues?.get(1)?.toLong()
            val ayah = field("ayah") ?: return@mapNotNull null
            val from = field("start_time") ?: return@mapNotNull null
            val to = field("end_time") ?: return@mapNotNull null
            ayah.toInt() to (from..to)
        }.toMap()
    }

    /** "سورة البقرة — الآية ٢٥٥", for the window title while reciting. */
    fun describe(now: Playing): String {
        val name = sdk.surahs().firstOrNull { it.number == now.surah }?.nameArabic ?: ""
        return "سورة $name — الآية ${numeral(now.ayah)}"
    }
}
