#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform sampler2D uPrevLiveTex;
uniform sampler2D uMoshAccumTex;
uniform vec2 uResolution;
uniform float uDecay;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec2 px = 2.0 / max(uResolution, vec2(1.0));
    vec3 live = texture(uLiveTex, vUv).rgb;
    float curL = luma(live);
    float prevL = luma(texture(uPrevLiveTex, vUv).rgb);

    // Lightweight Horn-Schunck-style gradient optical flow estimate.
    float gx = luma(texture(uLiveTex, vUv + vec2(px.x, 0.0)).rgb) -
               luma(texture(uLiveTex, vUv - vec2(px.x, 0.0)).rgb);
    float gy = luma(texture(uLiveTex, vUv + vec2(0.0, px.y)).rgb) -
               luma(texture(uLiveTex, vUv - vec2(0.0, px.y)).rgb);
    float gt = curL - prevL;
    float denom = gx * gx + gy * gy + 0.025;
    vec2 flow = clamp(-gt * vec2(gx, gy) / denom * 0.032, vec2(-0.045), vec2(0.045));

    vec3 smeared = texture(uMoshAccumTex, clamp(vUv - flow, vec2(0.0), vec2(1.0))).rgb;
    float motion = smoothstep(0.035, 0.18, abs(gt));
    // Static pixels slowly refresh while strong motion melts & carries prior pixels.
    vec3 outCol = mix(live, smeared, clamp(uDecay + motion * 0.35, 0.0, 0.96));
    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
