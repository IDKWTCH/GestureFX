#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform float uTime;
uniform float uAudioBass;
uniform float uAudioBeat;

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 p = (vUv - 0.5) * vec2(aspect, 1.0);
    float r = length(p);
    float theta = atan(p.y, p.x);

    // Chladni-inspired concentric standing-wave cymatic rings driven by bass & beat pulse.
    float energy = 0.22 + uAudioBass * 0.75 + uAudioBeat * 0.45;
    float wave = sin(r * 38.0 - uTime * 5.0) * cos(theta * 6.0 + uTime * 1.8);
    float ripple = wave * 0.012 * energy;
    vec2 dir = normalize(p + vec2(1e-5));
    vec2 warpedUv = clamp(vUv + dir * ripple, vec2(0.0), vec2(1.0));

    float ca = 0.004 + uAudioBeat * 0.012;
    vec3 col;
    col.r = texture(uTexture, clamp(warpedUv + dir * ca, vec2(0.0), vec2(1.0))).r;
    col.g = texture(uTexture, warpedUv).g;
    col.b = texture(uTexture, clamp(warpedUv - dir * ca, vec2(0.0), vec2(1.0))).b;

    float rings = smoothstep(0.76, 1.0, abs(wave));
    vec3 tint = mix(vec3(0.0, 0.90, 1.0), vec3(1.0, 0.22, 0.65), 0.5 + 0.5 * sin(r * 14.0 - uTime * 3.0));
    col += tint * rings * energy * 0.62;

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
