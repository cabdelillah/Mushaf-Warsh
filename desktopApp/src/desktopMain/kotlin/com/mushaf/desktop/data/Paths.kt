package com.mushaf.desktop.data

import java.io.File

/** Where the app finds its content and keeps its own data. */
object Paths {
    private val os = System.getProperty("os.name").lowercase()

    /**
     * The content shipped beside the program: the Qur'an text and data, the Warsh font, the pages,
     * the reciters' photos (build.gradle.kts gathers it). Run from the project, it's the build folder.
     */
    val content: File = System.getProperty("compose.application.resources.dir")?.let(::File)
        ?.takeIf { File(it, "quran-warsh.txt").exists() }
        ?: File("build/app-content/common")

    /** The app's own data: the databases, saved settings, downloaded recitations. */
    val data: File = when {
        "win" in os -> File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MushafWarsh")
        "mac" in os -> File(System.getProperty("user.home"), "Library/Application Support/MushafWarsh")
        else -> File(System.getProperty("user.home"), ".local/share/MushafWarsh")
    }.apply { mkdirs() }
}
