package com.mushaf.android.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** Recitation audio kept on the device (up to 1 GB, least recently heard dropped first). */
@OptIn(UnstableApi::class)
object AudioCache {
    private var cache: SimpleCache? = null

    @Synchronized
    fun get(context: Context): SimpleCache = cache ?: SimpleCache(
        File(context.filesDir, "audio"),
        LeastRecentlyUsedCacheEvictor(1L shl 30),
        StandaloneDatabaseProvider(context),
    ).also { cache = it }
}
