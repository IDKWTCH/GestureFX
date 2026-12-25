#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform float uTime;

float luma(vec2 uv) {
    return dot(texture(uTexture, clamp(uv, 0.0, 1.0)).rgb, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec2 px = 1.5 / max(uResolution, vec2(1.0));
    float tl = luma(vUv + vec2(-px.x,  px.y));
    float tc = luma(vUv + vec2( 0.0,   px.y));
    float tr = luma(vUv + vec2( px.x,  px.y));
    float ml = luma(vUv + vec2(-px.x,  0.0));
    float mr = luma(vUv + vec2( px.x,  0.0));
    float bl = luma(vUv + vec2(-px.x, -px.y));
    float bc = luma(vUv + vec2( 0.0,  -px.y));
    float br = luma(vUv + vec2( px.x, -px.y));

    float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
    float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
    float edge = smoothstep(0.08, 0.55, length(vec2(gx, gy)));

    vec3 base = texture(uTexture, vUv).rgb * 0.16;
    float wave = 0.5 + 0.5 * sin(vUv.x * 4.0 - vUv.y * 3.0 + uTime * 2.2);
    vec3 neon = mix(vec3(0.0, 0.92, 1.0), vec3(1.0, 0.16, 0.62), wave);
    vec3 color = base + neon * edge * 1.45;
    fragColor = vec4(color, 1.0);
}
