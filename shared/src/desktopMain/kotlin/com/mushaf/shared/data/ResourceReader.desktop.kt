package com.mushaf.shared.data

import java.io.File

/** Reads a bundled text file (UTF-8) from the app's resource folder [dir], or null if absent. */
actual class ResourceReader(private val dir: File) {
    actual fun readText(name: String): String? =
        File(dir, name).takeIf { it.isFile }?.readText(Charsets.UTF_8)
}
