package com.asiman.kudryashkacam.gl

/**
 * GLSL ES 3.00 shaders shared by the live viewfinder and the still-image pipeline.
 * Both paths run the same colour grade, LUT, sharpening and portrait preview code,
 * so what the user sees in preview is what gets baked into the saved photo.
 */
object GlShaders {

    const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    private const val FRAGMENT_BODY = """
uniform vec3 uFilterTone;      // temperature, tint, saturation
uniform vec3 uFilterContrast;  // contrast, fade, sharpen
uniform vec3 uFilterShadow;    // shadows lift, highlights roll, vignette
uniform float uGrain;
uniform vec2 uUvScale;
uniform vec2 uTexel;
uniform float uPeaking;
uniform float uMirror;
uniform float uPortrait;
uniform float uAspect;
uniform float uSeed;

uniform sampler3D uLut;
uniform float uHasLut;
uniform float uLutSize;
uniform float uLutStrength;
uniform vec3 uLutDomainMin;
uniform vec3 uLutDomainMax;

out vec4 fragColor;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 sampleSource(vec2 uv) {
#ifdef USE_OES
    vec2 t = (uTexMatrix * vec4(uv, 0.0, 1.0)).xy;
    return texture(uTex, t).rgb;
#else
    return texture(uTex, uv).rgb;
#endif
}

vec3 applyLut(vec3 c) {
    if (uHasLut < 0.5 || uLutStrength <= 0.001) return c;
    vec3 range = max(uLutDomainMax - uLutDomainMin, vec3(1.0e-5));
    vec3 n = clamp((c - uLutDomainMin) / range, 0.0, 1.0);
    vec3 coord = (n * (uLutSize - 1.0) + 0.5) / uLutSize;
    vec3 mapped = clamp(texture(uLut, coord).rgb, 0.0, 1.0);
    return mix(c, mapped, clamp(uLutStrength, 0.0, 1.0));
}

vec3 gradeColor(vec3 inputColor) {
    vec3 c = inputColor;
    float l = luma(c);

    // White balance: temperature pushes R/B in opposite directions, tint moves G.
    c.r *= 1.0 + uFilterTone.x * 0.42;
    c.b *= 1.0 - uFilterTone.x * 0.42;
    c.g *= 1.0 + uFilterTone.y * 0.32;

    // Saturation around luminance.
    l = luma(c);
    c = mix(vec3(l), c, 1.0 + uFilterTone.z);

    // Contrast around mid grey.
    c = (c - 0.5) * (1.0 + uFilterContrast.x) + 0.5;

    // Lifted shadows add a cool tint; rolled highlights recover bright detail.
    l = luma(c);
    float shadowMask = 1.0 - smoothstep(0.0, 0.58, l);
    c += uFilterShadow.x * shadowMask * vec3(0.92, 1.0, 1.08);
    float highlightMask = smoothstep(0.55, 1.0, l);
    c -= uFilterShadow.y * highlightMask * vec3(0.95, 0.85, 0.60) * 0.55;

    // Matte fade: raise blacks and compress whites.
    float fade = max(uFilterContrast.y, 0.0) + min(uFilterContrast.y, 0.0) * 0.35;
    c = c * (1.0 - fade * 0.42) + fade;

    // Portrait preview: gentle warm centre and soft skin-tone bias.
    if (uPortrait > 0.5) {
        vec2 pc = vUv - vec2(0.5);
        float centre = 1.0 - smoothstep(0.15, 0.82, length(pc * vec2(1.0, 1.15)));
        c = mix(c, c * vec3(1.035, 1.005, 0.97) + vec3(0.012, 0.006, 0.0), 0.35 + 0.35 * centre);
    }

    c = clamp(c, 0.0, 1.0);
    c = applyLut(c);
    return clamp(c, 0.0, 1.0);
}

vec3 gradeAt(vec2 uv) {
    return gradeColor(sampleSource(uv));
}

void main() {
    vec2 baseUv = (vUv - 0.5) * uUvScale + 0.5;
    if (uMirror > 0.5) {
        baseUv.x = 1.0 - baseUv.x;
    }

    vec3 c = gradeAt(baseUv);

    // Unsharp mask after colour and LUT, using the same pipeline for neighbours.
    float sharpen = uFilterContrast.z;
    if (sharpen > 0.001) {
        vec3 n1 = gradeAt(baseUv + vec2(uTexel.x, 0.0));
        vec3 n2 = gradeAt(baseUv - vec2(uTexel.x, 0.0));
        vec3 n3 = gradeAt(baseUv + vec2(0.0, uTexel.y));
        vec3 n4 = gradeAt(baseUv - vec2(0.0, uTexel.y));
        vec3 blur = (n1 + n2 + n3 + n4) * 0.25;
        c = clamp(c + (c - blur) * sharpen * 2.2, 0.0, 1.0);
    }

    // Focus peaking: highlight high-contrast edges. It never alters saved photos.
    if (uPeaking > 0.5) {
        float lc = luma(sampleSource(baseUv));
        float lr = luma(sampleSource(baseUv + vec2(uTexel.x, 0.0)));
        float ll = luma(sampleSource(baseUv - vec2(uTexel.x, 0.0)));
        float lu = luma(sampleSource(baseUv + vec2(0.0, uTexel.y)));
        float ld = luma(sampleSource(baseUv - vec2(0.0, uTexel.y)));
        float gx = lr - ll;
        float gy = lu - ld;
        float edge = smoothstep(0.055, 0.22, sqrt(gx * gx + gy * gy));
        c = mix(c, vec3(1.0, 0.82, 0.25), edge * 0.88);
    }

    // Vignette relative to the visible frame, not to the raw camera buffer.
    float vig = uFilterShadow.z + uPortrait * 0.10;
    vec2 vp = (vUv - 0.5) * vec2(uAspect, 1.0);
    float dist = length(vp) / 0.72;
    c *= 1.0 - vig * smoothstep(0.38, 1.08, dist);

    // Deterministic luminance grain.
    if (uGrain > 0.001) {
        float g = hash12(gl_FragCoord.xy + vec2(uSeed * 37.0, uSeed * 91.0)) - 0.5;
        c += g * uGrain * 0.16;
    }

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

    val EXTERNAL_FRAGMENT_SHADER: String = """#version 300 es
#define USE_OES 1
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
precision highp sampler3D;

uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
in vec2 vUv;
""" + FRAGMENT_BODY

    val IMAGE_FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp sampler3D;

uniform sampler2D uTex;
in vec2 vUv;
""" + FRAGMENT_BODY
}
