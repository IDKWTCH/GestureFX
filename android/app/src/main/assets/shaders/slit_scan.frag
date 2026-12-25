#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform sampler2D uPrevAccumTex;
uniform int uWarpMode;    // 0 = Off, 1 = Horizontal (top->bottom), 2 = Vertical (left->right)
uniform float uScanPos;   // normalized [0, 1] progress of the sweeping line

void main() {
    vec3 live = texture(uLiveTex, vUv).rgb;
    if (uWarpMode == 0) {
        fragColor = vec4(live, 1.0);
        return;
    }

    vec3 prev = texture(uPrevAccumTex, vUv).rgb;
    float coord = (uWarpMode == 1) ? (1.0 - vUv.y) : vUv.x;
    // Pixels behind uScanPos stay frozen in the accumulated buffer; pixels ahead stay live.
    float frozen = step(coord, uScanPos);
    vec3 outCol = mix(live, prev, frozen);
    fragColor = vec4(outCol, 1.0);
}
