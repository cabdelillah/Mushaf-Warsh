package com.mushaf.shared.data

import android.content.Context

actual class ResourceReader(private val context: Context) {
    actual fun readText(name: String): String? = try {
        context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Exception) {
        null
    }
}
