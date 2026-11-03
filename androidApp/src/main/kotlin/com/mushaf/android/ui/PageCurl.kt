package com.mushaf.android.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.DpSize

/**
 * Paper page curl — the same model as the Mac app's `PageCurl.metal`, in AGSL.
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
    float R = max(w * 0.16 * lift, 0.001);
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
            float shade = 0.60 + 0.40 * (-cos(theta));
            return half4(col.rgb * half(shade), col.a);
        }
        // Underside of the roll: the front face, seen as it lifts.
        float xmLow = c - R * a - sy;
        if (xmLow >= 0.0 && xmLow <= w) {
            half4 col = content.eval(float2(xmLow, pos.y));
            float shade = 0.60 + 0.40 * cos(a);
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
        float alpha = 0.34 * lift * exp(-d / (w * 0.05));
        return half4(0.0, 0.0, 0.0, half(alpha));
    }
    return half4(0.0);
}
"""

/**
 * A page curling over its binding, two pages wide (front | back). Android 13+ draws the paper curl;
 * older versions slide the page away instead.
 */
@Composable
fun CurlingLeaf(
    progress: Float,
    tilt: Float,
    pageSize: DpSize,
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Everything touching RuntimeShader lives in [Curl], which only Android 13+ ever loads: naming
    // the class anywhere older phones run (even a null of that type) crashes them on the first turn.
    val curl = remember { if (Build.VERSION.SDK_INT >= 33) Curl.make() else null }
    val layer = if (curl != null && Build.VERSION.SDK_INT >= 33) {
        Modifier.graphicsLayer { renderEffect = curl.effect(progress, size.width / 2f, size.height, tilt) }
    } else {
        Modifier.graphicsLayer { translationX = progress * size.width / 2f; alpha = 1f - progress }
    }
    Row(modifier.requiredSize(pageSize.width * 2, pageSize.height).then(layer)) {
        Box(Modifier.requiredSize(pageSize)) { front() }
        Box(Modifier.requiredSize(pageSize)) { if (curl != null) back() }
    }
}

/** The page-curl shader (Android 13+). */
@RequiresApi(33)
private class Curl private constructor(private val shader: RuntimeShader) {
    fun effect(progress: Float, w: Float, h: Float, tilt: Float) = shader.run {
        setFloatUniform("progress", progress)
        setFloatUniform("w", w)
        setFloatUniform("h", h)
        setFloatUniform("shear", tilt)
        RenderEffect.createRuntimeShaderEffect(this, "content").asComposeRenderEffect()
    }

    companion object {
        /** The curl — or, if the GPU driver rejects the shader, nothing: the turn slides instead. */
        fun make(): Curl? = runCatching { Curl(RuntimeShader(PAGE_CURL)) }
            .onFailure { Log.e("PageCurl", "page-curl shader unavailable; using a slide", it) }
            .getOrNull()
    }
}
