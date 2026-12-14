package com.mushaf.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mushaf.shared.data.Tafsirs
import com.mushaf.shared.page.NightTone
import java.util.prefs.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Saved across launches (the user's registry on Windows, a preferences file elsewhere). */
private val prefs: Preferences = Preferences.userRoot().node("mushafwarsh")

/** Light or dark: following the system, or chosen in the app. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The paper by day: as printed, or a warm sepia — the page multiplied by [color] (ARGB). */
enum class PaperTone(val color: Int) {
    WHITE(0xFFFFFFFF.toInt()),
    SEPIA(0xFFF3E6CC.toInt());

    /** [argb] on this paper. */
    fun apply(argb: Int): Int {
        fun channel(shift: Int) = (argb shr shift and 0xFF) * (color shr shift and 0xFF) / 255 shl shift
        return (argb and 0xFF000000.toInt()) or channel(16) or channel(8) or channel(0)
    }
}

/** How pages look at night: the ink bold, as printed but softer, or at the highest contrast. */
enum class NightStyle(val tone: NightTone) {
    BOLD(NightTone.Bold),
    SOFT(NightTone.Soft),
    CONTRAST(NightTone.HighContrast),
}

/** How the app looks and reads. Each setting is shown on the settings screen. */
object Appearance {
    private val _mode = MutableStateFlow(enumOf(prefs.get("mode", null), ThemeMode.SYSTEM))
    val mode: StateFlow<ThemeMode> = _mode

    private val _paper = MutableStateFlow(enumOf(prefs.get("paper", null), PaperTone.WHITE))
    val paper: StateFlow<PaperTone> = _paper

    private val _night = MutableStateFlow(enumOf(prefs.get("night", null), NightStyle.BOLD))
    val night: StateFlow<NightStyle> = _night

    /** Numbers in Arabic-Indic digits (٠١٢…) rather than Western ones; read by `numeral`. */
    private var digits by mutableStateOf(prefs.getBoolean("arabicDigits", false))
    val arabicDigits: Boolean get() = digits

    fun set(mode: ThemeMode) { _mode.value = mode; prefs.put("mode", mode.name) }
    fun setPaper(paper: PaperTone) { _paper.value = paper; prefs.put("paper", paper.name) }
    fun setNight(style: NightStyle) { _night.value = style; prefs.put("night", style.name) }
    fun setArabicDigits(on: Boolean) { digits = on; prefs.putBoolean("arabicDigits", on) }

    private inline fun <reified T : Enum<T>> enumOf(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}

/** The page the reader was last on, so the app reopens there (the first page on a first launch). */
object ReadingPosition {
    fun page(): Int = prefs.getInt("page", 1)
    fun save(page: Int) = prefs.putInt("page", page)
}

/** The tafsīr shown with a selected āyah. */
object TafsirChoice {
    private val _id = MutableStateFlow(prefs.get("tafsir", Tafsirs.MUYASSAR))
    val id: StateFlow<String> = _id
    fun set(id: String) { _id.value = id; prefs.put("tafsir", id) }
}
