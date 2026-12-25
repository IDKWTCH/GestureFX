#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform sampler2D uCanvasTex;

void main() {
    vec3 live = texture(uLiveTex, vUv).rgb;
    vec4 draw = texture(uCanvasTex, vUv);
    // Additive luminous ribbon glow over the camera scene.
    vec3 outCol = live + draw.rgb * 0.95;
    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
