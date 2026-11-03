package com.mushaf.android

import android.app.Application
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.view.Display
import com.mushaf.android.ui.pageUnitsHigh
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import com.mushaf.android.audio.RecitationController
import android.os.SystemClock
import android.util.Log
import com.mushaf.android.data.Appearance
import com.mushaf.android.data.TafsirChoice
import com.mushaf.android.ui.numeral
import com.mushaf.shared.domain.DivisionNames
import com.mushaf.android.data.PageImages
import com.mushaf.android.data.ReadingPosition
import com.mushaf.android.data.ThemeMode
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.DatabaseDriverFactory
import com.mushaf.shared.data.ResourceReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds the shared core and the recitation controller for the whole app (survives rotation). The
 * database is opened — and on a first launch filled from the bundled files — off the main thread,
 * so start-up never stalls; [ready] turns true once it's done.
 */
class MushafApplication : Application() {
    lateinit var sdk: MushafSdk
        private set
    lateinit var recitation: RecitationController
        private set

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    override fun onCreate() {
        super.onCreate()
        Appearance.load(this)
        TafsirChoice.load(this)
        DivisionNames.digits = ::numeral
        PageImages.configure(this)
        Thread({
            val started = SystemClock.elapsedRealtime()
            val reader = ResourceReader(this)
            // Each bundled file is read only if its table is empty or incomplete (a first launch, or
            // one cut off before it finished).
            val core = MushafSdk(DatabaseDriverFactory(this)) { name -> reader.readText(name) }
            Log.d("MushafStart", "database ready in ${SystemClock.elapsedRealtime() - started} ms (complete: ${core.isComplete()})")
            Handler(Looper.getMainLooper()).post { start(core) }
        }, "mushaf-database").start()
    }

    private fun start(core: MushafSdk) {
        sdk = core
        PageImages.glyphs = sdk::glyphsForPage
        // Start on the page while the window opens — in the look it will open in.
        val night = when (Appearance.mode.value) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        // On a first launch, the page shape the book will have: the whole screen (it's edge to edge).
        val screen = Point().also {
            @Suppress("DEPRECATION")
            getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it)
        }
        PageImages.warm(this, ReadingPosition.page(this), night, pageUnitsHigh(screen.x.toFloat(), screen.y.toFloat()))
        PageImages.countSaved(this)
        recitation = RecitationController(this, sdk)
        _ready.value = true
    }
}
