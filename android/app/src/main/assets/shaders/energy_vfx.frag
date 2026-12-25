#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform vec2 uResolution;
uniform float uTime;
uniform int uEnergyMode;     // 0 = Off, 1 = Lightning, 2 = Plasma Orb, 3 = Neon Scan
uniform int uHandCount;      // 0, 1, or 2
uniform vec2 uHandA;         // GL normalized [0, 1] palm/index anchor
uniform vec2 uHandB;
uniform int uFingerCount;    // 0..5 for dynamic Neon Scan color & Fist Dissolve
uniform float uAudioBass;    // 0..1 audio pulse boost

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float lightningBolt(vec2 p, vec2 a, vec2 b, float seed) {
    vec2 ab = b - a;
    float len = max(length(ab), 0.001);
    vec2 dir = ab / len;
    vec2 perp = vec2(-dir.y, dir.x);
    vec2 pa = p - a;
    float t = clamp(dot(pa, dir) / len, 0.0, 1.0);
    float jag = (sin(t * 24.0 + uTime * 28.0 + seed * 11.0) * 0.5 +
                 sin(t * 53.0 - uTime * 42.0 + seed * 7.0) * 0.35 +
                 sin(t * 97.0 + uTime * 61.0) * 0.15) * sin(t * 3.14159) * (0.045 + uAudioBass * 0.04);
    vec2 spine = a + ab * t + perp * jag;
    float d = length(p - spine);
    return exp(-d * 140.0) + exp(-d * 34.0) * 0.28;
}

vec3 scanThemeColor(int fingers) {
    if (fingers == 1) return vec3(0.0, 0.92, 1.0);   // cyan
    if (fingers == 2) return vec3(1.0, 0.18, 0.25);  // red
    if (fingers == 4) return vec3(0.15, 1.0, 0.45);  // green
    if (fingers >= 5) return vec3(1.0, 0.16, 0.68);  // magenta
    return vec3(1.0, 0.78, 0.22);                    // gold / neutral
}

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 aspectVec = vec2(aspect, 1.0);
    vec3 col = texture(uLiveTex, vUv).rgb;

    vec2 p = vUv * aspectVec;
    vec2 a = (uHandCount >= 1 ? uHandA : vec2(0.28, 0.52)) * aspectVec;
    vec2 b = (uHandCount >= 2 ? uHandB : vec2(0.72, 0.52)) * aspectVec;

    if (uEnergyMode == 1) {
        // Lightning Hands: multi-branch electric arcs anchored between hands (or demo pair).
        float bolt = lightningBolt(p, a, b, 1.0) * 0.95 +
                     lightningBolt(p, a, b, 2.7) * 0.65 +
                     lightningBolt(p, a, b, 4.3) * 0.45;
        float glowA = exp(-length(p - a) * 18.0) * 0.9;
        float glowB = exp(-length(p - b) * 18.0) * 0.9;
        vec3 arcCol = mix(vec3(0.25, 0.72, 1.0), vec3(0.82, 0.42, 1.0), 0.5 + 0.5 * sin(uTime * 10.0));
        col += arcCol * (bolt + (glowA + glowB) * (0.65 + uAudioBass * 0.8));
        col += vec3(1.0) * clamp(bolt * 0.45, 0.0, 1.0);
    } else if (uEnergyMode == 2) {
        // Plasma Orb floating between both open palms, scaled by palm distance & audio bass.
        vec2 center = (a + b) * 0.5;
        float span = length(b - a);
        float radius = clamp(span * 0.24, 0.06, 0.24) * (1.0 + uAudioBass * 0.25);
        float d = length(p - center);
        float swirl = sin(atan(p.y - center.y, p.x - center.x) * 6.0 - uTime * 7.0 + d * 36.0);
        float core = exp(-d / max(radius * 0.55, 0.01));
        float shell = exp(-abs(d - radius) * 58.0) * (0.65 + 0.35 * swirl);
        vec3 orbCol = mix(vec3(1.0, 0.25, 0.62), vec3(0.05, 0.92, 1.0), 0.5 + 0.5 * swirl);
        col += orbCol * (shell * 1.35 + core * 0.75) + vec3(1.0, 0.96, 0.88) * exp(-d * 24.0) * 0.75;
    } else if (uEnergyMode == 3) {
        // Neon Scan: sweeping luminous band colored by raised finger count (+ Fist Dissolve shimmer).
        if (uHandCount >= 1 && uFingerCount == 0) {
            // Fist Dissolve: sparkling pixel scatter wave across the frame.
            vec2 cell = floor(vUv * vec2(72.0, 128.0));
            float n = hash12(cell + floor(uTime * 12.0));
            float dissolve = smoothstep(0.68, 0.96, n);
            col = mix(col * 0.55, vec3(0.15, 0.92, 1.0), dissolve * 0.85);
        } else {
            float scanY = fract(uTime * 0.42);
            float dist = abs(vUv.y - scanY);
            float band = exp(-dist * 38.0);
            float edgeLine = exp(-dist * 260.0);
            vec3 theme = scanThemeColor(uFingerCount);
            float grid = step(0.92, fract(vUv.x * 26.0)) + step(0.92, fract(vUv.y * 46.0));
            col += theme * (band * (0.35 + grid * 0.35 + uAudioBass * 0.3) + edgeLine * 1.15);
        }
    }

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
