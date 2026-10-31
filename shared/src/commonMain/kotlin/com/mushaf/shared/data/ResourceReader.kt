package com.mushaf.shared.data

/**
 * Reads a bundled text resource (UTF-8) by file name, or null if absent.
 *   - Android: from `assets/` (needs a Context).
 *   - Apple:   from the app's main bundle.
 */
expect class ResourceReader {
    fun readText(name: String): String?
}
