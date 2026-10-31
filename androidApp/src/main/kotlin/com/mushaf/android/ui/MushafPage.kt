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
import androidx.compose.runtime.LaunchedEffect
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
import com.mushaf.android.data.PageImages
import com.mushaf.shared.MushafSdk
import com.mushaf.shared.domain.GlyphBox

private val Playing = Color(0x3822A04B)   // the āyah being recited
private val Selected = Color(0x47FFD54F)  // the tapped āyah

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
) {
    val context = LocalContext.current
    val version by PageImages.version.collectAsState()
    val image = remember(page, version) { PageImages.get(page) }
    LaunchedEffect(page) { PageImages.want(context, page) }
    val boxes = remember(page) { sdk.glyphsForPage(page) }
    val select by rememberUpdatedState(onSelect)
    val tap by rememberUpdatedState(onTap)
    val haptics = LocalHapticFeedback.current
    val paper by PageImages.paper.collectAsState()

    Box(
        Modifier
            .requiredSize(size)
            .background(Color(paper))
            .pointerInput(page) {
                detectTapGestures(
                    onTap = { tap() },                        // show / hide the reading controls
                    onLongPress = { at ->                     // select the āyah under the finger
                        val scale = this.size.width / GlyphBox.REF_WIDTH.toFloat()
                        val hit = boxes.firstOrNull { rectOf(it, scale).contains(at) } ?: return@detectTapGestures
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        select(AyahRef(hit.surah, hit.ayah, page))
                    },
                )
            },
    ) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        } else {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
        Canvas(Modifier.fillMaxSize()) {
            val scale = this.size.width / GlyphBox.REF_WIDTH.toFloat()
            fun highlight(ref: AyahRef?, color: Color) {
                if (ref == null) return
                boxes.filter { it.surah == ref.surah && it.ayah == ref.ayah }.forEach {
                    val r = rectOf(it, scale)
                    drawRect(color, topLeft = r.topLeft, size = r.size)
                }
            }
            highlight(playing, Playing)
            highlight(selected, Selected)
        }
    }
}

/** A glyph box (KFGQPC reference frame) mapped onto the page as drawn, `scale` px per unit. */
private fun rectOf(b: GlyphBox, scale: Float) = Rect(
    offset = Offset((b.minX - GlyphBox.REF_MIN_X.toFloat()) * scale, b.minY * scale),
    size = Size((b.maxX - b.minX) * scale, (b.maxY - b.minY) * scale),
)
