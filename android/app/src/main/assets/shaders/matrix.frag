#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform float uTime;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    float cols = max(48.0, floor(uResolution.x / 11.0));
    float aspect = uResolution.y / max(uResolution.x, 1.0);
    vec2 grid = vec2(cols, floor(cols * aspect * 0.72));
    vec2 cell = floor(vUv * grid);
    vec2 local = fract(vUv * grid);

    vec2 sampleUv = (cell + 0.5) / grid;
    float lum = dot(texture(uTexture, sampleUv).rgb, vec3(0.299, 0.587, 0.114));

    // Falling digital rain column pulse.
    float colSpeed = 0.25 + hash21(vec2(cell.x, 7.1)) * 0.65;
    float drop = fract(vUv.y + uTime * colSpeed + hash21(vec2(cell.x, 3.7)));
    float trail = pow(1.0 - drop, 4.0);
    float head = smoothstep(0.95, 1.0, 1.0 - drop);

    // Pseudo-glyph mask inside each cell modulated by luminance.
    vec2 g = floor(local * vec2(3.0, 5.0));
    float glyphSeed = hash21(cell + floor(uTime * 6.0) * vec2(0.17, 0.29));
    float glyph = step(0.45 - lum * 0.35, hash21(g + glyphSeed * 31.0));
    float border = step(0.14, local.x) * step(local.x, 0.86) * step(0.12, local.y) * step(local.y, 0.88);
    float px = glyph * border;

    vec3 dark = vec3(0.0, 0.04, 0.02);
    vec3 green = vec3(0.05, 0.95, 0.35);
    vec3 bright = vec3(0.78, 1.0, 0.82);

    float intensity = clamp(lum * 0.95 + trail * 0.55, 0.0, 1.2);
    vec3 col = dark + green * px * intensity + bright * px * head * 0.75;
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
