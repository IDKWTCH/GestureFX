#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uLiveTex;
uniform sampler2D uCleanPlateTex;
uniform sampler2D uMaskTex;
uniform sampler2D uCloneTex;

uniform int uCloakMode;      // 0 = Off, 1 = Clean-Plate Invisibility, 2 = Predator Refractive Cloak
uniform int uHasCleanPlate;  // 1 if user captured a clean-plate background
uniform int uHasClones;      // 1 if at least one clone cutout was stamped
uniform float uTime;
uniform vec2 uResolution;

float sampleMask(vec2 uv) {
    vec2 maskUv = vec2(clamp(uv.x, 0.0, 1.0), clamp(1.0 - uv.y, 0.0, 1.0));
    return texture(uMaskTex, maskUv).r;
}

void main() {
    vec3 live = texture(uLiveTex, vUv).rgb;
    vec3 base = live;

    if (uCloakMode > 0) {
        float m = smoothstep(0.32, 0.68, sampleMask(vUv));
        vec2 px = 2.5 / max(uResolution, vec2(1.0));
        float gx = sampleMask(vUv + vec2(px.x, 0.0)) - sampleMask(vUv - vec2(px.x, 0.0));
        float gy = sampleMask(vUv + vec2(0.0, px.y)) - sampleMask(vUv - vec2(0.0, px.y));
        float edge = clamp(length(vec2(gx, gy)) * 3.8, 0.0, 1.0);

        if (uCloakMode == 1) {
            // Clean-Plate Invisibility: replace person silhouette with captured empty room.
            vec3 plate = uHasCleanPlate > 0
                ? texture(uCleanPlateTex, vUv).rgb
                : live * 0.25 + vec3(0.0, 0.22, 0.28) * (0.5 + 0.5 * sin((vUv.x + vUv.y) * 90.0));
            base = mix(live, plate, m);
        } else {
            // Predator Refractive Cloak: bend background along silhouette gradient + shimmer ripple.
            float wave = sin(vUv.y * 120.0 + uTime * 9.0) * 0.004 +
                         cos(vUv.x * 85.0 - uTime * 7.0) * 0.003;
            vec2 normalOffset = vec2(gx, gy) * 0.065 + vec2(wave, -wave * 0.7);
            vec2 refrUv = clamp(vUv + normalOffset, 0.0, 1.0);
            vec2 disp = normalOffset * 0.35;

            vec3 bg;
            if (uHasCleanPlate > 0) {
                float r = texture(uCleanPlateTex, clamp(refrUv + disp, 0.0, 1.0)).r;
                float g = texture(uCleanPlateTex, refrUv).g;
                float b = texture(uCleanPlateTex, clamp(refrUv - disp, 0.0, 1.0)).b;
                bg = vec3(r, g, b);
            } else {
                float r = texture(uLiveTex, clamp(refrUv + disp, 0.0, 1.0)).r;
                float g = texture(uLiveTex, refrUv).g;
                float b = texture(uLiveTex, clamp(refrUv - disp, 0.0, 1.0)).b;
                bg = vec3(r, g, b);
            }

            float glint = edge * (0.55 + 0.45 * sin(uTime * 11.0 + vUv.y * 40.0));
            vec3 camo = bg * 1.06 + vec3(0.35, 0.90, 1.0) * glint * 0.45;
            base = mix(live, camo, m);
        }
    }

    // Clone Trail composite: stamped frozen clones appear softly layered alongside live camera.
    if (uHasClones > 0) {
        vec4 clones = texture(uCloneTex, vUv);
        if (uCloakMode > 0) {
            base = base * (1.0 - clones.a) + clones.rgb;
        } else {
            // Place frozen clones behind the live segmented person silhouette so walking feels 3D!
            float livePerson = smoothstep(0.42, 0.74, sampleMask(vUv));
            vec3 withClones = base * (1.0 - clones.a) + clones.rgb;
            base = mix(withClones, live, livePerson);
        }
    }

    fragColor = vec4(clamp(base, 0.0, 1.0), 1.0);
}
