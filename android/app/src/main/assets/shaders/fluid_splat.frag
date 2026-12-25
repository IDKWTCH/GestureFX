#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTargetTex;
uniform vec2 uPoint;       // GL normalized [0, 1] splat center
uniform vec3 uColorOrVel;  // for dye: RGB pigment; for velocity: (vel.x, vel.y, 0)
uniform float uRadius;
uniform int uIsVelocity;   // 1 = bias-encoded RGBA8 velocity field, 0 = ink dye field

void main() {
    vec4 existing = texture(uTargetTex, vUv);
    vec2 d = vUv - uPoint;
    float falloff = exp(-dot(d, d) / max(uRadius * uRadius, 1e-5));

    if (uIsVelocity == 1) {
        vec2 vel = existing.rg * 2.0 - 1.0;
        vel += uColorOrVel.xy * falloff;
        vel = clamp(vel, vec2(-1.0), vec2(1.0));
        fragColor = vec4(vel * 0.5 + 0.5, 0.0, 1.0);
    } else {
        vec3 dye = clamp(existing.rgb + uColorOrVel * falloff, 0.0, 1.0);
        fragColor = vec4(dye, 1.0);
    }
}
