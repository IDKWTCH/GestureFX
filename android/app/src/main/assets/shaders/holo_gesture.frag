#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform vec2 uResolution;
uniform float uTime;
uniform int uHoloShape;    // 0 = Off, 1 = Cube, 2 = Sphere
uniform vec2 uHoloCenter;  // GL normalized [0, 1]
uniform float uHoloScale;  // 0.35..1.8
uniform float uHoloYaw;    // radians (driven by wrist rotation + auto spin)
uniform float uHoloPitch;

mat2 rot2(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat2(c, -s, s, c);
}

float sdBox(vec3 p, vec3 b) {
    vec3 q = abs(p) - b;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0);
}

float mapHolo(vec3 p) {
    p.xz *= rot2(uHoloYaw);
    p.yz *= rot2(uHoloPitch);
    float s = clamp(uHoloScale, 0.35, 1.8);
    if (uHoloShape == 1) {
        return sdBox(p, vec3(0.32 * s)) - 0.025 * s;
    } else {
        float base = length(p) - 0.38 * s;
        float rings = sin(p.y * 28.0 + uTime * 5.0) * 0.012 * s;
        return base + rings;
    }
}

vec3 calcNormal(vec3 p) {
    vec2 e = vec2(0.0025, 0.0);
    return normalize(vec3(
        mapHolo(p + e.xyy) - mapHolo(p - e.xyy),
        mapHolo(p + e.yxy) - mapHolo(p - e.yxy),
        mapHolo(p + e.yyx) - mapHolo(p - e.yyx)
    ));
}

void main() {
    vec3 live = texture(uLiveTex, vUv).rgb;
    if (uHoloShape == 0) {
        fragColor = vec4(live, 1.0);
        return;
    }

    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 uv = (vUv - uHoloCenter) * vec2(aspect, 1.0);
    vec3 ro = vec3(0.0, 0.0, 2.0);
    vec3 rd = normalize(vec3(uv, -1.65));

    float t = 0.0;
    float hit = 0.0;
    vec3 p = ro;
    float minGlowDist = 999.0;

    // 28 lightweight raymarch steps keep 60fps smooth on mobile GPUs.
    for (int i = 0; i < 28; i++) {
        p = ro + rd * t;
        float d = mapHolo(p);
        minGlowDist = min(minGlowDist, abs(d));
        if (d < 0.004) {
            hit = 1.0;
            break;
        }
        t += d * 0.92;
        if (t > 4.2) break;
    }

    vec3 holo = vec3(0.0);
    if (hit > 0.5) {
        vec3 n = calcNormal(p);
        float fresnel = pow(1.0 - max(dot(n, -rd), 0.0), 2.4);
        float scan = 0.65 + 0.35 * sin(p.y * 90.0 - uTime * 12.0);

        // Edge highlight grid on holographic cube/sphere surface.
        vec3 rp = p;
        rp.xz *= rot2(uHoloYaw);
        rp.yz *= rot2(uHoloPitch);
        float wire = max(
            smoothstep(0.90, 1.0, abs(sin(rp.x * 16.0))),
            max(smoothstep(0.90, 1.0, abs(sin(rp.y * 16.0))),
                smoothstep(0.90, 1.0, abs(sin(rp.z * 16.0))))
        );

        vec3 tint = mix(vec3(0.0, 0.90, 1.0), vec3(1.0, 0.22, 0.68), fresnel);
        holo = tint * (0.30 + fresnel * 1.4 + wire * 0.45) * scan;
    }

    // Outer Fresnel aura bloom around the silhouette.
    float aura = exp(-minGlowDist * 18.0) * 0.36;
    holo += vec3(0.08, 0.85, 1.0) * aura;

    fragColor = vec4(clamp(live + holo, 0.0, 1.0), 1.0);
}
