#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTexture;
uniform vec2 uResolution;

void main() {
    vec2 px = 1.0 / max(uResolution, vec2(1.0));
    vec3 c = texture(uTexture, vUv).rgb;
    float lum = dot(c, vec3(0.299, 0.587, 0.114));

    // Local edge enhancement gives a crisp radiograph feel.
    float n1 = dot(texture(uTexture, vUv + vec2(px.x, 0.0)).rgb, vec3(0.299, 0.587, 0.114));
    float n2 = dot(texture(uTexture, vUv - vec2(px.x, 0.0)).rgb, vec3(0.299, 0.587, 0.114));
    float n3 = dot(texture(uTexture, vUv + vec2(0.0, px.y)).rgb, vec3(0.299, 0.587, 0.114));
    float n4 = dot(texture(uTexture, vUv - vec2(0.0, px.y)).rgb, vec3(0.299, 0.587, 0.114));
    float edge = abs(lum * 4.0 - (n1 + n2 + n3 + n4));

    float inv = pow(clamp(1.0 - lum, 0.0, 1.0), 1.35);
    vec3 tint = mix(vec3(0.01, 0.05, 0.09), vec3(0.75, 0.95, 1.0), clamp(inv + edge * 1.4, 0.0, 1.0));
    float vig = smoothstep(0.95, 0.25, length((vUv - 0.5) * vec2(1.1, 1.0)));
    fragColor = vec4(tint * mix(0.55, 1.0, vig), 1.0);
}
