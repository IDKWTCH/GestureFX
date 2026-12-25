#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform samplerExternalOES uExternalTex;
uniform mat4 uTexMatrix;
uniform vec2 uCropScale;
uniform float uMirrorX;

void main() {
    // Work in upright screen space [0,1] first so mirroring & aspect crop stay rotation-invariant.
    vec2 uv = vUv;
    if (uMirrorX > 0.5) {
        uv.x = 1.0 - uv.x;
    }
    vec2 cropped = (uv - 0.5) * uCropScale + 0.5;
    vec2 texCoord = (uTexMatrix * vec4(cropped, 0.0, 1.0)).xy;
    fragColor = texture(uExternalTex, texCoord);
}
