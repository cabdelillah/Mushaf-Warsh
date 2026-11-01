package com.mushaf.android

import android.app.Application
import android.content.res.Configuration
import com.mushaf.android.audio.RecitationController
import android.os.SystemClock
import android.util.Log
import com.mushaf.android.data.Appearance
import com.mushaf.android.data.PageImages
import com.mushaf.android.data.ReadingPosition
import com.mushaf.android.data.ThemeMode
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.DATABASE_NAME
import com.mushaf.shared.data.DatabaseDriverFactory
import com.mushaf.shared.data.ResourceReader

/** Holds the shared core and the recitation controller for the whole app (survives rotation). */
class MushafApplication : Application() {
    lateinit var sdk: MushafSdk
        private set
    lateinit var recitation: RecitationController
        private set

    override fun onCreate() {
        super.onCreate()
        val started = SystemClock.elapsedRealtime()
        // The bundled text only seeds the database on first launch; after that, don't read it.
        val seeded = getDatabasePath(DATABASE_NAME).exists()
        sdk = if (seeded) {
            MushafSdk(DatabaseDriverFactory(this))
        } else {
            val reader = ResourceReader(this)
            MushafSdk(
                DatabaseDriverFactory(this),
                reader.readText("quran-warsh.txt"),
                reader.readText("quran-surahs.txt"),
                reader.readText("mutun.tsv"),
                reader.readText("glyphs.tsv"),
                reader.readText("warsh-hafs.tsv"),
                reader.readText("tafsir-muyassar.tsv"),
                reader.readText("divisions.tsv"),
            )
        }
        Log.d("MushafStart", "database ready in ${SystemClock.elapsedRealtime() - started} ms (seeded before: $seeded)")
        Appearance.load(this)
        PageImages.glyphs = sdk::glyphsForPage
        // Start on the page while the window opens — in the look it will open in.
        val night = when (Appearance.mode.value) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        PageImages.warm(this, ReadingPosition.page(this), night)
        PageImages.countSaved(this)
        recitation = RecitationController(this, sdk)
    }
}
