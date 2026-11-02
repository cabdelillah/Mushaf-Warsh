package com.mushaf.android

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import com.mushaf.android.ui.Palette
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.mushaf.android.data.Appearance
import com.mushaf.android.data.ReadingPosition
import com.mushaf.android.data.ThemeMode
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

        val debug = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        // Open the book where the reader left off — at al-Fātiḥa the first time; back leads to the index.
        val launch = (if (debug) debugLaunch(intent) else null) ?: Screen.Book(ReadingPosition.page(this))
        val flip = if (debug) intent.pair("flip")?.let { (d, p) -> DebugFlip(d.toInt(), p.toFloat()) } else null
        val debugPlay = if (debug) intent.pair("play") else null

        setContent {
            val mode by Appearance.mode.collectAsState()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // The database opens in the background (and fills itself on a first launch): until then,
            // a quiet "preparing" screen.
            val ready by app.ready.collectAsState()
            LaunchedEffect(ready) {
                if (!ready) return@LaunchedEffect
                app.recitation.connect()
                debugPlay?.let { (s, a) -> app.recitation.play(s.toInt(), a.toInt()) }
            }
            MushafTheme(dark) {
                if (ready) MushafApp(app.sdk, app.recitation, launch, flip) else Preparing()
            }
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

/** Shown while the database opens — on a first launch, while the muṣḥaf is set up. */
@Composable
private fun Preparing() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator(color = Palette.accent)
            Text("جارٍ التحضير…", color = Palette.muted, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
