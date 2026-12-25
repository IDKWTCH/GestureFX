#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform float uTime;

vec3 ironbow(float t) {
    t = clamp(t, 0.0, 1.0);
    vec3 c0 = vec3(0.03, 0.01, 0.14);
    vec3 c1 = vec3(0.32, 0.02, 0.48);
    vec3 c2 = vec3(0.84, 0.12, 0.25);
    vec3 c3 = vec3(0.99, 0.62, 0.08);
    vec3 c4 = vec3(1.00, 0.98, 0.85);
    if (t < 0.25) return mix(c0, c1, t / 0.25);
    if (t < 0.50) return mix(c1, c2, (t - 0.25) / 0.25);
    if (t < 0.75) return mix(c2, c3, (t - 0.50) / 0.25);
    return mix(c3, c4, (t - 0.75) / 0.25);
}

void main() {
    vec3 rgb = texture(uTexture, vUv).rgb;
    float lum = dot(rgb, vec3(0.299, 0.587, 0.114));
    // Boost contrast slightly for punchy thermal separation.
    float heat = smoothstep(0.05, 0.95, lum);
    vec3 thermal = ironbow(heat);
    // Subtle sensor scanline grain.
    float scan = 0.97 + 0.03 * sin(vUv.y * 540.0 + uTime * 3.0);
    fragColor = vec4(thermal * scan, 1.0);
}
