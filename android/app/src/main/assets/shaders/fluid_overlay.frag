#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform sampler2D uDyeTex;

void main() {
    vec3 live = texture(uLiveTex, vUv).rgb;
    vec3 dye = texture(uDyeTex, vUv).rgb;
    // Screen-like additive blend lets luminous ink curl gracefully across the live camera scene.
    vec3 outCol = 1.0 - (1.0 - live) * (1.0 - dye * 0.92);
    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
