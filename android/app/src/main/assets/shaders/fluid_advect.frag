#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uVelocityTex;
uniform sampler2D uSourceTex;
uniform vec2 uTexelSize;
uniform float uDt;
uniform float uDissipation;
uniform int uIsVelocity;

void main() {
    vec2 vel = texture(uVelocityTex, vUv).rg * 2.0 - 1.0;

    // Lightweight local curl swirl keeps ink plumes curling organically without extra Jacobi passes.
    vec2 vL = texture(uVelocityTex, vUv - vec2(uTexelSize.x, 0.0)).rg * 2.0 - 1.0;
    vec2 vR = texture(uVelocityTex, vUv + vec2(uTexelSize.x, 0.0)).rg * 2.0 - 1.0;
    vec2 vD = texture(uVelocityTex, vUv - vec2(0.0, uTexelSize.y)).rg * 2.0 - 1.0;
    vec2 vU = texture(uVelocityTex, vUv + vec2(0.0, uTexelSize.y)).rg * 2.0 - 1.0;
    float curl = (vR.y - vL.y) - (vU.x - vD.x);
    vec2 swirl = vec2(-vel.y, vel.x) * curl * 0.22;

    vec2 prevUv = clamp(vUv - (vel + swirl * 0.25) * uDt, vec2(0.0), vec2(1.0));
    vec4 src = texture(uSourceTex, prevUv);

    if (uIsVelocity == 1) {
        vec2 nextVel = clamp((src.rg * 2.0 - 1.0 + swirl * uDt) * uDissipation, vec2(-1.0), vec2(1.0));
        fragColor = vec4(nextVel * 0.5 + 0.5, 0.0, 1.0);
    } else {
        fragColor = vec4(src.rgb * uDissipation, 1.0);
    }
}
