package com.mushaf.android.data

import android.content.Context
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.Reciters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** How far along something on the downloads screen is. */
data class Progress(val done: Int, val total: Int, val running: Boolean = false) {
    val complete get() = total > 0 && done >= total
}

/** Fetch [url] into [file], whole or not at all. */
internal fun fetchTo(url: String, file: File) {
    file.parentFile?.mkdirs()
    val partial = File(file.path + ".${Thread.currentThread().id}.part")
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.setRequestProperty("User-Agent", "Mushaf/0.1 (Android; personal dev build)")
    connection.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
    partial.renameTo(file)
}

/**
 * Reciters' audio kept on the device, a reciter at a time: every āyah (or sūrah file and its
 * timings, for a timed reciter) in `files/recitations/<reciter>/`. The player prefers these.
 */
object AudioDownloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val jobs = HashMap<String, Job>()
    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> = _progress

    private fun dir(context: Context, reciterId: String) = File(context.filesDir, "recitations/$reciterId")

    /** The file a downloaded [url] of [reciterId] lives in. */
    fun file(context: Context, reciterId: String, url: String) = File(dir(context, reciterId), url.substringAfterLast('/'))

    /** The downloaded copy of [url], if there is one. */
    fun local(context: Context, reciterId: String, url: String): File? = file(context, reciterId, url).takeIf { it.exists() }

    /** Count what's on the device for each reciter. */
    fun refresh(context: Context, sdk: MushafSdk) {
        val app = context.applicationContext
        scope.launch {
            val counts = withContext(Dispatchers.IO) {
                Reciters.all.associate { r ->
                    val files = sdk.audioFiles(r.id)
                    r.id to Progress(files.count { file(app, r.id, it).exists() }, files.size, jobs[r.id]?.isActive == true)
                }
            }
            _progress.value = counts
        }
    }

    fun start(context: Context, sdk: MushafSdk, reciterId: String) {
        if (jobs[reciterId]?.isActive == true) return
        val app = context.applicationContext
        val reciter = Reciters.byId(reciterId)
        jobs[reciterId] = scope.launch {
            val files = withContext(Dispatchers.IO) { sdk.audioFiles(reciterId) }
            val missing = files.filter { !file(app, reciterId, it).exists() }.toMutableList()
            set(reciterId, Progress(files.size - missing.size, files.size, running = true))
            try {
                withContext(Dispatchers.IO) {
                    if (reciter.isTimed) {
                        // A timed reciter's āyah timings, alongside its sūrah files.
                        for (s in 1..114) {
                            val t = File(app.filesDir, "timings/${reciter.id}-$s.json")
                            if (!t.exists()) runCatching { fetchTo(reciter.timingUrl(s), t) }
                        }
                    }
                    coroutineScope {
                        repeat(4) {
                            launch {
                                while (isActive) {
                                    val url = synchronized(missing) { missing.removeFirstOrNull() } ?: break
                                    if (runCatching { fetchTo(url, file(app, reciterId, url)) }.isSuccess) {
                                        _progress.update { all ->
                                            val p = all[reciterId] ?: return@update all
                                            all + (reciterId to p.copy(done = p.done + 1))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                _progress.update { all -> all[reciterId]?.let { all + (reciterId to it.copy(running = false)) } ?: all }
            }
        }
    }

    fun stop(reciterId: String) { jobs[reciterId]?.cancel() }

    fun delete(context: Context, reciterId: String) {
        stop(reciterId)
        dir(context.applicationContext, reciterId).deleteRecursively()
        _progress.update { all -> all[reciterId]?.let { all + (reciterId to it.copy(done = 0, running = false)) } ?: all }
    }

    private fun set(id: String, p: Progress) = _progress.update { it + (id to p) }
}

/** Tafāsīr downloaded on request: fetched, stored in the database (MushafSdk), file discarded. */
object TafsirDownloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _installed = MutableStateFlow<Set<String>>(emptySet())
    /** Ids of the tafāsīr on the device. */
    val installed: StateFlow<Set<String>> = _installed
    private val _working = MutableStateFlow<Set<String>>(emptySet())
    /** Ids being downloaded or stored right now. */
    val working: StateFlow<Set<String>> = _working
    private val _failed = MutableStateFlow<String?>(null)
    val failed: StateFlow<String?> = _failed

    fun refresh(sdk: MushafSdk) {
        scope.launch { _installed.value = withContext(Dispatchers.IO) { sdk.installedTafsirs() } }
    }

    fun download(context: Context, sdk: MushafSdk, id: String) {
        val source = sdk.tafsirSources().firstOrNull { it.id == id } ?: return
        if (source.bundled || id in _working.value) return
        val app = context.applicationContext
        _working.update { it + id }
        _failed.value = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(app.cacheDir, "tafsir-$id.json")
                    fetchTo(source.url, file)
                    sdk.importTafsir(id, file.readText().removePrefix("﻿")).also { file.delete() }
                }.isSuccess
            }
            _working.update { it - id }
            if (!ok) _failed.value = source.nameArabic
            refresh(sdk)
        }
    }

    fun delete(sdk: MushafSdk, id: String) {
        scope.launch {
            withContext(Dispatchers.IO) { sdk.removeTafsir(id) }
            refresh(sdk)
        }
    }
}
