package com.mushaf.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import com.mushaf.android.data.LaidPage
import com.mushaf.android.data.PageImages
import com.mushaf.android.data.Appearance
import com.mushaf.android.data.PaperTone
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.GlyphBox


private val Playing = Color(0x3822A04B)   // the āyah being recited
private val Selected = Color(0x47FFD54F)  // the tapped āyah
private val Glow = Color(0x66D9B45A)      // where the book was opened, for a moment

/** One muṣḥaf page: its HD image and the recited/selected āyah highlighted. Long-press selects an āyah. */
@Composable
fun MushafPage(
    sdk: MushafSdk,
    page: Int,
    size: DpSize,
    selected: AyahRef?,
    playing: AyahRef?,
    onSelect: (AyahRef?) -> Unit,
    onTap: () -> Unit = {},
    glow: AyahRef? = null,
    glowAlpha: Float = 0f,
) {
    val context = LocalContext.current
    // The page is laid out as tall as its box allows at full width (in glyph units, one per pixel
    // of the decoded image).
    val height = floor(GlyphBox.REF_WIDTH * size.height.value / size.width.value).toInt()
        .let { if (it < GlyphBox.REF_HEIGHT + 8) GlyphBox.REF_HEIGHT.toInt() else it }   // a spread: as printed
    val version by PageImages.version.collectAsState()
    val night = Palette.isDark
    val nightStyle by Appearance.night.collectAsState()
    val paperTone by Appearance.paper.collectAsState()
    // At night, the page's night copy — or, until it's made, the day page under a quick filter.
    val nightPage = remember(page, height, version, night) { if (night) PageImages.get(page, height, night = true) else null }
    val dayPage = remember(page, height, version) { PageImages.get(page, height) }
    val laid = nightPage ?: dayPage
    // At night until its night copy is made: the night tone without its stroke weight, as a filter.
    // By day on sepia paper: the page multiplied by the paper's colour.
    val filter = remember(night, nightPage == null, nightStyle, paperTone) {
        when {
            night && nightPage == null -> ColorFilter.colorMatrix(ColorMatrix(nightStyle.tone.colorMatrix()))
            !night && paperTone != PaperTone.WHITE -> paperTone.color.let {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToScale((it shr 16 and 0xFF) / 255f, (it shr 8 and 0xFF) / 255f, (it and 0xFF) / 255f, 1f) })
            }
            else -> null
        }
    }
    LaunchedEffect(page, height, night, nightStyle) { PageImages.want(context, page, height, night) }
    val boxes = remember(page) { sdk.glyphsForPage(page) }
    val select by rememberUpdatedState(onSelect)
    val tap by rememberUpdatedState(onTap)
    val laidNow by rememberUpdatedState(laid)
    val haptics = LocalHapticFeedback.current
    val paper by PageImages.paper.collectAsState()
    // A page that's ready is simply there. One that isn't (a jump on a slow phone, or a page still
    // to download) leaves plain paper, then fades in; only a long wait shows a spinner.
    val shown = remember(page) { Animatable(if (laid != null) 1f else 0f) }
    LaunchedEffect(page, laid != null) { if (laid != null) shown.animateTo(1f, tween(180)) }
    var waiting by remember(page) { mutableStateOf(false) }
    LaunchedEffect(page, laid == null) { waiting = false; if (laid == null) { delay(700); waiting = true } }

    Box(
        Modifier
            .requiredSize(size)
            .background(Color(if (night) nightStyle.tone.apply(paper) else paperTone.apply(paper)))
            .pointerInput(page) {
                detectTapGestures(
                    onTap = { tap() },                        // show / hide the reading controls
                    onLongPress = { at ->                     // select the āyah under the finger
                        val geometry = PageGeometry(laidNow, this.size.width.toFloat(), this.size.height.toFloat())
                        val hit = boxes.firstOrNull { geometry.rect(it).contains(at) } ?: return@detectTapGestures
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        select(AyahRef(hit.surah, hit.ayah, page))
                    },
                )
            },
    ) {
        if (laid == null && waiting) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Palette.muted)
        Canvas(Modifier.fillMaxSize()) {
            val geometry = PageGeometry(laid, this.size.width, this.size.height)
            geometry.draw(this, filter, shown.value)
            fun highlight(ref: AyahRef?, color: Color) {
                if (ref == null) return
                boxes.filter { it.surah == ref.surah && it.ayah == ref.ayah }.forEach {
                    val r = geometry.rect(it)
                    drawRect(color, topLeft = r.topLeft, size = r.size)
                }
            }
            if (glowAlpha > 0f) highlight(glow, Glow.copy(alpha = Glow.alpha * glowAlpha))
            highlight(playing, Playing)
            highlight(selected, Selected)
        }
    }
}

/**
 * Where a laid-out page ([LaidPage]) sits in its box — as wide as the box allows, centred — and
 * where an āyah's glyph box lands on it: moved down with its line, never stretched.
 */
private class PageGeometry(private val laid: LaidPage?, width: Float, height: Float) {
    private val unitsW = GlyphBox.REF_WIDTH.toFloat()
    private val unitsH = laid?.height ?: GlyphBox.REF_HEIGHT.toFloat()
    private val scale = min(width / unitsW, height / unitsH)      // px per glyph unit
    private val left = (width - unitsW * scale) / 2
    private val top = (height - unitsH * scale) / 2

    fun rect(b: GlyphBox): Rect {
        val moved = laid?.shifts?.at((b.minY + b.maxY) / 2f) ?: 0f
        return Rect(
            left + (b.minX - GlyphBox.REF_MIN_X.toFloat()) * scale,
            top + (b.minY + moved) * scale,
            left + (b.maxX - GlyphBox.REF_MIN_X.toFloat()) * scale,
            top + (b.maxY + moved) * scale,
        )
    }

    fun draw(scope: DrawScope, filter: ColorFilter?, alpha: Float) {
        val image = laid?.image ?: return
        scope.drawImage(
            image,
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize((unitsW * scale).roundToInt(), (unitsH * scale).roundToInt()),
            alpha = alpha,
            filterQuality = FilterQuality.High,
            colorFilter = filter,
        )
    }
}
