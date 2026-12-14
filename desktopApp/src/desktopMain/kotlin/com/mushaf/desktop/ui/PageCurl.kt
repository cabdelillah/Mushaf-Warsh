package com.mushaf.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.DpSize
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

/**
 * Paper page curl — the Android app's shader, which the desktop's Skia runs as it is, with a wider
 * roll and a deeper shadow on the page beneath: on a large screen, at a click's pace, the turning
 * paper must stand clearly apart from the page under it, whose lines sit at the very same heights.
 *
 * The layer is two pages wide: the page's front in [0, w] (free edge at x = 0, hinge at x = w) and
 * its back in [w, 2w], laid out as it will read once turned. `progress` 0 = lying flat, 1 = turned
 * over onto [w, 2w]. The paper wraps around a cylinder whose axis sweeps from the free edge to the
 * hinge; `shear` tilts that axis so one corner leads, the way a hand lifts a page.
 */
private const val PAGE_CURL = """
uniform shader content;
uniform float progress;
uniform float w;
uniform float h;
uniform float shear;

half4 main(float2 pos) {
    const float PI = 3.14159265;
    float p = clamp(progress, 0.0, 1.0);
    if (pos.y < 0.0 || pos.y > h) return half4(0.0);

    float lift = sin(PI * p);
    float R = max(w * 0.24 * lift, 0.001);
    float sy = shear * lift * (pos.y - h * 0.5);
    float c = p * w;
    float u = pos.x + sy;

    // Turned paper lying back over the page: back face up.
    if (u >= c) {
        float s = PI * R + (u - c);
        float xm = c - s - sy;
        if (xm >= 0.0 && xm <= w) {
            half4 col = content.eval(float2(2.0 * w - xm, pos.y));
            float shade = 0.88 + 0.12 * clamp((u - c) / (w * 0.5), 0.0, 1.0);
            return half4(col.rgb * half(shade), col.a);
        }
    }

    if (u >= c - R && u <= c) {
        float a = asin(clamp((c - u) / R, -1.0, 1.0));
        // Top of the roll: the back face, curving over.
        float theta = PI - a;
        float xmTop = c - R * theta - sy;
        if (xmTop >= 0.0 && xmTop <= w) {
            half4 col = content.eval(float2(2.0 * w - xmTop, pos.y));
            float shade = 0.50 + 0.50 * (-cos(theta));
            return half4(col.rgb * half(shade), col.a);
        }
        // Underside of the roll: the front face, seen as it lifts.
        float xmLow = c - R * a - sy;
        if (xmLow >= 0.0 && xmLow <= w) {
            half4 col = content.eval(float2(xmLow, pos.y));
            float shade = 0.45 + 0.55 * cos(a);
            return half4(col.rgb * half(shade), col.a);
        }
    }

    // Paper not lifted yet: front face, darkening a little under the roll.
    if (u >= c && pos.x >= 0.0 && pos.x <= w) {
        half4 col = content.eval(pos);
        float shadow = 1.0 - 0.30 * lift * exp(-(u - c) / (R * 1.5 + 1.0));
        return half4(col.rgb * half(shadow), col.a);
    }

    // Uncovered: the page beneath shows through, with the roll's shadow on it.
    float d = (c - R) - u;
    if (d > 0.0) {
        float alpha = 0.42 * lift * exp(-d / (w * 0.10)) + 0.12 * lift;
        return half4(0.0, 0.0, 0.0, half(alpha));
    }
    return half4(0.0);
}
"""

private val curl: RuntimeEffect? = runCatching { RuntimeEffect.makeForShader(PAGE_CURL) }.getOrNull()

/** A page curling over its binding, two pages wide (front | back); a slide if the shader won't load. */
@Composable
fun CurlingLeaf(
    progress: Float,
    tilt: Float,
    pageSize: DpSize,
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val effect = curl
    val layer = if (effect != null) {
        Modifier.graphicsLayer {
            val builder = RuntimeShaderBuilder(effect)
            builder.uniform("progress", progress)
            builder.uniform("w", size.width / 2f)
            builder.uniform("h", size.height)
            builder.uniform("shear", tilt)
            renderEffect = ImageFilter.makeRuntimeShader(builder, "content", null).asComposeRenderEffect()
        }
    } else {
        Modifier.graphicsLayer { translationX = progress * size.width / 2f; alpha = 1f - progress }
    }
    Row(modifier.requiredSize(pageSize.width * 2, pageSize.height).then(layer)) {
        Box(Modifier.requiredSize(pageSize)) { front() }
        Box(Modifier.requiredSize(pageSize)) { if (effect != null) back() }
    }
}

/** [content] mirrored left to right (a leaf turning back is the forward curl in a mirror). */
@Composable
fun Mirrored(content: @Composable () -> Unit) =
    Box(Modifier.graphicsLayer { scaleX = -1f }) { content() }
