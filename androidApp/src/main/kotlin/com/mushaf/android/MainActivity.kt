package com.mushaf.android

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mushaf.android.ui.AyahRef
import com.mushaf.android.ui.DebugFlip
import com.mushaf.android.ui.MushafApp
import com.mushaf.android.ui.MushafTheme
import com.mushaf.android.ui.Screen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as MushafApplication
        app.recitation.connect()

        val debug = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val launch = if (debug) debugLaunch(intent) else null
        val flip = if (debug) intent.pair("flip")?.let { (d, p) -> DebugFlip(d.toInt(), p.toFloat()) } else null
        if (debug) intent.pair("play")?.let { (s, a) -> app.recitation.play(s.toInt(), a.toInt()) }

        setContent {
            MushafTheme { MushafApp(app.sdk, app.recitation, launch, flip) }
        }
    }

    /**
     * DEBUG builds only — open straight to a screen without tapping, e.g.
     * `adb shell am start -n com.mushaf.android/.MainActivity --ei openPage 3 --es select 2:6`
     * (also `--ez openBookmarks true`, `--es flip 1:0.4` to freeze a turn, `--es play 2:4`).
     */
    private fun debugLaunch(intent: Intent): Screen? {
        val page = intent.getIntExtra("openPage", 0)
        if (page > 0) {
            val select = intent.pair("select")?.let { (s, a) -> AyahRef(s.toInt(), a.toInt()) }
            return Screen.Book(page, select)
        }
        return if (intent.getBooleanExtra("openBookmarks", false)) Screen.Bookmarks else null
    }

    private fun Intent.pair(name: String): Pair<String, String>? =
        getStringExtra(name)?.split(":")?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
}
