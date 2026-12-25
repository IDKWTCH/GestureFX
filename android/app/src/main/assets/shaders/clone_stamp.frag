#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform sampler2D uMaskTex;

void main() {
    // MediaPipe mask originates at top-left; flip Y when sampling in GL bottom-left UV space.
    vec2 maskUv = vec2(vUv.x, 1.0 - vUv.y);
    float rawMask = texture(uMaskTex, maskUv).r;
    float alpha = smoothstep(0.38, 0.72, rawMask);
    if (alpha <= 0.01) {
        discard;
    }
    vec3 rgb = texture(uLiveTex, vUv).rgb;
    fragColor = vec4(rgb * alpha, alpha);
}
