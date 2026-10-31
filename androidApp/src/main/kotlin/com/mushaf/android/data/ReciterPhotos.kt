package com.mushaf.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mushaf.shared.domain.Reciter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reciter portraits: a photo bundled as `assets/reciters/<id>.jpg` if there is one, else the
 * reciter's [Reciter.photo] downloaded once to the cache folder. Reciters with neither have none.
 */
object ReciterPhotos {
    private val memory = HashMap<String, ImageBitmap>()
    private val tried = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _version = MutableStateFlow(0)
    /** Bumps whenever a portrait finishes loading. */
    val version: StateFlow<Int> = _version

    fun get(reciter: Reciter): ImageBitmap? = memory[reciter.id]

    fun want(context: Context, reciter: Reciter) {
        if (!tried.add(reciter.id)) return
        val app = context.applicationContext
        scope.launch {
            val image = withContext(Dispatchers.IO) { runCatching { load(app, reciter) }.getOrNull() }
                ?: return@launch run { tried.remove(reciter.id) }      // offline, say: try again next time
            memory[reciter.id] = image.asImageBitmap()
            _version.value++
        }
    }

    private fun load(context: Context, reciter: Reciter): Bitmap? {
        runCatching { context.assets.open("reciters/${reciter.id}.jpg") }.getOrNull()?.use { return BitmapFactory.decodeStream(it) }
        val photo = reciter.photo ?: return null
        val file = File(context.cacheDir, "reciters/${reciter.id}")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            val connection = URL(photo.url).openConnection() as HttpURLConnection
            // Wikimedia turns away requests without a descriptive User-Agent.
            connection.setRequestProperty("User-Agent", "Mushaf/0.1 (Android; personal dev build)")
            val partial = File(file.path + ".part")
            connection.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
            partial.renameTo(file)
        }
        return BitmapFactory.decodeFile(file.path)
    }
}
