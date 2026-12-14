package com.mushaf.desktop.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.mushaf.shared.domain.Reciter
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

/**
 * Reciter portraits: a photo shipped with the app as `reciters/<id>.jpg` if there is one, else the
 * reciter's [Reciter.photo] downloaded once and kept. Reciters with neither have none.
 */
object ReciterPhotos {
    private val memory = HashMap<String, ImageBitmap>()
    private val tried = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun get(reciter: Reciter): ImageBitmap? = memory[reciter.id]

    fun want(reciter: Reciter) {
        if (!tried.add(reciter.id)) return
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { load(reciter) }.getOrNull() }
                ?: return@launch run { tried.remove(reciter.id) }
            memory[reciter.id] = Image.makeFromEncoded(bytes).toComposeImageBitmap()
            _version.value++
        }
    }

    private fun load(reciter: Reciter): ByteArray? {
        File(Paths.content, "reciters/${reciter.id}.jpg").takeIf { it.exists() }?.let { return it.readBytes() }
        val photo = reciter.photo ?: return null
        val file = File(Paths.data, "reciters/${reciter.id}")
        if (!file.exists()) {
            file.parentFile.mkdirs()
            val connection = URI(photo.url).toURL().openConnection() as HttpURLConnection
            // Wikimedia turns away requests without a descriptive User-Agent.
            connection.setRequestProperty("User-Agent", "MushafWarsh/1.0 (desktop)")
            connection.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        return file.readBytes()
    }
}
