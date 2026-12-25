#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uCanvasTex;
uniform vec2 uSegA;       // GL normalized [0, 1] segment start
uniform vec2 uSegB;       // GL normalized [0, 1] segment end
uniform vec3 uBrushColor;
uniform float uBrushSize;
uniform float uFade;      // e.g. 0.996 slow decay, 1.0 persistent
uniform vec2 uResolution;
uniform int uHasSegment;

float sdSegment(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

void main() {
    vec4 prev = texture(uCanvasTex, vUv) * uFade;
    if (uHasSegment == 0) {
        fragColor = prev;
        return;
    }

    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 scale = vec2(aspect, 1.0);
    float d = sdSegment(vUv * scale, uSegA * scale, uSegB * scale);

    float core = smoothstep(uBrushSize, uBrushSize * 0.15, d);
    float glow = exp(-d * 110.0) * 0.85;
    vec3 stroke = uBrushColor * (glow * 0.85) + mix(uBrushColor, vec3(1.0), 0.7) * core;
    float alpha = clamp(core + glow * 0.55, 0.0, 1.0);

    vec3 outRgb = max(prev.rgb, stroke);
    float outA = max(prev.a, alpha);
    fragColor = vec4(clamp(outRgb, 0.0, 1.0), clamp(outA, 0.0, 1.0));
}
