#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform float uTime;

void main() {
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    vec2 p = (vUv - 0.5) * vec2(aspect, 1.0);
    float r = length(p);
    float angle = atan(p.y, p.x) + uTime * 0.25;

    // 8-segment Mirror Dimension kaleidoscope fold.
    float segments = 8.0;
    float slice = 6.2831853 / segments;
    angle = mod(angle, slice);
    angle = abs(angle - slice * 0.5);

    vec2 folded = vec2(cos(angle), sin(angle)) * r;
    vec2 sampleUv = clamp(folded / vec2(aspect, 1.0) + 0.5, vec2(0.0), vec2(1.0));
    vec3 col = texture(uTexture, sampleUv).rgb;

    // Subtle geometric shard glint lines.
    float seam = exp(-min(angle, slice * 0.5 - angle) * 90.0) * 0.28;
    col += mix(vec3(0.15, 0.85, 1.0), vec3(1.0, 0.78, 0.35), 0.5 + 0.5 * sin(uTime * 1.8)) * seam;
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
