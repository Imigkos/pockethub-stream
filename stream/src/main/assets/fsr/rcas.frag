#version 300 es
// PocketHub Stream: AMD FidelityFX Super Resolution 1.0, RCAS (robust contrast adaptive sharpening) with its
// noise damping, the FsrRcasF path of ffx_fsr1.h written out for GLSL ES 3.00 (MIT, see assets/fsr/LICENSE.txt).
// Reads EASU's output (top row first) and draws to the window (bottom row first) at the same size.
precision highp float;
precision highp int;

uniform highp sampler2D uSrc;
// RCAS sharpness as a linear amount: 1.0 is the strongest, 0.0 turns sharpening off.
uniform float uSharp;
out vec4 outColor;

#define FSR_RCAS_LIMIT (0.25 - (1.0 / 16.0))

void main() {
    ivec2 size = textureSize(uSrc, 0);
    ivec2 mx = size - 1;
    ivec2 sp = ivec2(int(gl_FragCoord.x), mx.y - int(gl_FragCoord.y));
    //    b
    //  d e f
    //    h
    vec3 b = texelFetch(uSrc, clamp(sp + ivec2(0, -1), ivec2(0), mx), 0).rgb;
    vec3 d = texelFetch(uSrc, clamp(sp + ivec2(-1, 0), ivec2(0), mx), 0).rgb;
    vec3 e = texelFetch(uSrc, clamp(sp, ivec2(0), mx), 0).rgb;
    vec3 f = texelFetch(uSrc, clamp(sp + ivec2(1, 0), ivec2(0), mx), 0).rgb;
    vec3 h = texelFetch(uSrc, clamp(sp + ivec2(0, 1), ivec2(0), mx), 0).rgb;
    // Luma times 2.
    float bL = b.b * 0.5 + (b.r * 0.5 + b.g);
    float dL = d.b * 0.5 + (d.r * 0.5 + d.g);
    float eL = e.b * 0.5 + (e.r * 0.5 + e.g);
    float fL = f.b * 0.5 + (f.r * 0.5 + f.g);
    float hL = h.b * 0.5 + (h.r * 0.5 + h.g);
    // Noise detection: less sharpening on noise, such as video compression grain.
    float nz = 0.25 * bL + 0.25 * dL + 0.25 * fL + 0.25 * hL - eL;
    float range = max(max(max(bL, dL), max(eL, fL)), hL) - min(min(min(bL, dL), min(eL, fL)), hL);
    nz = clamp(abs(nz) / max(range, 1.0 / 4096.0), 0.0, 1.0);
    nz = -0.5 * nz + 1.0;
    // Min and max of the ring.
    vec3 mn4 = min(min(b, d), min(f, h));
    vec3 mx4 = max(max(b, d), max(f, h));
    // Limiters: the most the lobe can be without clipping.
    vec3 hitMin = min(mn4, e) / max(4.0 * mx4, vec3(1.0 / 4096.0));
    vec3 hitMax = (1.0 - max(mx4, e)) / (4.0 * mn4 - 4.0 - 1.0 / 4096.0);
    vec3 lobeRGB = max(-hitMin, hitMax);
    float lobe = max(-FSR_RCAS_LIMIT, min(max(max(lobeRGB.r, lobeRGB.g), lobeRGB.b), 0.0)) * uSharp;
    lobe *= nz;
    vec3 c = (lobe * b + lobe * d + lobe * h + lobe * f + e) / (4.0 * lobe + 1.0);
    outColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
