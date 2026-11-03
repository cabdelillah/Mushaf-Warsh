package com.mushaf.android.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import com.mushaf.android.data.AudioDownloads
import com.mushaf.android.ui.numeral
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.Reciters
import com.mushaf.shared.domain.PlayScope
import com.mushaf.shared.domain.RecitationItem
import com.mushaf.shared.domain.Reciter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.URL

/**
 * The app's side of recitation. The shared core decides *what* to play; this turns it into a Media3
 * queue for [PlaybackService] and reports which āyah is being recited.
 *
 * Every āyah is one queue item, so the highlight simply follows the current item:
 *  - one-file-per-āyah reciters: the āyah's own MP3;
 *  - one-file-per-sūrah reciters (al-Qazābrī…): a clip of the sūrah file, cut from MP3Quran's
 *    āyah timings (an āyah 1 clip starts at 0 to keep the opening istiʿādha / Basmala).
 * Long recitations are queued one sūrah at a time, topped up as playback nears the end.
 */
class RecitationController(private val context: Context, private val sdk: MushafSdk) {

    /** The āyah being recited: which time through it ([repeat]), in which pass of the passage ([round]). */
    data class Playing(val surah: Int, val ayah: Int, val page: Int, val repeat: Int = 1, val round: Int = 1)

    val reciters: List<Reciter> = sdk.reciters()
    val scopes = PlayScope.entries

    private val prefs = context.getSharedPreferences("recitation", Context.MODE_PRIVATE)
    private val _playing = MutableStateFlow<Playing?>(null)
    private val _paused = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)
    private val _reciterId = MutableStateFlow(
        prefs.getString("reciterId", null)?.takeIf { id -> reciters.any { it.id == id } } ?: reciters.first().id,
    )
    private val _scope = MutableStateFlow(prefs.getInt("scope", 0).coerceIn(0, PlayScope.entries.lastIndex))
    private val _repeatEach = MutableStateFlow(prefs.getInt("repeatEach", 1).coerceAtLeast(1))
    private val _rounds = MutableStateFlow(prefs.getInt("rounds", 1).coerceAtLeast(0)) // 0 = nonstop

    val playing: StateFlow<Playing?> = _playing
    val isPaused: StateFlow<Boolean> = _paused
    val error: StateFlow<String?> = _error
    val reciterId: StateFlow<String> = _reciterId
    val scopeIndex: StateFlow<Int> = _scope
    val repeatEach: StateFlow<Int> = _repeatEach
    val rounds: StateFlow<Int> = _rounds

    private val main = MainScope()
    private var controller: MediaController? = null
    private var pending: (() -> Unit)? = null           // what to do once connected
    private var start: Pair<Int, Int>? = null           // where the current recitation began
    private var active: Reciter? = null
    private var round = 0                               // passes of the passage begun so far
    private var restart: Job? = null
    /** What's still to queue, a sūrah at a time; [repeatBefore]: times its first āyah has already played. */
    private class Chunk(val items: List<RecitationItem>, val repeatBefore: Int = 0)
    private val chunks = ArrayDeque<Chunk>()
    private var generation = 0                          // bumped whenever the queue is rebuilt
    private var appending = false
    private val timings = HashMap<String, Map<Int, LongRange>>()
    private val surahNames: Map<Int, String> by lazy { sdk.surahs().associate { it.number to it.nameArabic } }

    val reciter: Reciter get() = Reciters.byId(_reciterId.value)

    init {
        // A recitation Android closed the app on (paused in the background, say) is still there,
        // paused, to resume from where it was.
        saved()?.let { _playing.value = it.now; _paused.value = true }
    }

    /** Connect to the playback service (called when the activity starts). */
    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                // The service went away (Android stopped it): the recitation stays, paused, and
                // resuming connects again and picks up where it was.
                override fun onDisconnected(disconnected: MediaController) {
                    if (controller === disconnected) controller = null
                    if (_playing.value != null) _paused.value = true
                }
            })
            .buildAsync()
        future.addListener({
            connecting = false
            controller = runCatching { future.get() }.getOrNull()?.also { it.addListener(listener) }
            pending?.let { pending = null; it() }
        }, ContextCompat.getMainExecutor(context))
    }
    private var connecting = false

    // MARK: Control

    /** Start reciting at [surah]:[ayah], using the current reciter and repeat settings. */
    fun play(surah: Int, ayah: Int) = play(surah, ayah, again = false)

    /** Recite from [surah]:[ayah] to the end of [scope] — a ḥizb, say — which becomes the setting. */
    fun play(surah: Int, ayah: Int, scope: PlayScope) {
        setScope(scopes.indexOf(scope))
        play(surah, ayah)
    }

    /** [again]: going round once more without stopping, so the passes keep counting. */
    private fun play(surah: Int, ayah: Int, again: Boolean) {
        restart?.cancel()
        val c = controller ?: run { pending = { play(surah, ayah, again) }; connect(); return }
        val r = reciter
        active = r
        start = surah to ayah
        if (!again) round = 0
        _error.value = null
        val list = sdk.playlist(surah, ayah, scopes[_scope.value], r.id, _repeatEach.value, maxOf(_rounds.value, 1))
        chunks.clear()
        chunks.addAll(splitBySurah(list))
        val gen = ++generation
        main.launch {
            val first = chunks.removeFirstOrNull() ?: return@launch
            val items = mediaItems(first, r) ?: return@launch fail()
            if (gen != generation) return@launch
            c.setMediaItems(items)
            c.prepare()
            c.play()
            topUp()
        }
    }

    fun pause() { controller?.pause() }

    /**
     * Carry on. If the player was let go meanwhile (Android closed the app, or stopped its
     * service, while paused), the recitation starts again from where it was.
     */
    fun resume() {
        val c = controller
        if (c != null && c.mediaItemCount > 0) return c.play()
        if (saved() == null) return
        if (c == null) { pending = ::resume; connect(); return }
        main.launch {
            val (items, at) = resumeQueue() ?: return@launch fail()
            c.setMediaItems(items, 0, at)
            c.prepare()
            c.play()
            topUp()
        }
    }

    /**
     * For [PlaybackService]: the interrupted recitation's queue and where in its first item to start,
     * when the notification, lock screen or a headset asks to play after Android closed the app.
     */
    suspend fun resumption(): MediaSession.MediaItemsWithStartPosition? {
        val (items, at) = resumeQueue() ?: return null
        connect()      // so the queue keeps being topped up as it plays
        return MediaSession.MediaItemsWithStartPosition(items, 0, at)
    }

    /**
     * Plan the saved recitation again from where it stood — the same āyah, repeat and pass, with the
     * current settings — and return its first part's items and the position (ms) to start at.
     */
    private suspend fun resumeQueue(): Pair<List<MediaItem>, Long>? {
        val s = saved() ?: return null
        val r = reciter
        val each = _repeatEach.value
        val rounds = maxOf(_rounds.value, 1)
        val now = s.now
        active = r
        start = s.start
        var list = sdk.playlist(s.start.first, s.start.second, scopes[_scope.value], r.id, each, rounds)
        var at = sdk.playlistPosition(list, now.surah, now.ayah, now.repeat, now.round, each, rounds)
        if (at < 0) {
            start = now.surah to now.ayah
            list = sdk.playlist(now.surah, now.ayah, scopes[_scope.value], r.id, each, rounds)
            at = 0
        }
        // The pass it was in is counted again as its first āyah comes round.
        round = if (start == now.surah to now.ayah && now.repeat == 1) now.round - 1 else now.round
        chunks.clear()
        splitBySurah(list.drop(at)).forEachIndexed { i, part ->
            chunks.addLast(if (i == 0) Chunk(part.items, (now.repeat - 1).coerceIn(0, each - 1)) else part)
        }
        generation++
        appending = false
        _error.value = null
        val first = chunks.removeFirstOrNull() ?: return null
        val items = mediaItems(first, r) ?: return null
        _playing.value = now
        return items to s.positionMs
    }

    // Where a recitation stands, kept so it can resume even after Android has closed the app.

    private class Saved(val now: Playing, val start: Pair<Int, Int>, val positionMs: Long)

    private fun save(now: Playing) {
        val from = start ?: (now.surah to now.ayah)
        prefs.edit()
            .putString("resume", listOf(now.surah, now.ayah, now.page, now.repeat, now.round, from.first, from.second).joinToString(":"))
            .putLong("resumeMs", 0)
            .apply()
    }

    private fun savePosition() {
        val c = controller ?: return
        if (prefs.contains("resume")) prefs.edit().putLong("resumeMs", c.currentPosition.coerceAtLeast(0)).apply()
    }

    private fun forget() = prefs.edit().remove("resume").remove("resumeMs").apply()

    private fun saved(): Saved? {
        val f = prefs.getString("resume", null)?.split(":")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 7 } ?: return null
        return Saved(Playing(f[0], f[1], f[2], f[3], f[4]), f[5] to f[6], prefs.getLong("resumeMs", 0))
    }
    fun togglePause() { if (_paused.value) resume() else pause() }
    fun next() { controller?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem() }

    fun previous() {
        val c = controller ?: return
        if (c.currentMediaItemIndex > 0) c.seekTo(c.currentMediaItemIndex - 1, 0) else c.seekTo(0)
    }

    fun stop() {
        restart?.cancel()
        controller?.run { stop(); clearMediaItems() }
        forget()
        chunks.clear()
        _playing.value = null
        _paused.value = false
    }

    fun clearError() { _error.value = null }

    /** A new voice: start the āyah being recited again, in it. */
    fun setReciter(id: String) = update(_reciterId, id, restartAyah = true) { putString("reciterId", it) }
    fun setScope(i: Int) = update(_scope, i.coerceIn(0, scopes.lastIndex)) { putInt("scope", it) }
    fun setRepeatEach(n: Int) = update(_repeatEach, n.coerceAtLeast(1)) { putInt("repeatEach", it) }
    fun setRounds(n: Int) = update(_rounds, n.coerceAtLeast(0)) { putInt("rounds", it) }

    /**
     * Save a setting; if reciting, apply it once the settings have stopped changing for a moment.
     * The āyah being recited carries on undisturbed — only what follows it is replanned — unless
     * [restartAyah] (a new reciter).
     */
    private fun <T> update(
        flow: MutableStateFlow<T>, value: T, restartAyah: Boolean = false,
        save: android.content.SharedPreferences.Editor.(T) -> Unit,
    ) {
        if (flow.value == value) return
        flow.value = value
        prefs.edit().apply { save(value) }.apply()
        if (_playing.value == null) return
        restart?.cancel()
        restart = main.launch {
            delay(400)
            val now = _playing.value ?: return@launch
            if (restartAyah) play(now.surah, now.ayah) else replan(now)
        }
    }

    /**
     * New repeat or range settings mid-recitation: keep the item playing, and requeue what comes
     * after it from the same place in the new plan — the same āyah's next repeat, the same pass.
     * If the āyah isn't in the new passage (the range shrank past it), the passage starts here.
     */
    private fun replan(now: Playing) {
        val c = controller ?: return
        val r = active ?: return
        val each = _repeatEach.value
        val rounds = maxOf(_rounds.value, 1)
        val from = start ?: (now.surah to now.ayah)
        var list = sdk.playlist(from.first, from.second, scopes[_scope.value], r.id, each, rounds)
        var at = sdk.playlistPosition(list, now.surah, now.ayah, now.repeat, now.round, each, rounds)
        if (at < 0) {
            list = sdk.playlist(now.surah, now.ayah, scopes[_scope.value], r.id, each, rounds)
            at = now.repeat.coerceIn(1, each) - 1
            start = now.surah to now.ayah
            round = 1
        }
        generation++
        appending = false
        val next = c.currentMediaItemIndex + 1
        if (next < c.mediaItemCount) c.removeMediaItems(next, c.mediaItemCount)
        val rest = list.drop(at + 1)
        chunks.clear()
        val parts = splitBySurah(rest)
        // The first part may carry on this āyah's repeats: number them on from where it is.
        parts.forEachIndexed { i, part ->
            val continues = i == 0 && part.items.first().let { it.surah == now.surah && it.ayah == now.ayah }
            chunks.addLast(if (continues) Chunk(part.items, now.repeat.coerceIn(1, each)) else part)
        }
        topUp()
    }

    // MARK: Queue

    private fun splitBySurah(list: List<RecitationItem>): List<Chunk> {
        val out = mutableListOf<MutableList<RecitationItem>>()
        for (item in list) {
            val last = out.lastOrNull()
            if (last != null && last.last().surah == item.surah) last.add(item) else out.add(mutableListOf(item))
        }
        return out.map { Chunk(it) }
    }

    /** Queue the next sūrah's āyāt when only a couple remain, so long recitations never run dry. */
    private fun topUp() {
        val c = controller ?: return
        val r = active ?: return
        if (appending || chunks.isEmpty() || c.mediaItemCount - c.currentMediaItemIndex > 3) return
        appending = true
        val gen = generation
        main.launch {
            val items = chunks.removeFirstOrNull()?.let { mediaItems(it, r) }
            if (gen != generation) return@launch        // the queue was rebuilt meanwhile
            appending = false
            if (items == null) return@launch
            val endedBefore = c.playbackState == Player.STATE_ENDED
            val firstNew = c.mediaItemCount
            c.addMediaItems(items)
            if (endedBefore) { c.seekTo(firstNew, 0); c.prepare(); c.play() }
            topUp()
        }
    }

    private suspend fun mediaItems(part: Chunk, r: Reciter): List<MediaItem>? {
        val chunk = part.items
        val spans = if (r.isTimed) timingsFor(r, chunk.first().surah) ?: return null else null
        var repeat = part.repeatBefore
        return chunk.mapIndexed { i, it ->
            val previous = chunk.getOrNull(i - 1)
            repeat = if (i == 0 || (previous != null && previous.surah == it.surah && previous.ayah == it.ayah)) repeat + 1 else 1
            // A downloaded recitation plays from the device.
            val uri = AudioDownloads.local(context, r.id, it.url)?.let(Uri::fromFile) ?: Uri.parse(it.url)
            val builder = MediaItem.Builder()
                .setMediaId("${it.surah}:${it.ayah}:${it.page}:$repeat")
                .setUri(uri)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("سورة ${surahNames[it.surah] ?: ""} — الآية ${numeral(it.ayah)}")
                        .setArtist(r.nameArabic)
                        .setAlbumTitle("مصحف ورش")
                        .build(),
                )
            if (spans != null) {
                val span = spans[it.ayah] ?: return null
                builder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(if (it.ayah == 1) 0 else span.first)
                        .setEndPositionMs(span.last)
                        .build(),
                )
            }
            builder.build()
        }
    }

    /** MP3Quran āyah timings for one sūrah: āyah → start..end (ms). Fetched once per sūrah. */
    private suspend fun timingsFor(r: Reciter, surah: Int): Map<Int, LongRange>? {
        val key = "${r.id}/$surah"
        timings[key]?.let { return it }
        // Kept on the device after the first fetch.
        val file = File(context.filesDir, "timings/${r.id}-$surah.json")
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val text = if (file.exists()) file.readText() else URL(r.timingUrl(surah)).readText().also {
                    file.parentFile?.mkdirs()
                    file.writeText(it)
                }
                val rows = JSONArray(text)
                (0 until rows.length()).associate { i ->
                    val row = rows.getJSONObject(i)
                    row.getInt("ayah") to (row.getLong("start_time")..row.getLong("end_time"))
                }
            }.getOrNull()
        } ?: return null
        timings[key] = parsed
        return parsed
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _playing.value = mediaItem?.mediaId?.split(":")?.mapNotNull { it.toIntOrNull() }
                ?.takeIf { it.size == 4 }?.let { (s, a, p, k) ->
                    if (start == s to a && k == 1 && reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) round++
                    Playing(s, a, p, k, round.coerceAtLeast(1))
                }
            _playing.value?.let(::save)
            topUp()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _paused.value = !playWhenReady && _playing.value != null
            if (!playWhenReady) savePosition()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_ENDED || chunks.isNotEmpty() || appending) return
            val s = start
            if (_rounds.value == 0 && s != null) play(s.first, s.second, again = true) else stop()  // nonstop: go round again
        }

        override fun onPlayerError(error: PlaybackException) = fail()
    }

    private fun fail() {
        _error.value = "تعذّر تشغيل التلاوة — تحقّق من الاتصال بالإنترنت."
        stop()
    }
}
