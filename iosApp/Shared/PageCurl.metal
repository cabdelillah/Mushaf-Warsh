#include <metal_stdlib>
#include <SwiftUI/SwiftUI_Metal.h>
using namespace metal;

/// Paper page curl.
///
/// The layer is two pages wide: the page's front in [0, w] (free edge at x = 0, hinge at x = w) and
/// its back in [w, 2w], laid out as it will read once turned. `progress` 0 = lying flat,
/// 1 = turned over onto [w, 2w]. The paper wraps around a cylinder whose axis sweeps from the free
/// edge to the hinge; `shear` tilts that axis so one corner leads, the way a hand lifts a page.
[[ stitchable ]] half4 pageCurl(float2 pos, SwiftUI::Layer layer,
                                float progress, float w, float h, float shear) {
    float p = clamp(progress, 0.0, 1.0);
    if (pos.y < 0.0 || pos.y > h) return half4(0.0);

    float lift = sin(M_PI_F * p);                  // 0 flat … 1 mid-turn
    float R = max(w * 0.16 * lift, 0.001);         // roll radius: tight at both ends, round mid-turn
    float sy = shear * lift * (pos.y - h * 0.5);   // tilt of the fold for this row
    float c = p * w;                               // where the paper leaves the page and starts to roll
    float u = pos.x + sy;                          // this pixel, measured along the turn

    // 1 · Turned paper lying back over the page — back face up.
    if (u >= c) {
        float s = M_PI_F * R + (u - c);
        float xm = c - s - sy;                     // where this paper sat on the flat page
        if (xm >= 0.0 && xm <= w) {
            half4 col = layer.sample(float2(2.0 * w - xm, pos.y));
            float shade = 0.88 + 0.12 * clamp((u - c) / (w * 0.5), 0.0, 1.0);
            return half4(col.rgb * half(shade), col.a);
        }
    }

    if (u >= c - R && u <= c) {
        float a = asin(clamp((c - u) / R, -1.0, 1.0));
        // 2 · Top of the roll — the back face, curving over.
        float theta = M_PI_F - a;
        float xmTop = c - R * theta - sy;
        if (xmTop >= 0.0 && xmTop <= w) {
            half4 col = layer.sample(float2(2.0 * w - xmTop, pos.y));
            float shade = 0.60 + 0.40 * (-cos(theta));
            return half4(col.rgb * half(shade), col.a);
        }
        // 3 · Underside of the roll — the front face, seen as it lifts.
        float xmLow = c - R * a - sy;
        if (xmLow >= 0.0 && xmLow <= w) {
            half4 col = layer.sample(float2(xmLow, pos.y));
            float shade = 0.60 + 0.40 * cos(a);
            return half4(col.rgb * half(shade), col.a);
        }
    }

    // 4 · Paper not lifted yet — front face, darkening a little under the roll.
    if (u >= c && pos.x >= 0.0 && pos.x <= w) {
        half4 col = layer.sample(pos);
        float shadow = 1.0 - 0.30 * lift * exp(-(u - c) / (R * 1.5 + 1.0));
        return half4(col.rgb * half(shadow), col.a);
    }

    // 5 · Uncovered: the page beneath shows through, with the roll's shadow falling on it.
    float d = (c - R) - u;
    if (d > 0.0) {
        float alpha = 0.34 * lift * exp(-d / (w * 0.05));
        return half4(0.0, 0.0, 0.0, half(alpha));
    }
    return half4(0.0);
}
