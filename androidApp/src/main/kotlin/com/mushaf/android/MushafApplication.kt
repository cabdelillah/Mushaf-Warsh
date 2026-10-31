package com.mushaf.android

import android.app.Application
import com.mushaf.android.audio.RecitationController
import com.mushaf.android.data.PageImages
import com.mushaf.shared.MushafSdk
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
        val reader = ResourceReader(this)
        sdk = MushafSdk(
            DatabaseDriverFactory(this),
            reader.readText("quran-warsh.txt"),
            reader.readText("quran-surahs.txt"),
            reader.readText("mutun.tsv"),
            reader.readText("glyphs.tsv"),
        )
        PageImages.glyphs = sdk::glyphsForPage
        recitation = RecitationController(this, sdk)
    }
}
