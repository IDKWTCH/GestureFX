#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uPatchTex;
uniform vec4 uRect;      // minX, minY, maxX, maxY in GL bottom-left normalized coords
uniform float uFeather;  // feather width in normalized min-dim units
uniform vec2 uResolution;

float sdBox(vec2 p, vec2 b) {
    vec2 d = abs(p) - b;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 center = (uRect.xy + uRect.zw) * 0.5;
    vec2 halfSize = max((uRect.zw - uRect.xy) * 0.5, vec2(0.002));
    vec2 p = (vUv - center) * vec2(aspect, 1.0);
    float dist = sdBox(p, halfSize * vec2(aspect, 1.0));
    float f = max(0.002, uFeather);
    float mask = 1.0 - smoothstep(-f, f, dist);
    if (mask <= 0.001) {
        discard;
    }
    vec3 rgb = texture(uPatchTex, vUv).rgb;
    fragColor = vec4(rgb * mask, mask);
}
