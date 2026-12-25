#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;

float luma(vec2 uv) {
    return dot(texture(uTexture, clamp(uv, 0.0, 1.0)).rgb, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec2 px = 1.2 / max(uResolution, vec2(1.0));
    float tl = luma(vUv + vec2(-px.x,  px.y));
    float tc = luma(vUv + vec2( 0.0,   px.y));
    float tr = luma(vUv + vec2( px.x,  px.y));
    float ml = luma(vUv + vec2(-px.x,  0.0));
    float c  = luma(vUv);
    float mr = luma(vUv + vec2( px.x,  0.0));
    float bl = luma(vUv + vec2(-px.x, -px.y));
    float bc = luma(vUv + vec2( 0.0,  -px.y));
    float br = luma(vUv + vec2( px.x, -px.y));

    float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
    float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
    float edge = clamp(length(vec2(gx, gy)) * 2.2, 0.0, 1.0);

    // Subtle cross-hatch shading in mid/dark tones.
    float hatch1 = smoothstep(0.65, 0.95, sin((vUv.x + vUv.y) * uResolution.x * 0.45));
    float hatch2 = smoothstep(0.65, 0.95, sin((vUv.x - vUv.y) * uResolution.x * 0.45));
    float shade = 1.0;
    if (c < 0.52) shade -= hatch1 * 0.25;
    if (c < 0.28) shade -= hatch2 * 0.30;

    float ink = clamp(edge * 1.15, 0.0, 1.0);
    vec3 paper = vec3(0.96, 0.94, 0.89) * shade;
    vec3 graphite = vec3(0.11, 0.11, 0.13);
    fragColor = vec4(mix(paper, graphite, ink), 1.0);
}
