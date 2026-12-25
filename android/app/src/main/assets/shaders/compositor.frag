#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uOuterTex;
uniform sampler2D uInnerTex;
uniform sampler2D uFreezeTex;

uniform vec2 uResolution;
uniform float uTime;

// Hand Portal parameters (normalized GL coords: bottom-left origin, [0,1]).
uniform float uPortalAlpha;       // 0..1 fade (supports 300ms lost-tracking hold fade-out)
uniform vec4 uPortalRect;         // centerX, centerY, halfW, halfH
uniform float uPortalShape;       // 0 = rounded rect, 1 = circle
uniform float uPortalFeather;     // soft edge width in normalized min-dim units
uniform vec3 uPortalRimColor;

// Freeze-patch selection drag preview rect (minX, minY, maxX, maxY), active if uPreviewActive > 0.5.
uniform float uPreviewActive;
uniform vec4 uPreviewRect;

// Dual-pinch shutter flash feedback (0..1).
uniform float uFlashAlpha;

// Time Warp Slit-Scan line indicator (0 = off, 1 = horizontal, 2 = vertical).
uniform int uWarpMode;
uniform float uScanPos;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);

    // 1. Base outer frame (live camera or active outer shader).
    vec3 color = texture(uOuterTex, vUv).rgb;

    // 2. Persistent Freeze Patch stack (premultiplied alpha layer avoids dark feathered halos).
    vec4 freezeSample = texture(uFreezeTex, vUv);
    color = color * (1.0 - freezeSample.a) + freezeSample.rgb;

    // 3. Hand Portal SDF window (reveals inner shader or Past-Time ring buffer frame).
    if (uPortalAlpha > 0.001) {
        vec2 p = (vUv - uPortalRect.xy) * vec2(aspect, 1.0);
        vec2 halfSize = uPortalRect.zw * vec2(aspect, 1.0);

        float dist;
        if (uPortalShape > 0.5) {
            float rad = min(halfSize.x, halfSize.y);
            dist = length(p) - rad;
        } else {
            float corner = min(halfSize.x, halfSize.y) * 0.22;
            dist = sdRoundedBox(p, halfSize, corner);
        }

        float feather = max(0.004, uPortalFeather);
        float inside = 1.0 - smoothstep(-feather, feather, dist);
        vec3 innerColor = texture(uInnerTex, vUv).rgb;

        color = mix(color, innerColor, inside * uPortalAlpha);

        // Luminous SDF rim glow hugging the hand portal boundary.
        float pulse = 0.85 + 0.15 * sin(uTime * 6.0);
        float rimCore = exp(-abs(dist) * 190.0);
        float rimHalo = exp(-abs(dist) * 42.0) * 0.35;
        color += uPortalRimColor * (rimCore * 0.95 + rimHalo) * pulse * uPortalAlpha;
    }

    // 4. Touch-drag preview frame for creating a new Freeze Patch.
    if (uPreviewActive > 0.5) {
        vec2 bMin = uPreviewRect.xy;
        vec2 bMax = uPreviewRect.zw;
        vec2 center = (bMin + bMax) * 0.5;
        vec2 halfS = max((bMax - bMin) * 0.5, vec2(0.002));
        vec2 p = (vUv - center) * vec2(aspect, 1.0);
        float d = sdRoundedBox(p, halfS * vec2(aspect, 1.0), 0.012);
        float border = smoothstep(0.005, 0.0, abs(d));
        float tintFill = (1.0 - smoothstep(-0.002, 0.002, d)) * 0.14;
        color = mix(color, vec3(0.0, 0.92, 1.0), tintFill);
        color = mix(color, vec3(1.0, 0.96, 0.72), border * 0.9);
    }

    // 5. Time Warp Slit-Scan glowing line indicator.
    if (uWarpMode > 0 && uScanPos > 0.002 && uScanPos < 0.998) {
        float coord = (uWarpMode == 1) ? (1.0 - vUv.y) : vUv.x;
        float lineDist = abs(coord - uScanPos);
        float core = exp(-lineDist * 380.0);
        float halo = exp(-lineDist * 65.0) * 0.45;
        color += vec3(0.05, 0.92, 1.0) * (core + halo);
    }

    // 6. Subtle shutter / gesture-trigger flash.
    if (uFlashAlpha > 0.001) {
        color = mix(color, vec3(1.0), uFlashAlpha * 0.55);
    }

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
