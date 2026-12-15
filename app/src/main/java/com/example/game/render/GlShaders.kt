package com.example.game.render

import android.opengl.GLES30

// ============================================================================
// SECTION: COOK-TORRANCE GGX PBR, 2048px POISSON SHADOWS, DEPTH-SSR WATER & SKY
// ============================================================================

object MaterialIds {
    const val MAT_DEFAULT = 0
    const val MAT_CLOTH = 1
    const val MAT_SKIN = 2
    const val MAT_GUNMETAL = 3
    const val MAT_VISOR_GLASS = 4
    const val MAT_CAST_IRON = 5
    const val MAT_GLASS_TOWER = 6
    const val MAT_BRICK_WALL = 7
    const val MAT_CONCRETE = 8
    const val MAT_ASPHALT = 9
    const val MAT_WOOD_CRATE = 10
    const val MAT_CAR_PAINT = 11
    const val MAT_TERRAIN = 12
    const val MAT_STUDIO_FLOOR = 13
    const val MAT_BARK = 14
    const val MAT_FOLIAGE = 15
    const val MAT_ROCK = 16
    const val MAT_METAL_BARREL = 17
    const val MAT_CONTAINER = 18
    const val MAT_GRASS = 19
    const val MAT_ROOF_SHINGLE = 20
    const val MAT_HAIR = 21
}

object GlShaders {

    // 0a. Hardware Depth Shadow Map Pass (Standard Meshes)
    const val SHADOW_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        uniform mat4 uLightMVP;
        void main() {
            gl_Position = uLightMVP * vec4(aPos, 1.0);
        }
    """

    // 0b. Hardware Depth Shadow Map Pass (Instanced Trees & Rocks)
    const val SHADOW_INST_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 3) in vec4 aInstPosRot;
        layout(location = 4) in vec3 aInstScale;
        uniform mat4 uLightViewProj;
        void main() {
            float c = cos(aInstPosRot.w);
            float s = sin(aInstPosRot.w);
            vec3 scaled = aPos * aInstScale;
            vec3 rotated = vec3(scaled.x * c - scaled.z * s, scaled.y, scaled.x * s + scaled.z * c);
            vec3 wp = rotated + aInstPosRot.xyz;
            gl_Position = uLightViewProj * vec4(wp, 1.0);
        }
    """

    const val SHADOW_FRAG = """#version 300 es
        precision highp float;
        void main() {
            // Depth-only pass writes automatically to GL_DEPTH_ATTACHMENT
        }
    """

    // 1. Standard Lit Cook-Torrance GGX PBR World & Character Shader (Exact Inverse-Transpose Normals)
    const val LIT_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        layout(location = 6) in vec2 aUv;

        uniform mat4 uMVP;
        uniform mat4 uModel;
        uniform mat4 uLightViewProj;
        uniform vec3 uColorOverride;
        uniform float uUseOverride;

        out vec3 vWorldPos;
        out vec3 vLocalPos;
        out vec3 vNormal;
        out vec3 vColor;
        out vec2 vUv;
        out vec4 vLightSpacePos;
        out vec3 vObjScale;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vLocalPos = aPos;
            mat3 m3 = mat3(uModel);
            vObjScale = vec3(length(m3[0]), length(m3[1]), length(m3[2]));
            vNormal = normalize(transpose(inverse(m3)) * aNormal);
            vColor = mix(aColor, uColorOverride, uUseOverride);
            vUv = aUv;
            vLightSpacePos = uLightViewProj * wp;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val LIT_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorldPos;
        in vec3 vLocalPos;
        in vec3 vNormal;
        in vec3 vColor;
        in vec2 vUv;
        in vec4 vLightSpacePos;
        in vec3 vObjScale;

        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform float uAmbient;
        uniform vec3 uFogColor;
        uniform float uFogMaxDist;
        uniform vec3 uCamPos;
        uniform vec3 uCamFwd;
        uniform float uFlashlightOn;
        uniform float uShadowsEnabled;
        uniform int uMaterialId;
        uniform vec3 uRimColor;
        uniform float uRimStrength;
        uniform sampler2D uAlbedoTex;
        uniform float uUseTex;
        uniform float uWorldTexScale;
        uniform sampler2D uShadowMap;
        uniform float uShadowMapActive;
        uniform float uWetness;
        uniform float uFogDensity;
        uniform float uOvercast;
        uniform float uLightningFlash;
        uniform float uTime;
        uniform float uHdrOutput;      // 1.0 = write linear HDR + SSR mask in alpha; 0.0 = ACES+sRGB direct
        uniform float uHdrScale;       // 1.0 for RGBA16F, <1.0 (e.g. 0.35) for packed RGBA8 fallback

        out vec4 fragColor;

        const float PI = 3.14159265;

        const vec2 POISSON_16[16] = vec2[16](
            vec2(-0.94201624, -0.39906216),
            vec2( 0.94558609, -0.76890725),
            vec2(-0.09418410, -0.92938870),
            vec2( 0.34495938,  0.29387760),
            vec2(-0.91588581,  0.45771432),
            vec2(-0.81544232, -0.87912464),
            vec2(-0.38277543,  0.27676845),
            vec2( 0.97484398,  0.75648379),
            vec2( 0.44323325, -0.97511554),
            vec2( 0.53742981, -0.47373420),
            vec2(-0.26496911, -0.41893023),
            vec2( 0.79197514,  0.19090188),
            vec2(-0.24188840,  0.99706507),
            vec2(-0.81409955,  0.91437590),
            vec2( 0.19984126,  0.78641367),
            vec2( 0.14383161, -0.14100790)
        );

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float valueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        float fbm2(vec2 p) {
            float v = 0.0;
            float a = 0.5;
            mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
            for (int i = 0; i < 3; i++) {
                v += a * valueNoise(p);
                p = rot * p * 2.07 + vec2(17.1, 31.7);
                a *= 0.5;
            }
            return v;
        }

        vec3 toLinear(vec3 c) {
            return pow(max(c, vec3(0.0008)), vec3(2.2));
        }

        vec3 toSrgb(vec3 c) {
            return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
        }

        vec3 perturbNormal(vec3 N, vec3 pos, float heightVal, float strength) {
            vec3 dPosX = dFdx(pos);
            vec3 dPosY = dFdy(pos);
            float dHx = dFdx(heightVal);
            float dHy = dFdy(heightVal);
            vec3 r1 = cross(dPosY, N);
            vec3 r2 = cross(N, dPosX);
            float det = dot(dPosX, r1);
            if (abs(det) < 1e-6) return N;
            vec3 surfGrad = sign(det) * (dHx * r1 + dHy * r2);
            return normalize(abs(det) * N - surfGrad * strength);
        }

        // --- Physically Based Cook-Torrance Microfacet GGX Functions ---
        float distributionGGX(vec3 N, vec3 H, float roughness) {
            float a = roughness * roughness;
            float a2 = a * a;
            float ndoth = max(dot(N, H), 0.0);
            float ndoth2 = ndoth * ndoth;
            float denom = ndoth2 * (a2 - 1.0) + 1.0;
            return a2 / max(PI * denom * denom, 0.0001);
        }

        float geometrySchlickGGX(float ndotv, float roughness) {
            float r = roughness + 1.0;
            float k = (r * r) * 0.125;
            return ndotv / max(ndotv * (1.0 - k) + k, 0.0001);
        }

        float geometrySmith(vec3 N, vec3 V, vec3 L, float roughness) {
            float ndotv = max(dot(N, V), 0.0);
            float ndotl = max(dot(N, L), 0.0);
            return geometrySchlickGGX(ndotv, roughness) * geometrySchlickGGX(ndotl, roughness);
        }

        vec3 fresnelSchlick(float cosTheta, vec3 F0) {
            return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
        }

        vec3 fresnelSchlickRoughness(float cosTheta, vec3 F0, float roughness) {
            return F0 + (max(vec3(1.0 - roughness), F0) - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
        }

        // Analytical Procedural Atmosphere + Ground-Bounce Prefiltered IBL Environment Sampler
        vec3 sampleSkyIbl(vec3 reflDir, float roughness, vec3 skyCol, vec3 horizCol, vec3 gndCol, vec3 sunDir, vec3 sunCol) {
            float up = clamp(reflDir.y, -1.0, 1.0);
            float skyT = pow(clamp(up, 0.0, 1.0), mix(0.46, 0.85, roughness));
            vec3 upperSky = mix(horizCol, skyCol, skyT);
            vec3 lowerGnd = mix(horizCol * 0.62, gndCol, clamp(-up * 2.2, 0.0, 1.0));
            vec3 env = mix(lowerGnd, upperSky, smoothstep(-0.18 - roughness * 0.25, 0.18 + roughness * 0.25, up));
            // Specular sun disc & atmospheric halo reflection in smooth IBL lobes
            float sunAlign = max(dot(reflDir, sunDir), 0.0);
            float sunTight = mix(96.0, 4.0, roughness * roughness);
            float sunGlow = pow(sunAlign, sunTight) * mix(1.45, 0.12, roughness);
            env += sunCol * sunGlow;
            return env;
        }

        // 16-Tap Rotated Poisson Disk Soft PCF on 2048x2048 Shadow Map
        float sampleSunShadow(vec4 lightPos, float ndotl) {
            if (uShadowMapActive < 0.5) return 1.0;
            vec3 proj = lightPos.xyz / lightPos.w;
            proj = proj * 0.5 + 0.5;
            if (proj.z > 0.999 || proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99) {
                return 1.0;
            }
            float edgeDist = max(abs(proj.x - 0.5), abs(proj.y - 0.5)) * 2.0;
            float edgeFade = 1.0 - smoothstep(0.76, 0.98, edgeDist);
            float bias = max(0.0011 * (1.0 - max(ndotl, 0.0)), 0.00028);
            float spread = 1.85 / 2048.0;
            float ang = hash21(gl_FragCoord.xy) * 6.2831853;
            float ca = cos(ang);
            float sa = sin(ang);
            mat2 rot = mat2(ca, -sa, sa, ca);
            float occ = 0.0;
            for (int i = 0; i < 16; i++) {
                vec2 ofs = (rot * POISSON_16[i]) * spread;
                float d = texture(uShadowMap, proj.xy + ofs).r;
                occ += (proj.z - bias > d) ? 1.0 : 0.0;
            }
            occ /= 16.0;
            return mix(1.0, 1.0 - occ * 0.80, edgeFade);
        }

        vec3 acesFilm(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        void main() {
            vec3 n = normalize(vNormal);
            if (!gl_FrontFacing) n = -n;
            vec3 sun = normalize(uSunDir);
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            float camDist = length(vWorldPos - uCamPos);

            vec2 triUv = (abs(n.y) > 0.65) ? vWorldPos.xz :
                         (abs(n.x) > abs(n.z) ? vWorldPos.zy : vWorldPos.xy);

            vec3 albedo = vColor;
            float texLuma = 0.5;
            if (uUseTex > 0.5) {
                if (uMaterialId == 12 && uWorldTexScale > 0.0001) {
                    // Anti-tiling dual-scale rotated terrain splatting
                    vec2 uvA = vWorldPos.xz * uWorldTexScale;
                    mat2 r37 = mat2(0.7986, 0.6018, -0.6018, 0.7986);
                    vec2 uvB = (r37 * vWorldPos.xz) * (uWorldTexScale * 0.27);
                    float blendW = smoothstep(0.28, 0.72, fbm2(vWorldPos.xz * 0.035));
                    vec3 tA = texture(uAlbedoTex, uvA).rgb;
                    vec3 tB = texture(uAlbedoTex, uvB).rgb;
                    vec3 texSample = mix(tA, tB, 0.42 + blendW * 0.26);
                    texLuma = dot(texSample, vec3(0.299, 0.587, 0.114));
                    albedo *= mix(vec3(1.0), texSample * 1.18, 0.86);
                } else {
                    vec2 sampleUv = (uWorldTexScale > 0.0001) ? (triUv * uWorldTexScale) : vUv;
                    vec3 texSample = texture(uAlbedoTex, sampleUv).rgb;
                    texLuma = dot(texSample, vec3(0.299, 0.587, 0.114));
                    albedo *= texSample;
                }
            }

            // Physically calibrated PBR Material Parameters
            float roughness = 0.74;
            float metallic = 0.0;
            float clearcoat = 0.0;
            float coatRoughness = 0.08;
            float wrapDiffuse = 0.0;
            float emissiveBoost = 0.0;
            float bumpH = 0.0;
            float bumpStrength = 0.0;
            float sssStrength = 0.0;
            float microAo = 1.0;
            float ssrMask = 0.0;

            if (uMaterialId == 1) {
                // MAT_CLOTH: Distance-faded anti-aliased Ripstop / Cordura weave + soft grazing cloth sheen
                float weaveFade = smoothstep(20.0, 3.5, camDist);
                float weave = sin(vUv.x * 280.0) * sin(vUv.y * 280.0) * 0.032 * weaveFade;
                float clothGrazing = pow(1.0 - max(dot(n, viewDir), 0.0), 3.4) * 0.14;
                albedo = albedo * (0.98 + weave) + vec3(clothGrazing * 0.45);
                bumpH = texLuma;
                bumpStrength = (uUseTex > 0.5) ? (0.16 * (0.4 + 0.6 * weaveFade)) : 0.0;
                roughness = clamp(0.86 - texLuma * 0.10, 0.64, 0.94);
                metallic = 0.0;
                wrapDiffuse = 0.20;
                microAo = 0.86 + 0.14 * texLuma;
            } else if (uMaterialId == 2) {
                // MAT_SKIN: Hero-grade dermal micro-pore detail + natural studio oil sheen + warm hemoglobin SSS
                float poreFade = smoothstep(7.5, 1.0, camDist);
                float pores = valueNoise(vUv * 280.0);
                bumpH = pores * 0.42 + texLuma * 0.58;
                bumpStrength = 0.042 * poreFade;
                roughness = 0.42;
                metallic = 0.0;
                clearcoat = 0.11;
                coatRoughness = 0.30;
                wrapDiffuse = 0.44;
                sssStrength = 0.32;
            } else if (uMaterialId == 3) {
                // MAT_GUNMETAL: Anisotropic brushed tactical steel & titanium armor
                float brush = fbm2(vec2(vUv.x * 56.0, vUv.y * 16.0));
                albedo *= (0.90 + brush * 0.18);
                bumpH = brush * 0.55 + texLuma * 0.45;
                bumpStrength = 0.16;
                roughness = clamp(0.22 + (1.0 - brush) * 0.18, 0.14, 0.44);
                metallic = 0.88;
                ssrMask = 0.52;
            } else if (uMaterialId == 4) {
                // MAT_VISOR_GLASS: Ballistic coated glass optics & NVG lenses
                roughness = 0.06;
                metallic = 0.14;
                clearcoat = 0.90;
                coatRoughness = 0.04;
                ssrMask = 0.85;
            } else if (uMaterialId == 5) {
                // MAT_CAST_IRON: Forged matte carbon steel / ballistic shield plate
                float pebble = valueNoise(vLocalPos.xz * 56.0 + vLocalPos.xy * 42.0);
                albedo *= (0.86 + pebble * 0.20);
                bumpH = pebble;
                bumpStrength = 0.16;
                roughness = 0.40 + (1.0 - pebble) * 0.14;
                metallic = 0.78;
                ssrMask = 0.28;
            } else if (uMaterialId == 6) {
                // MAT_GLASS_TOWER: Metro skyscraper curtain wall with View-Dependent Parallax 3D Interior Rooms!
                if (abs(n.y) < 0.5) {
                    vec2 cell = vec2(triUv.x / 2.4, triUv.y / 3.4);
                    vec2 f = fract(cell);
                    vec2 id = floor(cell);
                    float isGlass = step(0.11, f.x) * step(f.x, 0.89) * step(0.16, f.y) * step(f.y, 0.86);
                    float winRnd = hash21(id);
                    float litWin = step(0.62, winRnd);

                    // View-dependent parallax interior projection (floor, ceiling lights, back wall)
                    float tanH = (abs(n.x) > abs(n.z)) ? viewDir.z : viewDir.x;
                    vec2 paraUv = clamp(f + vec2(tanH * 0.30, viewDir.y * 0.28), vec2(0.0), vec2(1.0));
                    float roomCeiling = smoothstep(0.76, 0.94, paraUv.y);
                    float roomFloor = smoothstep(0.24, 0.06, paraUv.y);
                    float backWall = 1.0 - max(roomCeiling, roomFloor);
                    float ceilLamp = roomCeiling * smoothstep(0.26, 0.45, paraUv.x) * smoothstep(0.74, 0.55, paraUv.x);
                    float blinds = smoothstep(0.56, 0.84, f.y) * step(0.46, hash21(id + 7.3));

                    vec3 darkInterior = vec3(0.035, 0.065, 0.105) * (0.65 + 0.35 * backWall);
                    vec3 warmWall = vec3(0.82, 0.68, 0.46) * (0.55 + 0.45 * backWall);
                    vec3 warmFloor = vec3(0.42, 0.35, 0.26) * roomFloor;
                    vec3 warmCeil = vec3(0.95, 0.86, 0.66) * (roomCeiling * 0.55 + ceilLamp * 0.95);
                    vec3 warmOffice = warmWall * backWall + warmFloor + warmCeil;
                    vec3 glassCol = mix(darkInterior, warmOffice, litWin * 0.72);
                    glassCol = mix(glassCol, vec3(0.28, 0.32, 0.36), blinds * 0.42);

                    float mullion = 1.0 - isGlass;
                    float spandrel = step(f.y, 0.16);
                    vec3 frameCol = mix(albedo * 0.68, albedo * 0.44, spandrel);
                    albedo = mix(glassCol, frameCol, mullion);
                    bumpH = mullion * 0.85 + texLuma * 0.15;
                    bumpStrength = 0.26;
                    roughness = mix(0.07, 0.48, mullion);
                    metallic = mix(0.16, 0.70, mullion);
                    clearcoat = mix(0.92, 0.0, mullion);
                    ssrMask = isGlass * 0.82;
                    emissiveBoost = isGlass * litWin * (0.42 + ceilLamp * 0.55);
                } else {
                    float roofTar = fbm2(triUv * 0.65);
                    albedo *= (0.70 + roofTar * 0.28);
                    bumpH = roofTar * 0.6 + texLuma * 0.4;
                    bumpStrength = 0.20;
                    roughness = 0.84;
                }
            } else if (uMaterialId == 7 || uMaterialId == 8) {
                // MAT_BRICK_WALL (7) & MAT_CONCRETE (8): Weathered masonry + Parallax 3D Recessed Windows
                float isBrick = (uMaterialId == 7) ? 1.0 : 0.0;
                float weathering = fbm2(vec2(triUv.x * (0.30 + isBrick * 0.16), triUv.y * 0.11));
                albedo *= (0.85 + weathering * 0.24);
                bumpH = texLuma * 0.78 + weathering * 0.22;
                bumpStrength = mix(0.26, 0.35, isBrick);
                roughness = clamp(mix(0.76, 0.86, isBrick) + (0.5 - texLuma) * 0.14, 0.52, 0.95);
                microAo = 0.82 + 0.18 * texLuma;

                float wallSpan = (abs(n.x) > abs(n.z)) ? vObjScale.z : vObjScale.x;
                if (abs(n.y) < 0.5 && vObjScale.y > 2.4 && wallSpan > 3.2) {
                    float bayX = fract(triUv.x / 3.2);
                    float storyY = fract(triUv.y / 4.5);
                    vec2 winId = floor(vec2(triUv.x / 3.2, triUv.y / 4.5));

                    float edgeSafe = step(-0.38, vLocalPos.y) * step(vLocalPos.y, 0.38);
                    float horizSafe = (abs(n.x) > abs(n.z))
                        ? (step(-0.42, vLocalPos.z) * step(vLocalPos.z, 0.42))
                        : (step(-0.42, vLocalPos.x) * step(vLocalPos.x, 0.42));

                    float inWin = step(0.26, bayX) * step(bayX, 0.74) * step(0.32, storyY) * step(storyY, 0.78) * edgeSafe * horizSafe;
                    float inFrame = step(0.21, bayX) * step(bayX, 0.79) * step(0.27, storyY) * step(storyY, 0.83) * edgeSafe * horizSafe;
                    float isSill = step(0.19, bayX) * step(bayX, 0.81) * step(0.24, storyY) * step(storyY, 0.32) * edgeSafe * horizSafe;
                    float isLintel = step(0.20, bayX) * step(bayX, 0.80) * step(0.78, storyY) * step(storyY, 0.85) * edgeSafe * horizSafe;

                    if (inWin > 0.5) {
                        float gx = (bayX - 0.26) / 0.48;
                        float gy = (storyY - 0.32) / 0.46;
                        float crossBar = max(step(abs(gx - 0.5), 0.055), step(abs(gy - 0.52), 0.05));
                        float winHash = hash21(winId + vec2(3.7, 9.1));
                        float warmRoom = step(0.70, winHash);
                        float tanH = (abs(n.x) > abs(n.z)) ? viewDir.z : viewDir.x;
                        vec2 roomP = clamp(vec2(gx, gy) + vec2(tanH * 0.28, viewDir.y * 0.25), vec2(0.0), vec2(1.0));
                        float curtain = smoothstep(0.18, 0.0, min(gx, 1.0 - gx)) * step(0.45, hash21(winId + 19.4));
                        vec3 glassBase = vec3(0.045, 0.075, 0.115) * (0.65 + 0.35 * roomP.y);
                        vec3 warmGlow = vec3(0.92, 0.72, 0.40) * (0.38 + 0.62 * (1.0 - abs(roomP.y - 0.55)));
                        vec3 paneCol = mix(glassBase, warmGlow, warmRoom * 0.58);
                        paneCol = mix(paneCol, vec3(0.36, 0.33, 0.29), curtain * 0.55);
                        vec3 sashCol = vec3(0.17, 0.18, 0.20);
                        albedo = mix(paneCol, sashCol, crossBar);
                        bumpH = mix(0.12, 0.88, crossBar);
                        bumpStrength = 0.30;
                        roughness = mix(0.08, 0.54, crossBar);
                        metallic = mix(0.12, 0.50, crossBar);
                        clearcoat = mix(0.88, 0.0, crossBar);
                        ssrMask = (1.0 - crossBar) * 0.75;
                        emissiveBoost = (1.0 - crossBar) * warmRoom * 0.48;
                    } else if (isSill > 0.5 || isLintel > 0.5) {
                        albedo = mix(albedo * 0.76, vec3(0.56, 0.55, 0.52), 0.58);
                        bumpH = 0.92;
                        bumpStrength = 0.36;
                        roughness = 0.70;
                    } else if (inFrame > 0.5) {
                        albedo *= 0.40;
                        bumpH = 0.30;
                        bumpStrength = 0.28;
                        roughness = 0.58;
                    } else {
                        float underSill = step(0.20, bayX) * step(bayX, 0.80) * smoothstep(0.16, 0.24, storyY) * step(storyY, 0.24) * edgeSafe * horizSafe;
                        float corniceBand = smoothstep(0.06, 0.0, abs(storyY - 0.04));
                        microAo *= (1.0 - underSill * 0.42);
                        albedo = mix(albedo, albedo * 0.80, corniceBand * 0.55);
                    }
                }
            } else if (uMaterialId == 9) {
                // MAT_ASPHALT: Coarse road aggregate with glossy worn tire tracks & tar sheen
                float oilPatch = fbm2(vWorldPos.xz * 0.13);
                albedo *= (0.86 + oilPatch * 0.20);
                bumpH = texLuma * 0.74 + oilPatch * 0.26;
                bumpStrength = 0.26;
                roughness = clamp(mix(0.76, 0.42, smoothstep(0.46, 0.74, oilPatch)), 0.36, 0.88);
                ssrMask = smoothstep(0.58, 0.80, oilPatch) * 0.22;
            } else if (uMaterialId == 10) {
                // MAT_WOOD_CRATE: Slatted timber & weathered barn planks
                bumpH = texLuma;
                bumpStrength = 0.28;
                roughness = 0.78 - texLuma * 0.12;
                microAo = 0.86 + 0.14 * texLuma;
            } else if (uMaterialId == 11) {
                // MAT_CAR_PAINT: Dual-lobe metallic automotive basecoat + glossy clearcoat lacquer!
                roughness = 0.30;
                metallic = 0.52;
                clearcoat = 1.0;
                coatRoughness = 0.06;
                ssrMask = 0.74;
            } else if (uMaterialId == 12) {
                // MAT_TERRAIN: Anti-tiled turf/soil/pebbles + stratified granite cliffs + coastal beach + alpine snow sparkle
                float macro = fbm2(vWorldPos.xz * 0.036);
                float mid = fbm2(vWorldPos.xz * 0.24);
                vec3 dryEarth = vec3(0.36, 0.29, 0.20);
                vec3 lushPatch = albedo * vec3(0.88, 1.12, 0.84);
                vec3 terrainCol = mix(albedo, lushPatch, smoothstep(0.32, 0.72, macro));
                terrainCol = mix(terrainCol, dryEarth, smoothstep(0.60, 0.86, mid) * 0.34);

                float rockBand = smoothstep(0.86, 0.54, n.y);
                float strata = fbm2(vec2(vWorldPos.x * 0.16 + vWorldPos.z * 0.16, vWorldPos.y * 0.82));
                vec3 cliffCol = vec3(0.35, 0.33, 0.31) * (0.68 + strata * 0.52);
                terrainCol = mix(terrainCol, cliffCol, rockBand * 0.88);

                // Warm dry coastal sand transition right above the wet shoreline
                float dryBeach = smoothstep(4.6, 1.8, vWorldPos.y) * smoothstep(0.55, 0.85, n.y);
                terrainCol = mix(terrainCol, vec3(0.68, 0.61, 0.47) * (0.90 + texLuma * 0.20), dryBeach * 0.42);

                float wetShore = 1.0 - smoothstep(0.05, 1.55, vWorldPos.y);
                terrainCol *= mix(1.0, 0.54, wetShore);

                // Crisp alpine snow micro-sparkle at high mountain peaks
                float snowMask = smoothstep(26.5, 31.0, vWorldPos.y) * smoothstep(0.68, 0.90, n.y);
                if (snowMask > 0.02) {
                    float glint = step(0.965, hash21(floor(vWorldPos.xz * 6.5))) * snowMask;
                    terrainCol += vec3(0.65, 0.78, 0.95) * glint * max(dot(n, sun), 0.0);
                }

                albedo = terrainCol;
                bumpH = texLuma * 0.64 + mid * 0.36;
                bumpStrength = mix(0.36, 0.08, clamp(camDist / 165.0, 0.0, 1.0));
                roughness = mix(0.88 - rockBand * 0.16 - snowMask * 0.22, 0.15, wetShore);
                ssrMask = wetShore * 0.62;
            } else if (uMaterialId == 13) {
                // MAT_STUDIO_FLOOR: Polished tactical tarmac helipad pedestal with subtle wet reflection
                float r = length(vWorldPos.xz);
                float grit = fbm2(vWorldPos.xz * 8.5);
                float ring1 = smoothstep(0.030, 0.0, abs(r - 0.88));
                float ring2 = smoothstep(0.022, 0.0, abs(r - 1.24));
                float tick = smoothstep(0.95, 1.0, abs(cos(atan(vWorldPos.z, vWorldPos.x) * 18.0))) * step(0.88, r) * step(r, 1.24);
                float shadowBoot = 1.0 - 0.66 * exp(-dot(vWorldPos.xz * vec2(1.45, 1.8), vWorldPos.xz * vec2(1.45, 1.8)) * 2.5);
                albedo = (albedo * (0.86 + grit * 0.22) + vec3(0.10, 0.76, 0.92) * (ring1 * 0.30 + tick * 0.14) + vec3(0.32, 0.36, 0.42) * ring2 * 0.22) * shadowBoot;
                bumpH = grit;
                bumpStrength = 0.12;
                roughness = 0.26 + grit * 0.16;
                metallic = 0.12;
                clearcoat = 0.45;
                ssrMask = 0.56 * smoothstep(1.35, 0.25, r);
                emissiveBoost = ring1 * 0.35 + tick * 0.15;
            } else if (uMaterialId == 14) {
                // MAT_BARK: Deep vertical furrowed tree bark with crevice AO
                float furrow = fbm2(vec2(atan(vLocalPos.z, vLocalPos.x) * 6.5, vWorldPos.y * 1.45));
                float grain = valueNoise(vec2(vWorldPos.x * 8.0 + vWorldPos.z * 8.0, vWorldPos.y * 4.5));
                albedo *= (0.64 + furrow * 0.52 + grain * 0.10);
                bumpH = furrow * 0.75 + grain * 0.25;
                bumpStrength = 0.40;
                roughness = 0.92;
                microAo = 0.78 + 0.22 * furrow;
            } else if (uMaterialId == 15) {
                // MAT_FOLIAGE: Leaf/needle clusters with waxy specular sheen & sun subsurface scattering
                float leaves = fbm2(vWorldPos.xz * 2.4 + vec2(vWorldPos.y * 1.8, -vWorldPos.y * 1.2));
                float microLeaf = valueNoise(vWorldPos.xz * 9.0 + vWorldPos.y * 6.5);
                float crownShade = clamp(vLocalPos.y * 0.46 + 0.76, 0.44, 1.18);
                albedo *= (0.74 + leaves * 0.40 + (microLeaf - 0.5) * 0.16) * crownShade;
                bumpH = leaves * 0.65 + microLeaf * 0.35;
                bumpStrength = 0.32;
                roughness = 0.62;
                wrapDiffuse = 0.36;
                sssStrength = 0.52;
            } else if (uMaterialId == 16) {
                // MAT_ROCK: Craggy stratified granite boulder with crevice AO and moss cap
                float strata = fbm2(vec2(triUv.x * 0.9, vWorldPos.y * 1.55));
                float crag = fbm2(triUv * 2.8);
                float moss = smoothstep(0.62, 0.88, n.y) * smoothstep(0.42, 0.70, fbm2(vWorldPos.xz * 0.8));
                vec3 rockCol = albedo * (0.68 + strata * 0.36 + crag * 0.24);
                vec3 mossCol = vec3(0.24, 0.35, 0.16);
                albedo = mix(rockCol, mossCol, moss * 0.58);
                bumpH = strata * 0.5 + crag * 0.5;
                bumpStrength = 0.36;
                roughness = mix(0.76, 0.90, moss);
                microAo = 0.76 + 0.24 * strata;
            } else if (uMaterialId == 17) {
                // MAT_METAL_BARREL: Painted industrial steel drum with rough rust patina
                float rust = smoothstep(0.54, 0.78, fbm2(triUv * 3.2));
                vec3 rustCol = vec3(0.42, 0.19, 0.09);
                albedo = mix(albedo, rustCol, rust * 0.46);
                bumpH = rust * 0.6;
                bumpStrength = 0.18;
                roughness = mix(0.28, 0.84, rust);
                metallic = mix(0.72, 0.06, rust);
                ssrMask = mix(0.38, 0.0, rust);
            } else if (uMaterialId == 18) {
                // MAT_CONTAINER: Corrugated ribbed steel shipping container with weathered paint & rust
                float corrug = 0.5 + 0.5 * sin(triUv.x * 16.0);
                float rust = smoothstep(0.60, 0.84, fbm2(triUv * 0.9));
                albedo = mix(albedo * (0.84 + corrug * 0.24), vec3(0.38, 0.20, 0.11), rust * 0.40);
                bumpH = corrug * 0.70 + texLuma * 0.30;
                bumpStrength = 0.32;
                roughness = mix(0.38, 0.86, rust);
                metallic = mix(0.58, 0.06, rust);
                ssrMask = mix(0.22, 0.0, rust);
            } else if (uMaterialId == 19) {
                // MAT_GRASS: Wind-swaying 3D meadow grass tuft with dark roots & sunlit translucent tips
                float tip = clamp(vLocalPos.y, 0.0, 1.0);
                albedo *= mix(0.42, 1.30, tip);
                roughness = 0.64;
                wrapDiffuse = 0.48;
                sssStrength = 0.62;
            } else if (uMaterialId == 20) {
                // MAT_ROOF_SHINGLE: Architectural pitched roof overlapping shingles & ridge patina
                float mossPatch = smoothstep(0.60, 0.86, fbm2(vWorldPos.xz * 0.42));
                albedo = mix(albedo * (0.88 + texLuma * 0.24), vec3(0.24, 0.29, 0.19), mossPatch * 0.26);
                bumpH = texLuma;
                bumpStrength = 0.32;
                roughness = mix(0.66, 0.88, mossPatch);
                microAo = 0.82 + 0.18 * texLuma;
            } else if (uMaterialId == 21) {
                // MAT_HAIR: Silky anisotropic strand bump + soft root AO (Kajiya-Kay highlight added below)
                float strandWave = sin(vUv.x * 340.0 + fbm2(vUv * 18.0) * 6.0) * 0.5 + 0.5;
                bumpH = texLuma * 0.68 + strandWave * 0.32;
                bumpStrength = 0.14 * smoothstep(14.0, 2.0, camDist);
                roughness = 0.34;
                metallic = 0.04;
                wrapDiffuse = 0.30;
                microAo = 0.78 + 0.22 * texLuma;
            }

            if (bumpStrength > 0.001) {
                n = perturbNormal(n, vWorldPos, bumpH, bumpStrength);
            }

            // Dynamic Rain Wetness & Mirror-Smooth Reflective Ground Puddles (drives live SSR!)
            if (uWetness > 0.01) {
                float porous = (uMaterialId == 4 || uMaterialId == 6 || uMaterialId == 11) ? 0.18 : 1.0;
                albedo *= mix(1.0, 0.66, uWetness * 0.68 * porous);
                roughness = mix(roughness, min(roughness, 0.22), uWetness * 0.72);
                clearcoat = max(clearcoat, uWetness * 0.55);
                ssrMask = max(ssrMask, uWetness * 0.36);
                if (n.y > 0.76 && (uMaterialId == 9 || uMaterialId == 12 || uMaterialId == 8 || uMaterialId == 16)) {
                    float puddleNoise = fbm2(vWorldPos.xz * 0.22);
                    float puddleMask = smoothstep(0.55 - uWetness * 0.14, 0.73 - uWetness * 0.10, puddleNoise) * uWetness;
                    if (puddleMask > 0.02) {
                        n = normalize(mix(n, vec3(0.0, 1.0, 0.0), puddleMask * 0.90));
                        albedo *= mix(1.0, 0.52, puddleMask);
                        roughness = mix(roughness, 0.04, puddleMask);
                        clearcoat = max(clearcoat, puddleMask);
                        coatRoughness = mix(coatRoughness, 0.03, puddleMask);
                        ssrMask = max(ssrMask, puddleMask * 0.92);
                    }
                }
            }

            // Ground-contact architectural weathering & base ambient occlusion
            float structBaseAo = 1.0;
            if (uMaterialId == 6 || uMaterialId == 7 || uMaterialId == 8 || uMaterialId == 18) {
                float baseT = clamp(vLocalPos.y + 0.5, 0.0, 1.0);
                structBaseAo = mix(0.60, 1.0, smoothstep(0.0, 0.22, baseT));
                albedo *= mix(vec3(0.80, 0.78, 0.74), vec3(1.0), smoothstep(0.0, 0.15, baseT));
            }
            float ao = microAo * structBaseAo;

            // Convert sRGB inputs to physically linear color space
            vec3 linAlbedo = toLinear(albedo);
            vec3 linSunCol = toLinear(uSunColor);
            vec3 linFogCol = toLinear(uFogColor);
            vec3 linRimCol = toLinear(uRimColor);

            vec3 stormTint = toLinear(vec3(0.38, 0.44, 0.52));
            vec3 effFogCol = mix(linFogCol, mix(linFogCol * 0.70, stormTint, 0.55), clamp(uOvercast * 0.82 + uFogDensity * 0.35, 0.0, 1.0));
            vec3 skyZenith = mix(toLinear(vec3(0.36, 0.58, 0.92)), stormTint * 0.75, uOvercast * 0.80);
            vec3 gndBounce = toLinear(vec3(0.26, 0.23, 0.18)) * (1.0 - uOvercast * 0.28);
            vec3 effSunColor = linSunCol * (1.0 - uOvercast * 0.58);

            // Real-Time 16-Tap Rotated Poisson PCF Cast Shadow + Drifting Volumetric Cloud Shadows!
            float ndotlRaw = dot(n, sun);
            float ndotlWrap = max((ndotlRaw + wrapDiffuse) / (1.0 + wrapDiffuse), 0.0);
            float ndotl = max(ndotlRaw, 0.0);
            float ndotv = max(dot(n, viewDir), 0.001);
            float shadowSoft = mix(1.0, 0.48 + 0.52 * smoothstep(0.0, 0.30, ndotlWrap), uShadowsEnabled);
            float castShadow = (uShadowsEnabled > 0.5) ? sampleSunShadow(vLightSpacePos, ndotlRaw) : 1.0;
            float cloudShadow = 1.0;
            if (uFogMaxDist > 1.0) {
                vec2 cloudUv = vWorldPos.xz * 0.0068 + vec2(uTime * 0.014, uTime * 0.007);
                float cloudField = fbm2(cloudUv);
                cloudShadow = mix(1.0, 0.58, smoothstep(0.48, 0.78, cloudField) * (1.0 - uOvercast * 0.55));
            }
            float sunVisibility = castShadow * cloudShadow;

            // --- Direct Sunlight Cook-Torrance Microfacet GGX BRDF ---
            vec3 halfVec = normalize(sun + viewDir);
            vec3 F0 = mix(vec3(0.04), linAlbedo, metallic);
            float NDF = distributionGGX(n, halfVec, roughness);
            float G = geometrySmith(n, viewDir, sun, roughness);
            vec3 F = fresnelSchlick(max(dot(halfVec, viewDir), 0.0), F0);

            vec3 specular = (NDF * G * F) / max(4.0 * ndotv * max(ndotl, 0.001), 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
            vec3 directSun = (kD * (linAlbedo / PI) * ndotlWrap + specular * ndotl) * effSunColor * 4.4 * shadowSoft * sunVisibility;

            // Optional Dual-Lobe Clearcoat Specular (vehicles, optics, glass towers, wet rain puddles)
            if (clearcoat > 0.01) {
                float Dc = distributionGGX(n, halfVec, coatRoughness);
                float Gc = geometrySmith(n, viewDir, sun, coatRoughness);
                float Fc = 0.04 + 0.96 * pow(clamp(1.0 - max(dot(halfVec, viewDir), 0.0), 0.0, 1.0), 5.0);
                float coatSpec = (Dc * Gc * Fc) / max(4.0 * ndotv * max(ndotl, 0.001), 0.001);
                directSun += effSunColor * coatSpec * clearcoat * 1.45 * ndotl * sunVisibility;
            }

            // Kajiya-Kay Anisotropic Silky Hair Specular Halo (PUBG / Free Fire Hero Hair Sheen)
            if (uMaterialId == 21) {
                vec3 bitan = normalize(cross(n, vec3(0.0, 1.0, 0.001)));
                vec3 hairT = normalize(cross(bitan, n));
                float shift = (texLuma - 0.5) * 0.26;
                vec3 tPrimary = normalize(hairT + n * (0.14 + shift));
                vec3 tSecondary = normalize(hairT + n * (-0.18 + shift));
                float th1 = dot(tPrimary, halfVec);
                float th2 = dot(tSecondary, halfVec);
                float sinTH1 = sqrt(max(1.0 - th1 * th1, 0.0));
                float sinTH2 = sqrt(max(1.0 - th2 * th2, 0.0));
                float spec1 = pow(sinTH1, 48.0) * 0.65;
                float spec2 = pow(sinTH2, 18.0) * 0.42;
                vec3 hairSheen = (vec3(0.95, 0.96, 1.0) * spec1 + mix(linAlbedo, vec3(1.0), 0.35) * spec2) * effSunColor * (0.45 + 0.55 * ndotlWrap) * sunVisibility;
                directSun += hairSheen * 1.35;
            }

            // --- Split-Sum Atmospheric Image-Based Lighting (Diffuse Hemisphere + Prefiltered Specular IBL) ---
            float hemi = n.y * 0.5 + 0.5;
            vec3 irradiance = mix(gndBounce, mix(effFogCol, skyZenith, 0.50), hemi) * (uAmbient * 1.15);
            vec3 F_ibl = fresnelSchlickRoughness(ndotv, F0, roughness);
            vec3 kD_ibl = (1.0 - F_ibl) * (1.0 - metallic);
            vec3 diffuseIbl = kD_ibl * linAlbedo * irradiance * ao;

            vec3 reflDir = reflect(-viewDir, n);
            vec3 prefilteredEnv = sampleSkyIbl(reflDir, roughness, skyZenith, effFogCol, gndBounce, sun, effSunColor);
            prefilteredEnv += vec3(0.75, 0.88, 1.0) * uLightningFlash * 0.85;
            // Analytical BRDF LUT approximation for mobile split-sum IBL
            float envBrdfScale = clamp(1.0 - roughness * 0.65, 0.14, 1.0);
            vec3 specIbl = prefilteredEnv * F_ibl * envBrdfScale * ao;
            if (clearcoat > 0.01) {
                vec3 coatEnv = sampleSkyIbl(reflDir, coatRoughness, skyZenith, effFogCol, gndBounce, sun, effSunColor);
                float coatF = 0.04 + 0.96 * pow(1.0 - ndotv, 5.0);
                specIbl += coatEnv * coatF * clearcoat * 0.85 * ao;
            }

            // Subtle bounce fill light opposite the sun for 3D sculptural depth
            float fillDot = max(dot(n, normalize(vec3(-sun.x, 0.42, -sun.z))), 0.0);
            vec3 bounceFill = kD_ibl * linAlbedo * fillDot * toLinear(vec3(0.28, 0.34, 0.44)) * 0.42 * ao;

            // Backlit Subsurface Scattering (foliage, grass blades, human skin)
            vec3 sss = vec3(0.0);
            if (sssStrength > 0.001) {
                float backLight = pow(max(dot(viewDir, -sun), 0.0), 3.0) * 0.78 + 0.24 * max(0.0, 1.0 - abs(ndotlRaw));
                sss = linAlbedo * effSunColor * backLight * sssStrength * castShadow;
            }

            float rimFres = pow(1.0 - ndotv, 4.0);
            vec3 rim = linRimCol * rimFres * uRimStrength * (1.0 - uOvercast * 0.35);
            vec3 lightningAdd = linAlbedo * vec3(0.68, 0.80, 1.0) * uLightningFlash * (0.45 + 0.55 * hemi);

            vec3 lit = diffuseIbl + specIbl + bounceFill + directSun + sss + rim + lightningAdd + linAlbedo * emissiveBoost * 2.2;

            // Tactical night flashlight spotlight cone
            if (uFlashlightOn > 0.5) {
                vec3 toFrag = vWorldPos - uCamPos;
                float dist = length(toFrag);
                if (dist < 82.0 && dist > 0.5) {
                    vec3 dir = toFrag / dist;
                    float spot = smoothstep(0.84, 0.96, dot(dir, normalize(uCamFwd)));
                    float atten = (1.0 - dist / 82.0);
                    lit += linAlbedo * spot * atten * atten * 2.3;
                }
            }

            // Linear Atmospheric Aerial Perspective + Dynamic Dense Weather Fog + Valley Mist
            float fogFactor = 0.0;
            if (uFogMaxDist > 1.0) {
                float weatherRangeScale = mix(1.0, 0.24, clamp(uFogDensity, 0.0, 1.0));
                float effFogMax = max(uFogMaxDist * weatherRangeScale, 58.0);
                float fogStart = effFogMax * mix(0.24, 0.04, uFogDensity);
                float fogLin = clamp((camDist - fogStart) / max(effFogMax - fogStart, 12.0), 0.0, 1.0);
                float distFog = fogLin * fogLin * (3.0 - 2.0 * fogLin);
                float valleyMist = exp(-max(vWorldPos.y - 1.0, 0.0) * 0.055)
                                 * clamp((camDist - mix(42.0, 12.0, uFogDensity)) / (effFogMax * 0.82), 0.0, 1.0)
                                 * mix(0.26, 0.72, uFogDensity);
                fogFactor = clamp(distFog + valleyMist * (1.0 - distFog), 0.0, 0.98);
                float sunScatter = pow(max(dot(normalize(vWorldPos - uCamPos), sun), 0.0), 5.0) * (1.0 - uOvercast * 0.85);
                vec3 aerialFog = mix(effFogCol, effSunColor * 0.90 + effFogCol * 0.16, sunScatter * 0.34);
                aerialFog += vec3(0.55, 0.68, 0.85) * uLightningFlash * 0.45;
                lit = mix(lit, aerialFog, fogFactor);
            }

            if (uHdrOutput > 0.5) {
                // Fade SSR weight in dense distant fog so distant fogged objects don't waste SSR rays
                float outSsr = clamp(ssrMask * (1.0 - fogFactor) * smoothstep(145.0, 75.0, camDist), 0.0, 1.0);
                fragColor = vec4(lit * uHdrScale, outSsr);
            } else {
                fragColor = vec4(toSrgb(acesFilm(lit * 1.08)), 1.0);
            }
        }
    """

    // 2. Instanced Lit Shader for Trees, Rocks & Wind-Swaying 3D Grass Tufts (Exact Inverse-Scale Normals!)
    const val INSTANCED_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        layout(location = 3) in vec4 aInstPosRot;
        layout(location = 4) in vec3 aInstScale;
        layout(location = 5) in vec3 aInstColor;

        uniform mat4 uViewProj;
        uniform mat4 uLightViewProj;
        uniform float uTime;
        uniform float uWindStrength;

        out vec3 vWorldPos;
        out vec3 vLocalPos;
        out vec3 vNormal;
        out vec3 vColor;
        out vec2 vUv;
        out vec4 vLightSpacePos;
        out vec3 vObjScale;

        void main() {
            float c = cos(aInstPosRot.w);
            float s = sin(aInstPosRot.w);
            vec3 scaled = aPos * aInstScale;
            vec3 rotated = vec3(scaled.x * c - scaled.z * s, scaled.y, scaled.x * s + scaled.z * c);
            vec3 wp = rotated + aInstPosRot.xyz;
            if (uWindStrength > 0.001) {
                float bend = max(aPos.y, 0.0);
                float bendSq = bend * bend;
                float gust = sin(uTime * 2.2 + aInstPosRot.x * 0.30 + aInstPosRot.z * 0.22)
                           + 0.35 * sin(uTime * 4.6 + aInstPosRot.x * 0.72 - aInstPosRot.z * 0.48);
                wp.x += gust * bendSq * uWindStrength;
                wp.z += cos(uTime * 1.8 + aInstPosRot.z * 0.28) * bendSq * uWindStrength * 0.65;
            }
            vec3 invScaledN = aNormal / max(aInstScale, vec3(0.001));
            vec3 rn = vec3(invScaledN.x * c - invScaledN.z * s, invScaledN.y, invScaledN.x * s + invScaledN.z * c);
            vWorldPos = wp;
            vLocalPos = aPos;
            vNormal = normalize(rn);
            vColor = aInstColor * aColor;
            vUv = vec2(0.5, 0.5);
            vLightSpacePos = uLightViewProj * vec4(wp, 1.0);
            vObjScale = aInstScale;
            gl_Position = uViewProj * vec4(wp, 1.0);
        }
    """

    // 3. Linear HDR Atmospheric Sky Dome with Volumetric Cumulus Clouds & Solar Halo
    const val SKY_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        uniform mat4 uViewProjNoTrans;
        out vec3 vDir;
        void main() {
            vDir = normalize(aPos);
            vec4 p = uViewProjNoTrans * vec4(aPos, 1.0);
            gl_Position = p.xyww;
        }
    """

    const val SKY_FRAG = """#version 300 es
        precision highp float;
        in vec3 vDir;
        uniform vec3 uSkyTop;
        uniform vec3 uSkyHorizon;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform float uTime;
        uniform float uIsNight;
        uniform float uOvercast;
        uniform float uFogDensity;
        uniform float uLightningFlash;
        uniform float uHdrOutput;
        uniform float uHdrScale;
        out vec4 fragColor;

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

        float cloudFbm(vec2 p) {
            float sum = 0.0;
            float amp = 0.52;
            mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
            for (int i = 0; i < 4; i++) {
                sum += amp * vNoise(p);
                p = rot * p * 2.04 + vec2(9.2, 4.7);
                amp *= 0.48;
            }
            return sum;
        }

        vec3 toLinear(vec3 c) {
            return pow(max(c, vec3(0.0008)), vec3(2.2));
        }

        vec3 toSrgb(vec3 c) {
            return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
        }

        vec3 acesFilm(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        void main() {
            vec3 d = normalize(vDir);
            vec3 sun = normalize(uSunDir);
            float h = clamp(d.y, 0.0, 1.0);

            vec3 linTop = toLinear(uSkyTop);
            vec3 linHoriz = toLinear(uSkyHorizon);
            vec3 linSun = toLinear(uSunColor);

            vec3 stormTop = toLinear(vec3(0.16, 0.21, 0.28) * mix(1.0, 0.36, uIsNight));
            vec3 stormHoriz = toLinear(vec3(0.40, 0.46, 0.54) * mix(1.0, 0.34, uIsNight));
            vec3 skyTopEff = mix(linTop, stormTop, uOvercast * 0.82);
            vec3 skyHorizEff = mix(linHoriz, stormHoriz, clamp(uOvercast * 0.72 + uFogDensity * 0.35, 0.0, 1.0));

            vec3 sky = mix(skyHorizEff, skyTopEff, pow(h, 0.48));
            float horizGlow = exp(-abs(d.y) * 9.5);
            sky = mix(sky, skyHorizEff * 1.12, horizGlow * (0.42 + uFogDensity * 0.38));

            float sunVis = (1.0 - uOvercast * 0.88) * (1.0 - uFogDensity * 0.65);
            float sunDot = max(dot(d, sun), 0.0);
            sky += linSun * pow(sunDot, 5.0) * 0.26 * sunVis;
            sky += linSun * pow(sunDot, 42.0) * 0.75 * sunVis;
            float sunDisc = smoothstep(0.9986, 0.9995, sunDot);
            sky += linSun * sunDisc * 6.5 * sunVis;

            if (d.y > 0.025) {
                float speed = mix(1.0, 2.4, uOvercast);
                vec2 cloudUv = d.xz / (d.y + 0.18) * 1.45 + vec2(uTime * 0.0085 * speed, uTime * 0.0042 * speed);
                float c1 = cloudFbm(cloudUv);
                float c2 = cloudFbm(cloudUv * 2.15 + vec2(-uTime * 0.004 * speed, 11.3));
                float lo = mix(0.46, 0.16, uOvercast);
                float hi = mix(0.78, 0.58, uOvercast);
                float density = smoothstep(lo, hi, c1 * 0.76 + c2 * 0.24);
                float horizonFade = smoothstep(0.025, 0.24, d.y);
                density *= horizonFade * mix(0.88, 0.97, uOvercast);

                vec2 sunOffset = normalize(sun.xz + vec2(0.0001)) * 0.14;
                float cLit = cloudFbm(cloudUv + sunOffset);
                float lightDiff = clamp((c1 - cLit) * 2.4 + 0.55, 0.0, 1.0);
                float silverLining = pow(sunDot, 8.0) * 0.65 * sunVis;

                vec3 cloudBright = mix(vec3(0.94, 0.96, 1.0), linSun * 1.28, 0.42) * mix(1.0, 0.18, uIsNight);
                vec3 stormBright = toLinear(vec3(0.50, 0.55, 0.62) * mix(1.0, 0.30, uIsNight));
                cloudBright = mix(cloudBright, stormBright, uOvercast * 0.85);
                vec3 cloudShadow = mix(skyTopEff * 0.68 + toLinear(vec3(0.22, 0.25, 0.32)), skyHorizEff * 0.58, 0.45) * mix(1.0, 0.28, uIsNight);
                vec3 cloudCol = mix(cloudShadow, cloudBright, clamp(lightDiff + silverLining, 0.0, 1.0));
                cloudCol += vec3(0.85, 0.92, 1.0) * uLightningFlash * (0.40 + 0.70 * c2);
                sky = mix(sky, cloudCol, density);
            }

            if (uIsNight > 0.5 && uOvercast < 0.45 && d.y > 0.08) {
                vec2 starUv = floor(d.xz / (d.y + 0.25) * 160.0);
                float sVal = hash21(starUv);
                float star = step(0.994, sVal) * smoothstep(0.08, 0.35, d.y) * (1.0 - uOvercast * 2.0);
                sky += vec3(0.85, 0.92, 1.0) * star * 1.4;
            }

            sky += vec3(0.65, 0.78, 1.0) * uLightningFlash * 0.45;
            if (uHdrOutput > 0.5) {
                fragColor = vec4(sky * uHdrScale, 0.0);
            } else {
                fragColor = vec4(toSrgb(acesFilm(sky * 1.08)), 1.0);
            }
        }
    """

    // 4. Fullscreen Textured Lobby Backdrop Shader (Linear HDR-aware)
    const val BG_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 6) in vec2 aUv;
        out vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = vec4(aPos.xy, 0.9999, 1.0);
        }
    """

    const val BG_FRAG = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uBgTex;
        uniform float uHdrOutput;
        uniform float uHdrScale;
        out vec4 fragColor;
        void main() {
            vec3 img = texture(uBgTex, vUv).rgb;
            vec2 c = vUv - vec2(0.5, 0.48);
            float vig = smoothstep(0.90, 0.20, length(c * vec2(1.18, 1.0)));
            float bottomDark = smoothstep(0.0, 0.34, 1.0 - vUv.y);
            vec3 col = img * (0.48 + 0.52 * vig) * (0.42 + 0.58 * bottomDark);
            if (uHdrOutput > 0.5) {
                vec3 lin = pow(max(col, vec3(0.0008)), vec3(2.2)) * 1.05;
                fragColor = vec4(lin * uHdrScale, 0.0);
            } else {
                fragColor = vec4(col, 1.0);
            }
        }
    """

    // 5. Depth-Aware SSR Reflective Ocean Water, Volumetric Storm Wall, Contact Shadows & HDR FX Shader
    const val FX_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 6) in vec2 aUv;
        uniform mat4 uMVP;
        uniform mat4 uModel;
        out vec3 vWorldPos;
        out vec3 vLocalPos;
        out vec2 vUv;
        void main() {
            vLocalPos = aPos;
            vUv = aUv;
            vWorldPos = (uModel * vec4(aPos, 1.0)).xyz;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val FX_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorldPos;
        in vec3 vLocalPos;
        in vec2 vUv;
        uniform vec4 uColor;
        uniform float uTime;
        uniform int uMode;
        uniform vec3 uFogColor;
        uniform float uFogMaxDist;
        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyTop;
        uniform vec3 uSkyHorizon;
        uniform float uOvercast;
        uniform float uFogDensity;
        uniform float uLightningFlash;
        uniform float uHdrOutput;
        uniform float uHdrScale;
        uniform float uWaterSsrActive;
        uniform sampler2D uOpaqueColorTex;
        uniform sampler2D uOpaqueDepthTex;
        uniform mat4 uViewProj;
        uniform mat4 uInvViewProj;
        uniform vec2 uScreenSize;
        out vec4 fragColor;

        float hash21(vec2 p) {
            p = fract(p * vec2(127.1, 311.7));
            p += dot(p, p + 34.5);
            return fract(p.x * p.y);
        }

        float wNoise(vec2 p) {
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

        vec3 toSrgb(vec3 c) {
            return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
        }

        vec3 acesFilm(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        vec3 worldPosFromDepth(vec2 uv, float depth) {
            vec4 clip = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
            vec4 wp = uInvViewProj * clip;
            return wp.xyz / max(wp.w, 1e-5);
        }

        void main() {
            vec4 col = uColor;
            if (uMode == 1) {
                // Volumetric Blue-Zone Energy Wall (HDR emissive so Bloom halos the energy edge!)
                float pulse = 0.5 + 0.5 * sin(vWorldPos.y * 0.18 - uTime * 3.8 + sin(vWorldPos.x * 0.04 + vWorldPos.z * 0.04) * 2.0);
                float grid = smoothstep(0.92, 1.0, abs(sin(vWorldPos.x * 0.35 + vWorldPos.z * 0.35))) * 0.22;
                float edge = smoothstep(0.0, 12.0, vWorldPos.y + 8.0);
                vec3 wallCol = mix(vec3(0.05, 0.36, 0.95), vec3(0.28, 0.88, 1.25), pulse * 0.60 + grid);
                col.rgb = (uHdrOutput > 0.5) ? (wallCol * 1.45 * uHdrScale) : wallCol;
                col.a = (0.24 + pulse * 0.16 + grid) * (1.0 - smoothstep(140.0, 240.0, vWorldPos.y)) * (0.4 + 0.6 * edge);
            } else if (uMode == 2) {
                // Depth-Aware Screen-Space Reflected Ocean & Lakes
                vec2 wp = vWorldPos.xz;
                float stormChop = 1.0 + uOvercast * 0.85;
                float w1 = sin(wp.x * 0.15 + uTime * 1.45 * stormChop + wp.y * 0.09);
                float w2 = cos(wp.y * 0.22 - uTime * 1.25 * stormChop + wp.x * 0.12);
                float w3 = wNoise(wp * 0.36 + vec2(uTime * 0.48 * stormChop, -uTime * 0.32 * stormChop));
                float w4 = wNoise(wp * 1.18 - vec2(uTime * 0.72 * stormChop, uTime * 0.54 * stormChop));
                float w5 = wNoise(wp * 2.85 + vec2(-uTime * 0.88, uTime * 0.64));

                vec3 wn = normalize(vec3(
                    (w1 * 0.08 + (w3 - 0.5) * 0.15 + (w4 - 0.5) * 0.09 + (w5 - 0.5) * 0.05) * stormChop,
                    1.0,
                    (w2 * 0.08 + (w4 - 0.5) * 0.15 - (w3 - 0.5) * 0.09 + (w5 - 0.5) * 0.05) * stormChop
                ));
                vec3 viewDir = normalize(uCamPos - vWorldPos);
                vec3 sun = normalize(uSunDir);
                vec3 refl = reflect(-viewDir, wn);

                vec3 linTop = toLinear(uSkyTop);
                vec3 linHoriz = toLinear(uSkyHorizon);
                vec3 linSun = toLinear(uSunColor) * (1.0 - uOvercast * 0.62);
                vec3 linFog = toLinear(uFogColor);
                vec3 stormTint = toLinear(vec3(0.40, 0.46, 0.54));
                vec3 effFog = mix(linFog, mix(linFog * 0.70, stormTint, 0.55), clamp(uOvercast * 0.82 + uFogDensity * 0.35, 0.0, 1.0));

                float fres = 0.03 + 0.97 * pow(1.0 - max(dot(wn, viewDir), 0.0), 4.6);
                vec3 skyRefl = mix(mix(linHoriz, effFog, uOvercast * 0.75), mix(linTop, stormTint * 0.6, uOvercast * 0.80), clamp(refl.y * 0.78 + 0.14, 0.0, 1.0));
                skyRefl += vec3(0.75, 0.88, 1.0) * uLightningFlash * 0.85;

                // True Depth Absorption + Shoreline Breaking Foam + Live Screen-Space Reflections!
                float waterDepth = 8.0;
                vec3 underWaterColor = toLinear(vec3(0.03, 0.12, 0.19));
                float shoreFoam = 0.0;
                vec3 finalRefl = skyRefl;

                if (uWaterSsrActive > 0.5) {
                    vec2 screenUv = gl_FragCoord.xy / max(uScreenSize, vec2(1.0));
                    float sceneDepth = texture(uOpaqueDepthTex, screenUv).r;
                    if (sceneDepth < 0.9999) {
                        vec3 floorWp = worldPosFromDepth(screenUv, sceneDepth);
                        waterDepth = max(vWorldPos.y - floorWp.y, 0.0);
                        vec2 refractUv = clamp(screenUv + wn.xz * (0.018 * clamp(waterDepth / 3.5, 0.0, 1.0)), vec2(0.002), vec2(0.998));
                        underWaterColor = texture(uOpaqueColorTex, refractUv).rgb / max(uHdrScale, 0.001);
                        // Animated sunlight caustic ripples projected onto shallow submerged seabed
                        float causticFade = (1.0 - smoothstep(0.15, 3.8, waterDepth)) * (1.0 - uOvercast * 0.75);
                        if (causticFade > 0.02) {
                            float cA = wNoise(floorWp.xz * 1.45 + vec2(uTime * 0.62, -uTime * 0.44));
                            float cB = wNoise(floorWp.xz * 1.85 - vec2(uTime * 0.52, uTime * 0.68));
                            float caustic = pow(clamp(1.0 - abs(cA - cB) * 3.2, 0.0, 1.0), 3.0);
                            underWaterColor += linSun * caustic * causticFade * 0.42;
                        }
                        // Animated lapping coastal shoreline foam where depth < 1.45m
                        float shoreBand = 1.0 - smoothstep(0.0, 1.45, waterDepth);
                        float foamWave = sin(waterDepth * 9.5 - uTime * 3.5 + w3 * 4.8);
                        shoreFoam = shoreBand * smoothstep(0.12, 0.72, foamWave * 0.5 + 0.5 + shoreBand * 0.48) * 0.78;
                    }

                    // 12-Step World-Space Raymarch SSR across ocean surface!
                    vec3 rayDir = normalize(vec3(refl.x, max(refl.y, 0.02), refl.z));
                    float stepLen = 2.4;
                    vec3 rayPos = vWorldPos + rayDir * 1.4;
                    for (int i = 0; i < 12; i++) {
                        vec4 clip = uViewProj * vec4(rayPos, 1.0);
                        if (clip.w <= 0.1) break;
                        vec3 ndc = clip.xyz / clip.w;
                        vec2 ruv = ndc.xy * 0.5 + 0.5;
                        if (ruv.x < 0.01 || ruv.x > 0.99 || ruv.y < 0.01 || ruv.y > 0.99) break;
                        float rDepth = texture(uOpaqueDepthTex, ruv).r;
                        float rayDepth = ndc.z * 0.5 + 0.5;
                        if (rayDepth > rDepth && rDepth < 0.9998) {
                            vec3 hitWp = worldPosFromDepth(ruv, rDepth);
                            float distErr = length(hitWp - rayPos);
                            if (distErr < stepLen * 2.6 && hitWp.y > vWorldPos.y - 0.5) {
                                vec3 ssrSample = texture(uOpaqueColorTex, ruv).rgb / max(uHdrScale, 0.001);
                                float edgeFade = smoothstep(0.0, 0.12, ruv.x) * smoothstep(1.0, 0.88, ruv.x)
                                               * smoothstep(0.0, 0.12, ruv.y) * smoothstep(1.0, 0.88, ruv.y);
                                finalRefl = mix(skyRefl, ssrSample, edgeFade * 0.88);
                                break;
                            }
                        }
                        rayPos += rayDir * stepLen;
                        stepLen *= 1.28;
                    }
                }

                vec3 deepCol = toLinear(vec3(0.018, 0.09, 0.17));
                vec3 shallowCol = toLinear(vec3(0.045, 0.28, 0.34));
                float depthT = 1.0 - exp(-waterDepth * 0.34);
                float waveCrest = clamp(0.40 + 0.36 * w3 + 0.18 * (w1 * w2), 0.0, 1.0);
                vec3 waterTint = mix(shallowCol, deepCol, depthT) * (0.85 + 0.25 * waveCrest) * (1.0 - uOvercast * 0.28);
                vec3 waterBody = mix(underWaterColor * vec3(0.68, 0.92, 0.90), waterTint, clamp(depthT * 0.88 + 0.12, 0.0, 1.0));

                // Subsurface turquoise sunlight scatter through wave crests
                float crestSss = pow(max(dot(viewDir, -sun), 0.0), 3.0) * smoothstep(0.45, 0.92, waveCrest) * (1.0 - uOvercast * 0.75);
                waterBody += toLinear(vec3(0.05, 0.36, 0.38)) * crestSss * 0.85;

                vec3 halfV = normalize(sun + viewDir);
                float glitter = pow(max(dot(wn, halfV), 0.0), 260.0) * 3.8;
                float broadSpec = pow(max(dot(wn, halfV), 0.0), 34.0) * 0.42;
                float foamThresh = mix(0.76, 0.64, uOvercast);
                float whiteCap = smoothstep(foamThresh, 0.93, w3 * 0.45 + w4 * 0.35 + w5 * 0.20) * mix(0.28, 0.48, uOvercast);
                float totalFoam = clamp(whiteCap + shoreFoam, 0.0, 0.85);

                vec3 waterRgb = mix(waterBody, finalRefl, clamp(fres * 0.90, 0.0, 0.94))
                              + linSun * (glitter + broadSpec)
                              + vec3(0.86, 0.92, 0.96) * totalFoam;

                float dist = length(vWorldPos - uCamPos);
                float weatherRangeScale = mix(1.0, 0.24, clamp(uFogDensity, 0.0, 1.0));
                float effFogMax = max(uFogMaxDist * weatherRangeScale, 58.0);
                float fogStart = effFogMax * mix(0.24, 0.04, uFogDensity);
                float fogLin = clamp((dist - fogStart) / max(effFogMax - fogStart, 12.0), 0.0, 1.0);
                float fog = fogLin * fogLin * (3.0 - 2.0 * fogLin);
                waterRgb = mix(waterRgb, effFog + vec3(0.55, 0.68, 0.85) * uLightningFlash * 0.45, fog);

                if (uHdrOutput > 0.5) {
                    col.rgb = waterRgb * uHdrScale;
                } else {
                    col.rgb = toSrgb(acesFilm(waterRgb * 1.08));
                }
                col.a = clamp(smoothstep(0.0, 0.35, waterDepth) * (0.86 + fres * 0.14) + totalFoam * 0.35, 0.25, 0.98);
            } else if (uMode == 3) {
                // Soft Grounded Contact Shadow Decal
                vec2 p = vLocalPos.xz * 2.0;
                float r2 = dot(p, p);
                float soft = exp(-r2 * 2.8) * smoothstep(1.0, 0.18, sqrt(r2));
                col.rgb = (uHdrOutput > 0.5) ? (toLinear(uColor.rgb) * uHdrScale) : uColor.rgb;
                col.a = uColor.a * soft;
            } else {
                // Ballistic Tracers, Explosions, Smoke & Rain Streaks (HDR linear so muzzle flashes & tracers bloom!)
                if (uHdrOutput > 0.5) {
                    float luma = dot(uColor.rgb, vec3(0.299, 0.587, 0.114));
                    float hdrBoost = (luma > 0.68) ? 2.15 : 1.0;
                    col.rgb = toLinear(uColor.rgb) * hdrBoost * uHdrScale;
                }
            }
            fragColor = col;
        }
    """

    fun compileProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            throw RuntimeException("GL Program link error: $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw RuntimeException("GL Shader compile error: $log")
        }
        return shader
    }
}
