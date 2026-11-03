package com.mushaf.android.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mushaf.shared.page.NightTone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Light or dark: following the phone, or chosen in the app. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Which side of the book the āyah and tafsīr panel opens on, where there's room for one. */
enum class PanelSide { RIGHT, LEFT }

/**
 * The paper by day: as printed, or a warm sepia — the page multiplied by [color] (ARGB), so white
 * paper turns cream and the ink stays dark.
 */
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

/** How the app looks and reads — saved across launches. Each setting is shown on the settings screen. */
object Appearance {
    private const val PREFS = "appearance"
    private val _mode = MutableStateFlow(ThemeMode.SYSTEM)
    val mode: StateFlow<ThemeMode> = _mode

    private val _panelSide = MutableStateFlow(PanelSide.LEFT)
    val panelSide: StateFlow<PanelSide> = _panelSide

    private val _paper = MutableStateFlow(PaperTone.WHITE)
    val paper: StateFlow<PaperTone> = _paper

    private val _night = MutableStateFlow(NightStyle.BOLD)
    val night: StateFlow<NightStyle> = _night

    /** Numbers in Arabic-Indic digits (٠١٢…) rather than Western ones; read by `numeral`. */
    var arabicDigits by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _mode.value = enumOf(prefs.getString("mode", null), ThemeMode.SYSTEM)
        _panelSide.value = enumOf(prefs.getString("panelSide", null), PanelSide.LEFT)
        _paper.value = enumOf(prefs.getString("paper", null), PaperTone.WHITE)
        _night.value = enumOf(prefs.getString("night", null), NightStyle.BOLD)
        arabicDigits = prefs.getBoolean("arabicDigits", false)
    }

    fun set(context: Context, mode: ThemeMode) {
        _mode.value = mode
        save(context) { putString("mode", mode.name) }
    }

    fun setPanelSide(context: Context, side: PanelSide) {
        _panelSide.value = side
        save(context) { putString("panelSide", side.name) }
    }

    fun setPaper(context: Context, paper: PaperTone) {
        _paper.value = paper
        save(context) { putString("paper", paper.name) }
    }

    fun setNight(context: Context, style: NightStyle) {
        _night.value = style
        save(context) { putString("night", style.name) }
    }

    fun setArabicDigits(context: Context, on: Boolean) {
        arabicDigits = on
        save(context) { putBoolean("arabicDigits", on) }
    }

    private fun save(context: Context, edit: android.content.SharedPreferences.Editor.() -> Unit) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(edit).apply()

    private inline fun <reified T : Enum<T>> enumOf(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
