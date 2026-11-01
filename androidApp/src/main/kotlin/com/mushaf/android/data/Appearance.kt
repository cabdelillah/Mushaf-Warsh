package com.mushaf.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Light or dark: following the phone, or chosen in the app. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Which side of the book the āyah and tafsīr panel opens on, where there's room for one. */
enum class PanelSide { RIGHT, LEFT }

/** The reader's light/dark choice and panel side, saved across launches. */
object Appearance {
    private const val PREFS = "appearance"
    private val _mode = MutableStateFlow(ThemeMode.SYSTEM)
    val mode: StateFlow<ThemeMode> = _mode

    private val _panelSide = MutableStateFlow(PanelSide.LEFT)
    val panelSide: StateFlow<PanelSide> = _panelSide

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString("mode", null)
        _mode.value = ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
        _panelSide.value = PanelSide.entries.firstOrNull { it.name == prefs.getString("panelSide", null) } ?: PanelSide.LEFT
    }

    fun setPanelSide(context: Context, side: PanelSide) {
        _panelSide.value = side
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("panelSide", side.name).apply()
    }

    fun set(context: Context, mode: ThemeMode) {
        _mode.value = mode
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", mode.name).apply()
    }
}
