package com.example.game.render

// ============================================================================
// SECTION: POST-PROCESS SHADERS — Deferred SSR, Horizon SSAO, Shadow-Mapped
// Volumetric God-Rays, Bilateral Denoiser, HDR Bloom & FXAA+CAS+ACES Composite
// ============================================================================

object PostProcessShaders {

    /**
     * Fullscreen triangle/quad vertex shader using aPos.xy directly to generate exact
     * OpenGL FBO UVs [0..1] (bottom-left = 0,0, top-right = 1,1).
     */
    const val FULLSCREEN_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos.xy * 0.5 + 0.5;
            gl_Position = vec4(aPos.xy, 0.0, 1.0);
        }
    """

    /**
     * Pass 2a: Full-Screen Deferred Screen-Space Reflections (SSR) + Horizon SSAO.
     * Reads opaque linear HDR color (alpha = per-pixel ssrMask) and 24-bit depth buffer,
     * reconstructs discontinuity-safe view-space normals, applies 8-tap rotated SSAO,
     * and raymarches view-space SSR with 4-step binary intersection refinement.
     */
    const val DEFERRED_SSR_SSAO_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uColorTex;
        uniform sampler2D uDepthTex;
        uniform mat4 uProj;
        uniform mat4 uInvProj;
        uniform vec2 uScreenSize;
        uniform float uHdrScale;
        uniform float uEnableSsr;
        uniform float uEnableSsao;
        uniform int uSsrSteps;

        out vec4 fragColor;

        const vec2 SSAO_SPIRAL[8] = vec2[8](
            vec2( 0.250,  0.000),
            vec2(-0.275,  0.295),
            vec2( 0.045, -0.495),
            vec2( 0.435,  0.415),
            vec2(-0.685, -0.095),
            vec2( 0.485, -0.640),
            vec2( 0.145,  0.865),
            vec2(-0.790, -0.585)
        );

        float ign(vec2 p) {
            return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
        }

        vec3 viewPosFromDepth(vec2 uv, float depth) {
            vec4 clip = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
            vec4 vp = uInvProj * clip;
            return vp.xyz / max(vp.w, 1e-5);
        }

        void main() {
            vec4 rawColor = texture(uColorTex, vUv);
            float depth = texture(uDepthTex, vUv).r;

            // Sky dome / far background bypasses SSAO and SSR cleanly
            if (depth >= 0.99985) {
                fragColor = rawColor;
                return;
            }

            float invScale = 1.0 / max(uHdrScale, 0.001);
            vec3 hdrCol = rawColor.rgb * invScale;
            float ssrMask = rawColor.a;

            if (uEnableSsao < 0.5 && (uEnableSsr < 0.5 || ssrMask < 0.03)) {
                fragColor = rawColor;
                return;
            }

            vec2 texel = 1.0 / max(uScreenSize, vec2(1.0));
            vec3 P = viewPosFromDepth(vUv, depth);
            float viewDist = max(-P.z, 0.15);

            // Minimum-difference 4-neighbor view-space normal reconstruction (prevents silhouette halos)
            float dL = texture(uDepthTex, vUv - vec2(texel.x, 0.0)).r;
            float dR = texture(uDepthTex, vUv + vec2(texel.x, 0.0)).r;
            float dD = texture(uDepthTex, vUv - vec2(0.0, texel.y)).r;
            float dU = texture(uDepthTex, vUv + vec2(0.0, texel.y)).r;

            vec3 pL = viewPosFromDepth(vUv - vec2(texel.x, 0.0), dL);
            vec3 pR = viewPosFromDepth(vUv + vec2(texel.x, 0.0), dR);
            vec3 pD = viewPosFromDepth(vUv - vec2(0.0, texel.y), dD);
            vec3 pU = viewPosFromDepth(vUv + vec2(0.0, texel.y), dU);

            vec3 dPdx = (abs(pR.z - P.z) < abs(P.z - pL.z)) ? (pR - P) : (P - pL);
            vec3 dPdy = (abs(pU.z - P.z) < abs(P.z - pD.z)) ? (pU - P) : (P - pD);
            vec3 N = normalize(cross(dPdx, dPdy) + vec3(0.0, 0.0, 1e-5));
            vec3 V = normalize(-P);
            if (dot(N, V) < 0.0) N = -N;

            float jitter = ign(gl_FragCoord.xy);

            // 1. 8-Tap Rotated Horizon SSAO for grounded crevices, architecture corners & character gear
            if (uEnableSsao > 0.5 && viewDist < 115.0) {
                float aoRadiusWorld = clamp(viewDist * 0.036, 0.20, 1.35);
                // Convert world radius to UV radius using projection X/Y scale
                vec2 uvRadius = vec2(uProj[0][0], uProj[1][1]) * (aoRadiusWorld / viewDist) * 0.5;
                uvRadius = clamp(uvRadius, texel * 2.5, vec2(0.048));

                float ang = jitter * 6.2831853;
                float ca = cos(ang);
                float sa = sin(ang);
                mat2 rot = mat2(ca, -sa, sa, ca);

                float occ = 0.0;
                for (int i = 0; i < 8; i++) {
                    vec2 ofs = (rot * SSAO_SPIRAL[i]) * uvRadius;
                    vec2 sUv = clamp(vUv + ofs, vec2(0.002), vec2(0.998));
                    float sDepth = texture(uDepthTex, sUv).r;
                    if (sDepth < 0.99985) {
                        vec3 S = viewPosFromDepth(sUv, sDepth);
                        vec3 diff = S - P;
                        float dist = length(diff);
                        float nd = dot(N, diff / max(dist, 0.001));
                        float rangeFade = smoothstep(0.0, 1.0, aoRadiusWorld / max(abs(P.z - S.z), 0.01));
                        float distAtten = 1.0 / (1.0 + dist * dist * 0.35);
                        occ += max(nd - 0.14, 0.0) * rangeFade * distAtten;
                    }
                }
                float aoFade = 1.0 - smoothstep(48.0, 110.0, viewDist);
                float ao = mix(1.0, clamp(1.0 - (occ / 8.0) * 1.48, 0.40, 1.0), aoFade);
                hdrCol *= ao;
            }

            // 2. Binary-Refined View-Space Screen-Space Reflections (SSR)
            if (uEnableSsr > 0.5 && ssrMask > 0.035 && viewDist < 120.0) {
                vec3 R = reflect(-V, N);
                // Rays pointing back behind the camera cannot be traced in screen space
                float dirFade = 1.0 - smoothstep(-0.08, 0.32, R.z);
                if (dirFade > 0.01) {
                    float stepLen = clamp(viewDist * 0.024, 0.12, 0.58);
                    vec3 prevPos = P + N * 0.03;
                    vec3 rayPos = prevPos + R * (stepLen * (0.45 + jitter * 0.65));

                    bool hit = false;
                    vec2 hitUv = vUv;
                    for (int i = 0; i < 20; i++) {
                        if (i >= uSsrSteps) break;
                        vec4 clip = uProj * vec4(rayPos, 1.0);
                        if (clip.w <= 0.08) break;
                        vec3 ndc = clip.xyz / clip.w;
                        vec2 ruv = ndc.xy * 0.5 + 0.5;
                        if (ruv.x < 0.005 || ruv.x > 0.995 || ruv.y < 0.005 || ruv.y > 0.995) break;

                        float sDepth = texture(uDepthTex, ruv).r;
                        if (sDepth < 0.99985) {
                            vec3 sPos = viewPosFromDepth(ruv, sDepth);
                            float dz = sPos.z - rayPos.z; // positive when ray passed behind surface
                            float thickness = stepLen * 2.1 + 0.24;
                            if (dz > 0.0 && dz < thickness) {
                                // 4-step binary search refinement for razor-clean reflections
                                vec3 lo = prevPos;
                                vec3 hi = rayPos;
                                vec2 bestUv = ruv;
                                for (int b = 0; b < 4; b++) {
                                    vec3 mid = 0.5 * (lo + hi);
                                    vec4 mClip = uProj * vec4(mid, 1.0);
                                    if (mClip.w <= 0.05) break;
                                    vec2 mUv = (mClip.xy / mClip.w) * 0.5 + 0.5;
                                    float mDepth = texture(uDepthTex, clamp(mUv, vec2(0.002), vec2(0.998))).r;
                                    vec3 mSurf = viewPosFromDepth(clamp(mUv, vec2(0.002), vec2(0.998)), mDepth);
                                    if (mid.z < mSurf.z) {
                                        hi = mid;
                                        bestUv = mUv;
                                    } else {
                                        lo = mid;
                                    }
                                }
                                hitUv = clamp(bestUv, vec2(0.003), vec2(0.997));
                                hit = true;
                                break;
                            }
                        }
                        prevPos = rayPos;
                        rayPos += R * stepLen;
                        stepLen *= 1.24;
                    }

                    if (hit) {
                        vec3 reflCol = texture(uColorTex, hitUv).rgb * invScale;
                        // Soft screen-border fade so reflections never clip harshly at edges
                        float edgeFade = smoothstep(0.0, 0.14, hitUv.x) * smoothstep(1.0, 0.86, hitUv.x)
                                       * smoothstep(0.0, 0.14, hitUv.y) * smoothstep(1.0, 0.86, hitUv.y);
                        float fres = 0.14 + 0.86 * pow(1.0 - max(dot(N, V), 0.0), 3.6);
                        float distFade = 1.0 - smoothstep(65.0, 120.0, viewDist);
                        float blend = clamp(ssrMask * fres * edgeFade * dirFade * distFade * 0.82, 0.0, 0.80);
                        hdrCol = mix(hdrCol, reflCol, blend);
                    }
                }
            }

            fragColor = vec4(hdrCol * uHdrScale, ssrMask);
        }
    """

    /**
     * Pass 3a: Half-Resolution True Shadow-Mapped Volumetric Lighting (Crepuscular Sun Shafts / God-Rays)
     * + Atmospheric Mie Scattering + Studio Volumetric Rim Cone in Lobby mode.
     */
    const val VOLUMETRIC_LIGHT_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uDepthTex;
        uniform sampler2D uShadowMap;
        uniform float uShadowMapActive;
        uniform mat4 uInvViewProj;
        uniform mat4 uLightViewProj;
        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uFogColor;
        uniform float uTime;
        uniform float uOvercast;
        uniform float uFogDensity;
        uniform float uLightningFlash;
        uniform float uIsNight;
        uniform int uVolSteps;
        uniform float uHdrScale;
        uniform float uStudioMode;

        out vec4 fragColor;

        float ign(vec2 p) {
            return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
        }

        float hash21(vec2 p) {
            p = fract(p * vec2(127.1, 311.7));
            p += dot(p, p + 34.5);
            return fract(p.x * p.y);
        }

        float vNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(
                mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
                mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
                f.y
            );
        }

        vec3 toLinear(vec3 c) {
            return pow(max(c, vec3(0.0008)), vec3(2.2));
        }

        vec3 worldPosFromDepth(vec2 uv, float depth) {
            vec4 clip = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
            vec4 wp = uInvViewProj * clip;
            return wp.xyz / max(wp.w, 1e-5);
        }

        float sampleShadowVisibility(vec3 wp) {
            if (uShadowMapActive < 0.5) return 0.72;
            vec4 lp = uLightViewProj * vec4(wp, 1.0);
            vec3 proj = lp.xyz / max(lp.w, 1e-5) * 0.5 + 0.5;
            if (proj.x <= 0.01 || proj.x >= 0.99 || proj.y <= 0.01 || proj.y >= 0.99 || proj.z > 0.995) {
                // Smoothly modulate distant air outside shadow cascade with drifting cloud shafts
                float cloudShaft = smoothstep(0.32, 0.78, vNoise(wp.xz * 0.012 + vec2(uTime * 0.03, uTime * 0.015)));
                return mix(0.28, 0.86, cloudShaft);
            }
            float mapD = texture(uShadowMap, proj.xy).r;
            return (proj.z - 0.0028 <= mapD) ? 1.0 : 0.06;
        }

        void main() {
            float sceneDepth = texture(uDepthTex, vUv).r;
            vec3 farWp = worldPosFromDepth(vUv, 1.0);
            vec3 rayDir = normalize(farWp - uCamPos);
            float jitter = ign(gl_FragCoord.xy);

            // Lobby Studio Mode: subtle cinematic overhead spotlight volume & drifting hangar haze
            if (uStudioMode > 0.5) {
                float maxDist = (sceneDepth < 0.99985) ? min(length(worldPosFromDepth(vUv, sceneDepth) - uCamPos), 7.5) : 7.5;
                vec3 keyLight = vec3(1.5, 4.6, -1.6);
                vec3 rimLight = vec3(-2.1, 3.2, -2.0);
                float accumWarm = 0.0;
                float accumCool = 0.0;
                int steps = 10;
                float dt = maxDist / float(steps);
                for (int i = 0; i < 10; i++) {
                    float t = (float(i) + jitter) * dt;
                    vec3 p = uCamPos + rayDir * t;
                    // Overhead warm golden spotlight cone
                    vec3 dk = p - keyLight;
                    float distK = length(dk);
                    float coneK = smoothstep(0.62, 0.96, dot(normalize(dk), normalize(vec3(-0.32, -0.90, 0.30))));
                    float dust = 0.65 + 0.35 * vNoise(p.xy * 1.4 + vec2(uTime * 0.08, -uTime * 0.05));
                    accumWarm += coneK * dust / (1.0 + distK * distK * 0.18) * dt;

                    // Cool tactical cyan rim haze behind operative
                    vec3 dr = p - rimLight;
                    float distR = length(dr);
                    float coneR = smoothstep(0.55, 0.94, dot(normalize(dr), normalize(vec3(0.42, -0.78, 0.45))));
                    accumCool += coneR * dust / (1.0 + distR * distR * 0.24) * dt;
                }
                vec3 studioVol = vec3(1.05, 0.80, 0.52) * accumWarm * 0.042
                               + vec3(0.28, 0.62, 0.96) * accumCool * 0.038;
                fragColor = vec4(min(studioVol, vec3(0.26)) * uHdrScale, 1.0);
                return;
            }

            // World Match Mode: True Shadow-Mapped Volumetric Crepuscular Sun Shafts
            float maxDist = 115.0;
            if (sceneDepth < 0.99985) {
                vec3 hitWp = worldPosFromDepth(vUv, sceneDepth);
                maxDist = min(length(hitWp - uCamPos), 115.0);
            }

            vec3 sun = normalize(uSunDir);
            float cosTheta = dot(rayDir, sun);

            // Henyey-Greenstein Mie forward scattering phase function (crisp sun shafts when looking toward sun)
            const float G = 0.72;
            const float G2 = G * G;
            float hg = (1.0 - G2) / (4.0 * 3.14159265 * pow(max(1.0 + G2 - 2.0 * G * cosTheta, 0.06), 1.5));
            float phase = clamp(hg * 0.62 + 0.085, 0.08, 2.35);

            int steps = max(uVolSteps, 6);
            float stepLen = maxDist / float(steps);
            float sunlitAccum = 0.0;
            float ambientAccum = 0.0;

            for (int i = 0; i < 20; i++) {
                if (i >= steps) break;
                float t = (float(i) + jitter) * stepLen;
                vec3 p = uCamPos + rayDir * t;

                // Physically denser moist valley haze near ground/water, thinning at altitude
                float heightDensity = exp(-max(p.y - 1.5, 0.0) * 0.030);
                float weatherDensity = 0.48 + uFogDensity * 1.15 + uOvercast * 0.22;
                float localDensity = heightDensity * weatherDensity;

                float vis = sampleShadowVisibility(p);
                // Distance extinction so near air stays transparent and mid-ground shafts shine
                float distWeight = smoothstep(2.0, 14.0, t) * exp(-t * 0.011);
                sunlitAccum += vis * localDensity * distWeight * stepLen;
                ambientAccum += localDensity * distWeight * stepLen;
            }

            vec3 linSun = toLinear(uSunColor);
            vec3 linFog = toLinear(uFogColor);
            float clearFactor = 1.0 - uOvercast * 0.68;
            float nightFactor = (uIsNight > 0.5) ? 0.34 : 1.0;

            vec3 sunShafts = linSun * (sunlitAccum * 0.0105 * phase * clearFactor * nightFactor);
            vec3 mistScatter = mix(linFog, linSun * 0.55 + linFog * 0.45, 0.22) * (ambientAccum * 0.0022 * (0.25 + uFogDensity * 0.95));
            vec3 stormFlash = vec3(0.50, 0.68, 0.96) * (uLightningFlash * ambientAccum * 0.006);

            vec3 volCol = min(sunShafts + mistScatter + stormFlash, vec3(0.62));
            fragColor = vec4(volCol * uHdrScale, 1.0);
        }
    """

    /**
     * Pass 3b: Depth-Aware Cross-Bilateral Denoiser for half-res Volumetric Buffer.
     * Smooths out raymarch dither noise while preserving crisp silhouettes around buildings & soldiers.
     */
    const val BILATERAL_BLUR_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uVolTex;
        uniform sampler2D uDepthTex;
        uniform vec2 uVolTexelSize;

        out vec4 fragColor;

        float linearDepth(float d) {
            // Monotonic depth weighting without needing near/far uniforms
            return 1.0 / max(1.0001 - d, 0.0001);
        }

        void main() {
            float centerD = linearDepth(texture(uDepthTex, vUv).r);
            vec3 accum = vec3(0.0);
            float wSum = 0.0;

            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 ofs = vec2(float(x), float(y)) * uVolTexelSize * 1.35;
                    vec2 sUv = clamp(vUv + ofs, vec2(0.002), vec2(0.998));
                    vec3 sCol = texture(uVolTex, sUv).rgb;
                    float sD = linearDepth(texture(uDepthTex, sUv).r);
                    float spatialW = (x == 0 && y == 0) ? 1.0 : ((x == 0 || y == 0) ? 0.65 : 0.40);
                    float depthDiff = abs(sD - centerD) / max(centerD, 1.0);
                    float depthW = exp(-depthDiff * 14.0);
                    float w = spatialW * depthW;
                    accum += sCol * w;
                    wSum += w;
                }
            }
            fragColor = vec4(accum / max(wSum, 1e-4), 1.0);
        }
    """

    /**
     * Pass 4a: Quarter-Resolution Soft-Knee HDR Bloom Bright-Pass Extraction.
     * Isolates genuine HDR peaks (sun glints, muzzle flashes, tracers, storm wall, visor highlights).
     */
    const val BLOOM_EXTRACT_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uHdrTex;
        uniform vec2 uHdrTexelSize;
        uniform float uHdrScale;

        out vec4 fragColor;

        vec3 sampleHdr(vec2 uv) {
            return texture(uHdrTex, clamp(uv, vec2(0.002), vec2(0.998))).rgb / max(uHdrScale, 0.001);
        }

        void main() {
            // 4-tap box downsample prevents sub-pixel specular flicker
            vec2 o = uHdrTexelSize * 1.25;
            vec3 c = 0.25 * (
                sampleHdr(vUv + vec2(-o.x, -o.y)) +
                sampleHdr(vUv + vec2( o.x, -o.y)) +
                sampleHdr(vUv + vec2(-o.x,  o.y)) +
                sampleHdr(vUv + vec2( o.x,  o.y))
            );
            c = min(c, vec3(6.0)); // clamp fireflies

            float lum = max(c.r, max(c.g, c.b));
            const float threshold = 1.02;
            const float knee = 0.45;
            float soft = clamp(lum - threshold + knee, 0.0, 2.0 * knee);
            soft = (soft * soft) / (4.0 * knee + 1e-4);
            float contrib = max(soft, lum - threshold) / max(lum, 1e-4);
            vec3 bright = c * max(contrib, 0.0);

            fragColor = vec4(bright * uHdrScale, 1.0);
        }
    """

    /**
     * Pass 4b/4c: Separable 9-Tap Gaussian Blur for silky HDR Bloom halos.
     */
    const val BLOOM_BLUR_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uTex;
        uniform vec2 uTexelDir;

        out vec4 fragColor;

        void main() {
            vec3 res = texture(uTex, vUv).rgb * 0.22702703;
            res += texture(uTex, clamp(vUv + uTexelDir * 1.38461538, vec2(0.002), vec2(0.998))).rgb * 0.31621622;
            res += texture(uTex, clamp(vUv - uTexelDir * 1.38461538, vec2(0.002), vec2(0.998))).rgb * 0.31621622;
            res += texture(uTex, clamp(vUv + uTexelDir * 3.23076923, vec2(0.002), vec2(0.998))).rgb * 0.07027027;
            res += texture(uTex, clamp(vUv - uTexelDir * 3.23076923, vec2(0.002), vec2(0.998))).rgb * 0.07027027;
            fragColor = vec4(res, 1.0);
        }
    """

    /**
     * Pass 5: Final Presentation Composite -> Screen (FBO 0).
     * Combines Linear HDR Scene + Volumetric God-Rays + HDR Bloom,
     * applies FXAA 3.11 edge anti-aliasing + subtle CAS micro-sharpening,
     * ACES Filmic Tone Mapping, subtle vignette, Linear->sRGB gamma & 8-bit IGN dithering.
     */
    const val FINAL_COMPOSITE_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;

        uniform sampler2D uHdrTex;
        uniform sampler2D uVolTex;
        uniform sampler2D uBloomTex;
        uniform vec2 uScreenSize;
        uniform float uHdrScale;
        uniform float uBloomIntensity;
        uniform float uExposure;
        uniform float uVignetteStrength;

        out vec4 fragColor;

        float ign(vec2 p) {
            return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
        }

        vec3 acesFilm(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        float lumaFromHdr(vec3 hdr) {
            vec3 tm = hdr / (hdr + vec3(1.0));
            return dot(tm, vec3(0.299, 0.587, 0.114));
        }

        void main() {
            float invScale = 1.0 / max(uHdrScale, 0.001);
            vec2 texel = 1.0 / max(uScreenSize, vec2(1.0));

            vec3 rgbM  = texture(uHdrTex, vUv).rgb * invScale;
            vec3 rgbNW = texture(uHdrTex, vUv + vec2(-texel.x, -texel.y)).rgb * invScale;
            vec3 rgbNE = texture(uHdrTex, vUv + vec2( texel.x, -texel.y)).rgb * invScale;
            vec3 rgbSW = texture(uHdrTex, vUv + vec2(-texel.x,  texel.y)).rgb * invScale;
            vec3 rgbSE = texture(uHdrTex, vUv + vec2( texel.x,  texel.y)).rgb * invScale;

            float lumaM  = lumaFromHdr(rgbM);
            float lumaNW = lumaFromHdr(rgbNW);
            float lumaNE = lumaFromHdr(rgbNE);
            float lumaSW = lumaFromHdr(rgbSW);
            float lumaSE = lumaFromHdr(rgbSE);

            float lumaMin = min(lumaM, min(min(lumaNW, lumaNE), min(lumaSW, lumaSE)));
            float lumaMax = max(lumaM, max(max(lumaNW, lumaNE), max(lumaSW, lumaSE)));
            float lumaRange = lumaMax - lumaMin;

            vec3 sceneHdr = rgbM;

            // Fast FXAA 3.11 edge smoothing on high-contrast silhouette edges
            if (lumaRange > max(0.048, lumaMax * 0.115)) {
                vec2 dir;
                dir.x = -((lumaNW + lumaNE) - (lumaSW + lumaSE));
                dir.y =  ((lumaNW + lumaSW) - (lumaNE + lumaSE));

                float dirReduce = max((lumaNW + lumaNE + lumaSW + lumaSE) * 0.03125, 0.0078125);
                float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
                dir = clamp(dir * rcpDirMin, vec2(-5.0), vec2(5.0)) * texel;

                vec3 rgbA = 0.5 * (
                    texture(uHdrTex, clamp(vUv + dir * (1.0 / 3.0 - 0.5), vec2(0.001), vec2(0.999))).rgb +
                    texture(uHdrTex, clamp(vUv + dir * (2.0 / 3.0 - 0.5), vec2(0.001), vec2(0.999))).rgb
                ) * invScale;
                vec3 rgbB = rgbA * 0.5 + 0.25 * (
                    texture(uHdrTex, clamp(vUv + dir * -0.5, vec2(0.001), vec2(0.999))).rgb +
                    texture(uHdrTex, clamp(vUv + dir *  0.5, vec2(0.001), vec2(0.999))).rgb
                ) * invScale;

                float lumaB = lumaFromHdr(rgbB);
                sceneHdr = (lumaB < lumaMin || lumaB > lumaMax) ? rgbA : rgbB;
            } else {
                // Subtle Contrast-Adaptive Sharpening (CAS) on interior textured pixels
                vec3 avgN = 0.25 * (rgbNW + rgbNE + rgbSW + rgbSE);
                vec3 sharp = rgbM + (rgbM - avgN) * 0.22;
                sceneHdr = max(sharp, vec3(0.0));
            }

            // Combine Volumetric Lighting (God-Rays) + HDR Bloom
            vec3 volHdr = texture(uVolTex, vUv).rgb * invScale;
            vec3 bloomHdr = texture(uBloomTex, vUv).rgb * invScale;
            vec3 totalHdr = sceneHdr + volHdr + bloomHdr * uBloomIntensity;

            // ACES Filmic Tone Mapping + subtle cinematic saturation polish
            vec3 mapped = acesFilm(totalHdr * uExposure);
            float lumaOut = dot(mapped, vec3(0.2126, 0.7152, 0.0722));
            mapped = mix(vec3(lumaOut), mapped, 1.06);

            // Subtle lens vignette
            vec2 vigC = vUv - vec2(0.5);
            float vig = 1.0 - dot(vigC, vigC) * uVignetteStrength;
            mapped *= clamp(vig, 0.68, 1.0);

            // Linear -> sRGB + 8-bit Interleaved Gradient Noise dithering (zero sky banding)
            vec3 srgb = pow(max(mapped, vec3(0.0)), vec3(1.0 / 2.2));
            srgb += (ign(gl_FragCoord.xy) - 0.5) / 255.0;

            fragColor = vec4(clamp(srgb, 0.0, 1.0), 1.0);
        }
    """
}
