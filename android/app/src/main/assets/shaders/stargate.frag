#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform float uTime;

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 p = (vUv - 0.5) * vec2(aspect, 1.0);
    float r = max(length(p), 0.001);
    float angle = atan(p.y, p.x);

    // Log-polar wormhole tunnel warp + radial chromatic streak.
    float twist = angle + 0.55 / (r + 0.12) + sin(uTime * 1.4) * 0.25;
    float tunnelR = fract(0.32 / (r + 0.05) - uTime * 0.65);

    vec2 sampleUv = vec2(
        0.5 + cos(twist) * tunnelR * 0.5,
        0.5 + sin(twist) * tunnelR * 0.5
    );
    vec2 dir = normalize(p + vec2(1e-5)) * (0.012 / (r + 0.2));

    float red = texture(uTexture, clamp(sampleUv + dir, 0.0, 1.0)).r;
    float grn = texture(uTexture, clamp(sampleUv, 0.0, 1.0)).g;
    float blu = texture(uTexture, clamp(sampleUv - dir, 0.0, 1.0)).b;
    vec3 warped = vec3(red, grn, blu);

    float rings = smoothstep(0.7, 1.0, sin(1.0 / (r + 0.06) * 6.0 - uTime * 8.0));
    vec3 glow = mix(vec3(0.05, 0.72, 1.0), vec3(1.0, 0.24, 0.68), 0.5 + 0.5 * sin(angle * 3.0 + uTime));
    float core = exp(-r * 6.5);
    vec3 col = warped * (0.85 + 0.45 * rings) + glow * (rings * 0.28 + core * 0.9);

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
