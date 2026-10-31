package com.mushaf.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection

/** An āyah on screen. `page` is where it was tapped (0 if unknown). */
data class AyahRef(val surah: Int, val ayah: Int, val page: Int = 0)

const val PAGE_ASPECT = 2520f / 3858f // width / height of a muṣḥaf page

val Green = Color(0xFF0B4A38)
val Gold = Color(0xFFD9B45A)

/** Show numbers in Arabic-Indic digits (٠١٢…) instead of Western ones — to become a setting. */
var arabicIndicDigits = false

/** A number as the app shows it: Western digits unless [arabicIndicDigits]. */
fun numeral(n: Int): String =
    if (!arabicIndicDigits) n.toString()
    else n.toString().map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("")

fun timesLabel(n: Int): String = when (n) {
    1 -> "مرة واحدة"
    2 -> "مرتان"
    else -> "${numeral(n)} مرات"
}

@Composable
fun MushafTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Green,
            onPrimary = Color.White,
            secondary = Gold,
            primaryContainer = Color(0xFFDDEFE6),
            onPrimaryContainer = Green,
        ),
        content = content,
    )
}

/** Arabic screens lay out right-to-left whatever the phone's language. */
@Composable
fun Rtl(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)

@Composable
fun Ltr(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

/** The KFGQPC Warsh font when bundled (local dev only), else the system Arabic font. */
@OptIn(ExperimentalTextApi::class)
@Composable
fun rememberWarshFont(): FontFamily? {
    val context = LocalContext.current
    return remember {
        runCatching {
            context.assets.open("fonts/UthmanicWarshV21East.ttf").close()
            FontFamily(Font("fonts/UthmanicWarshV21East.ttf", context.assets))
        }.getOrNull()
    }
}
