#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform float uTime;

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

void main() {
    float bandPos = fract(uTime * 0.18);
    float band = smoothstep(0.06, 0.0, abs(vUv.y - bandPos));
    float rowNoise = hash11(floor(vUv.y * 180.0) + floor(uTime * 24.0));
    float jitter = (rowNoise - 0.5) * 0.012 * (0.25 + band * 3.5);

    vec2 uv = vec2(clamp(vUv.x + jitter, 0.0, 1.0), vUv.y);
    float ca = 0.0055 + band * 0.008;

    float r = texture(uTexture, vec2(clamp(uv.x + ca, 0.0, 1.0), uv.y)).r;
    float g = texture(uTexture, uv).g;
    float b = texture(uTexture, vec2(clamp(uv.x - ca, 0.0, 1.0), uv.y)).b;
    vec3 col = vec3(r, g, b);

    // Subtle analog scanlines & static snow.
    float scan = 0.90 + 0.10 * sin(vUv.y * 900.0 + uTime * 20.0);
    float snow = (hash11(vUv.x * 437.3 + vUv.y * 913.7 + uTime * 61.0) - 0.5) * (0.05 + band * 0.12);
    col = col * scan + snow;

    // Gentle phosphor vignette.
    float vig = smoothstep(0.95, 0.25, length((vUv - 0.5) * vec2(1.15, 1.0)));
    col *= mix(0.65, 1.0, vig);

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
