package com.mushaf.android.ui

import com.mushaf.android.data.Appearance
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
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

/** A number as the app shows it: Western digits, or Arabic-Indic (٠١٢…) if chosen in the settings. */
fun numeral(n: Int): String =
    if (!Appearance.arabicDigits) n.toString()
    else n.toString().map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("")

fun timesLabel(n: Int): String = when (n) {
    1 -> "مرة واحدة"
    2 -> "مرتان"
    else -> "${numeral(n)} مرات"
}

/**
 * The app's own colours, light or dark. [Green] and [Gold] stay the same in both (the deep-green
 * bars and the gold accents on them); everything drawn on the page background comes from here.
 */
@Immutable
data class MushafColors(
    val isDark: Boolean,
    val accent: Color,      // green text and icons on the background
    val tint: Color,        // a soft green panel
    val ink: Color,         // main text
    val muted: Color,       // secondary text
    val sheet: Color,       // bottom sheets
    val raised: Color,      // small buttons sitting on a tinted panel
    val bar: Color,         // the reading bar floating over the page
)

private val LightColors = MushafColors(
    isDark = false,
    accent = Green,
    tint = Color(0xFFDDEFE6),
    ink = Color(0xFF1C2B25),
    muted = Color(0xFF6B7A73),
    sheet = Color(0xFFFCFBF7),
    raised = Color.White,
    bar = Color.White.copy(alpha = 0.94f),
)

// Warm charcoal and off-white, matching the night page (PageImages.tone).
private val DarkColors = MushafColors(
    isDark = true,
    accent = Color(0xFF86C9A8),
    tint = Color(0xFF24332C),
    ink = Color(0xFFE6E0D4),
    muted = Color(0xFF9A958B),
    sheet = Color(0xFF232220),
    raised = Color(0xFF302E2A),
    bar = Color(0xFF232220).copy(alpha = 0.94f),
)

private val LocalMushafColors = staticCompositionLocalOf { LightColors }

/** The current [MushafColors]. */
val Palette: MushafColors
    @Composable @ReadOnlyComposable get() = LocalMushafColors.current

@Composable
fun MushafTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    val scheme = if (dark) {
        darkColorScheme(
            primary = DarkColors.accent,
            onPrimary = Color(0xFF0F2A20),
            secondary = Gold,
            primaryContainer = DarkColors.tint,
            onPrimaryContainer = DarkColors.accent,
            background = Color(0xFF1C1B19),
            surface = Color(0xFF1C1B19),
            surfaceContainerLow = DarkColors.sheet,
            onBackground = DarkColors.ink,
            onSurface = DarkColors.ink,
            onSurfaceVariant = DarkColors.muted,
        )
    } else {
        lightColorScheme(
            primary = Green,
            onPrimary = Color.White,
            secondary = Gold,
            primaryContainer = LightColors.tint,
            onPrimaryContainer = Green,
        )
    }
    CompositionLocalProvider(LocalMushafColors provides if (dark) DarkColors else LightColors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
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

/**
 * The app's motion, outside the page turn: a quick spring that settles without wobbling, for things
 * that open, close and move; short fades for things that come and go.
 */
object Motion {
    fun <T> spring() = androidx.compose.animation.core.spring<T>(dampingRatio = 0.86f, stiffness = 420f)
    const val FADE = 180
}
