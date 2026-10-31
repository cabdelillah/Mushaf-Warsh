package com.mushaf.shared.data

import platform.Foundation.NSBundle
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

actual class ResourceReader {
    @OptIn(kotlinx.cinterop.BetaInteropApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)
    actual fun readText(name: String): String? {
        val dot = name.lastIndexOf('.')
        val base = if (dot >= 0) name.substring(0, dot) else name
        val ext = if (dot >= 0) name.substring(dot + 1) else ""
        val path = NSBundle.mainBundle.pathForResource(base, ext) ?: return null
        return NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
    }
}
