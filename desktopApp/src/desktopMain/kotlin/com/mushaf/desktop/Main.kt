package com.mushaf.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mushaf.desktop.audio.RecitationController
import com.mushaf.desktop.data.Appearance
import com.mushaf.desktop.data.PageImages
import com.mushaf.desktop.data.Paths
import com.mushaf.desktop.data.ReadingPosition
import com.mushaf.desktop.data.ThemeMode
import com.mushaf.desktop.ui.MushafApp
import com.mushaf.desktop.ui.MushafTheme
import com.mushaf.desktop.ui.Screen
import com.mushaf.desktop.ui.backHandler
import com.mushaf.desktop.ui.numeral
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.data.DatabaseDriverFactory
import com.mushaf.shared.domain.DivisionNames
import com.mushaf.shared.data.ResourceReader
import java.io.File

/** The Windows app (it runs on macOS and Linux too): one window, opening on the page last read. */
fun main(arguments: Array<String>) {
    // Testing options also come from MUSHAF_OPEN (Gradle's run task doesn't pass arguments on).
    val args = arguments.toList() + (System.getenv("MUSHAF_OPEN")?.split(' ').orEmpty())
    val reader = ResourceReader(Paths.content)
    val sdk = MushafSdk(
        driverFactory = DatabaseDriverFactory(File(Paths.data, "db")),
        ayatText = reader.readText("quran-warsh.txt"),
        surahsText = reader.readText("quran-surahs.txt"),
        mutunText = reader.readText("mutun.tsv"),
        glyphsText = reader.readText("glyphs.tsv"),
        hafsMapText = reader.readText("warsh-hafs.tsv"),
        muyassarText = reader.readText("tafsir-muyassar.tsv"),
        divisionsText = reader.readText("divisions.tsv"),
    )
    PageImages.glyphs = sdk::glyphsForPage
    DivisionNames.digits = ::numeral
    val recitation = RecitationController(sdk)

    application {
        val state = rememberWindowState(size = DpSize(1280.dp, 860.dp))
        Window(
            onCloseRequest = { recitation.stop(); exitApplication() },
            state = state,
            title = "مصحف ورش",
            icon = painterResource("icon.png"),
            onPreviewKeyEvent = { e ->
                // Back a screen: Alt+← as in a browser (Esc is the book's own, to close a panel first).
                if (e.type == KeyEventType.KeyDown && e.isAltPressed && e.key == Key.DirectionLeft) { backHandler(); true } else false
            },
        ) {
            val mode by Appearance.mode.collectAsState()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // `--index` opens on the index, `--page=N` at a page (for testing); otherwise the page last read.
            val launch = remember {
                when {
                    "--index" in args -> null
                    "--settings" in args -> Screen.Settings
                    else -> Screen.Book(args.firstNotNullOfOrNull { it.removePrefix("--page=").takeIf { a -> a != it }?.toIntOrNull() } ?: ReadingPosition.page())
                }
            }
            MushafTheme(dark) { MushafApp(sdk, recitation, launch) }
        }
    }
}
