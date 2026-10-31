package com.mushaf.android.data

import android.content.Context

/** The page the reader was last on, so the app reopens there (the first page on a first launch). */
object ReadingPosition {
    private const val PREFS = "reading"
    private const val PAGE = "page"

    fun page(context: Context): Int = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(PAGE, 1)

    fun save(context: Context, page: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(PAGE, page).apply()
    }
}
