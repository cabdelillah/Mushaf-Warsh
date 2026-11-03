package com.mushaf.android.data

import android.content.Context
import com.mushaf.shared.data.Tafsirs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The tafsīr shown in the āyah panel — chosen there or on the settings screen, saved across launches. */
object TafsirChoice {
    private const val PREFS = "tafsir"
    private val _id = MutableStateFlow(Tafsirs.MUYASSAR)
    val id: StateFlow<String> = _id

    fun load(context: Context) {
        _id.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("source", null) ?: Tafsirs.MUYASSAR
    }

    fun set(context: Context, id: String) {
        _id.value = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("source", id).apply()
    }
}
