package com.mushaf.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mushaf.desktop.data.Appearance
import com.mushaf.desktop.data.LaidPage
import com.mushaf.desktop.data.PageImages
import com.mushaf.desktop.data.PaperTone
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.GlyphBox
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

private val Playing = Color(0x3822A04B)   // the āyah being recited
private val Selected = Color(0x47FFD54F)  // the selected āyah
private val Glow = Color(0x66D9B45A)      // where the book was opened, for a moment

/** How tall (glyph units) a page is laid out in a box [w]×[h]: as printed unless the box is taller. */
fun pageUnitsHigh(w: Float, h: Float): Int =
    floor(GlyphBox.REF_WIDTH * h / w).toInt().let { if (it < GlyphBox.REF_HEIGHT + 8) GlyphBox.REF_HEIGHT.toInt() else it }

/**
 * One muṣḥaf page: its image, laid out for the box and in the night tone when dark, with the āyah
 * being recited, the selected one and [glow] marked. A right-click (or a long press) selects the āyah
 * under the pointer.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MushafPage(
    sdk: MushafSdk,
    page: Int,
    size: DpSize,
    selected: AyahRef?,
    playing: AyahRef?,
    onSelect: (AyahRef?) -> Unit,
    glow: AyahRef? = null,
    glowAlpha: Float = 0f,
) {
    val height = pageUnitsHigh(size.width.value, size.height.value)
    val night = Palette.isDark
    val nightStyle by Appearance.night.collectAsState()
    val paperTone by Appearance.paper.collectAsState()
    val tone = if (night) nightStyle.tone else null
    val version by PageImages.version.collectAsState()
    val laid = remember(page, height, tone, version) { PageImages.get(page, height, tone) }
    LaunchedEffect(page, height, tone) { PageImages.want(page, height, tone) }
    val boxes = remember(page) { sdk.glyphsForPage(page) }
    val select by rememberUpdatedState(onSelect)
    val laidNow by rememberUpdatedState(laid)
    val filter = remember(night, paperTone) {
        if (night || paperTone == PaperTone.WHITE) null
        else paperTone.color.let {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToScale((it shr 16 and 0xFF) / 255f, (it shr 8 and 0xFF) / 255f, (it and 0xFF) / 255f, 1f) })
        }
    }
    val paper = if (night) Color(nightStyle.tone.apply(0xFFFFFFFF.toInt())) else Color(paperTone.apply(0xFFFEFDFA.toInt()))

    fun selectAt(x: Float, y: Float, w: Float, h: Float) {
        val geometry = PageGeometry(laidNow, w, h)
        val hit = boxes.firstOrNull { geometry.rect(it).contains(androidx.compose.ui.geometry.Offset(x, y)) }
        select(hit?.let { AyahRef(it.surah, it.ayah, page) })
    }

    Box(
        Modifier
            .requiredSize(size)
            .background(paper)
            .onPointerEvent(PointerEventType.Press) { e ->
                if (e.buttons.isSecondaryPressed) {
                    val at = e.changes.first().position
                    selectAt(at.x, at.y, this.size.width.toFloat(), this.size.height.toFloat())
                }
            }
            .pointerInput(page) {
                detectTapGestures(onLongPress = { at -> selectAt(at.x, at.y, this.size.width.toFloat(), this.size.height.toFloat()) })
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val geometry = PageGeometry(laid, this.size.width, this.size.height)
            geometry.draw(this, filter)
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
 * Where a laid-out page sits in its box — as wide as the box allows, centred — and where an āyah's
 * glyph box lands on it: moved down with its line, never stretched.
 */
private class PageGeometry(private val laid: LaidPage?, width: Float, height: Float) {
    private val unitsW = GlyphBox.REF_WIDTH.toFloat()
    private val unitsH = laid?.height ?: GlyphBox.REF_HEIGHT.toFloat()
    private val scale = min(width / unitsW, height / unitsH)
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

    fun draw(scope: DrawScope, filter: ColorFilter?) {
        val image = laid?.image ?: return
        scope.drawImage(
            image,
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize((unitsW * scale).roundToInt(), (unitsH * scale).roundToInt()),
            filterQuality = FilterQuality.High,
            colorFilter = filter,
        )
    }
}
