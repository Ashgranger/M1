package com.example.game.render

import android.opengl.GLES30

// ============================================================================
// SECTION: REALISTIC PBR, REAL-TIME PCF SHADOW MAP, CLOUDS & OCEAN SHADERS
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

    // 1. Standard Lit PBR-Inspired World & Textured Character Shader with Real-Time Sun Shadow Map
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

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vLocalPos = aPos;
            vNormal = normalize(mat3(uModel) * aNormal);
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

        out vec4 fragColor;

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

        // 9-Tap Soft PCF Hardware Shadow Map Sampling with Smooth Edge Fade
        float sampleSunShadow(vec4 lightPos, float ndotl) {
            if (uShadowMapActive < 0.5) return 1.0;
            vec3 proj = lightPos.xyz / lightPos.w;
            proj = proj * 0.5 + 0.5;
            if (proj.z > 0.999 || proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99) {
                return 1.0;
            }
            float edgeDist = max(abs(proj.x - 0.5), abs(proj.y - 0.5)) * 2.0;
            float edgeFade = 1.0 - smoothstep(0.76, 0.98, edgeDist);
            float bias = max(0.0028 * (1.0 - max(ndotl, 0.0)), 0.00075);
            float texel = 1.0 / 1024.0;
            float occ = 0.0;
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    float d = texture(uShadowMap, proj.xy + vec2(float(x), float(y)) * texel * 1.35).r;
                    occ += (proj.z - bias > d) ? 1.0 : 0.0;
                }
            }
            occ /= 9.0;
            return mix(1.0, 1.0 - occ * 0.68, edgeFade);
        }

        // ACES Filmic Tone Mapping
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
            vec3 sun = normalize(uSunDir);
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            float camDist = length(vWorldPos - uCamPos);

            vec2 triUv = (abs(n.y) > 0.65) ? vWorldPos.xz :
                         (abs(n.x) > abs(n.z) ? vWorldPos.zy : vWorldPos.xy);

            vec3 albedo = vColor;
            float texLuma = 0.5;
            if (uUseTex > 0.5) {
                vec2 sampleUv = (uWorldTexScale > 0.0001) ? (triUv * uWorldTexScale) : vUv;
                vec3 texSample = texture(uAlbedoTex, sampleUv).rgb;
                texLuma = dot(texSample, vec3(0.299, 0.587, 0.114));
                albedo *= texSample;
            }

            float specPower = 22.0;
            float specStrength = 0.14;
            float wrapDiffuse = 0.0;
            float emissiveBoost = 0.0;
            float bumpH = 0.0;
            float bumpStrength = 0.0;
            float envReflect = 0.0;
            float sssStrength = 0.0;
            float microAo = 1.0;

            if (uMaterialId == 1) {
                // MAT_CLOTH: Woven tactical Ripstop / Cordura fabric
                float weave = sin(vUv.x * 240.0) * sin(vUv.y * 240.0) * 0.025;
                albedo *= (0.98 + weave);
                bumpH = texLuma;
                bumpStrength = (uUseTex > 0.5) ? 0.09 : 0.0;
                specPower = 14.0;
                specStrength = 0.08;
                wrapDiffuse = 0.14;
            } else if (uMaterialId == 2) {
                // MAT_SKIN: Warm subsurface-wrapped realistic skin
                specPower = 28.0;
                specStrength = 0.18;
                wrapDiffuse = 0.34;
            } else if (uMaterialId == 3) {
                // MAT_GUNMETAL: Brushed tactical steel & titanium armor
                float brush = fbm2(vec2(vUv.x * 48.0, vUv.y * 14.0));
                albedo *= (0.92 + brush * 0.14);
                bumpH = brush * 0.6 + texLuma * 0.4;
                bumpStrength = 0.10;
                specPower = 74.0;
                specStrength = 0.78;
                envReflect = 0.22;
            } else if (uMaterialId == 4) {
                // MAT_VISOR_GLASS: Glossy reflective ballistic optics & tinted glass
                float fres = pow(1.0 - max(dot(n, viewDir), 0.0), 2.5);
                vec3 skyRefl = mix(vec3(0.20, 0.34, 0.48), uSunColor * 1.28, clamp(n.y * 0.5 + 0.5, 0.0, 1.0));
                albedo = mix(albedo, skyRefl, 0.38 + fres * 0.54);
                specPower = 160.0;
                specStrength = 1.48;
                envReflect = 0.48;
            } else if (uMaterialId == 5) {
                // MAT_CAST_IRON: Forged matte carbon steel / ballistic shield plate
                float pebble = valueNoise(vLocalPos.xz * 52.0 + vLocalPos.xy * 40.0);
                albedo *= (0.90 + pebble * 0.16);
                bumpH = pebble;
                bumpStrength = 0.12;
                specPower = 54.0;
                specStrength = 0.65;
                envReflect = 0.18;
            } else if (uMaterialId == 6) {
                // MAT_GLASS_TOWER: Realistic Metro skyscraper curtain wall with blinds, spandrels & sky reflection
                if (abs(n.y) < 0.5) {
                    vec2 cell = vec2(triUv.x / 2.5, triUv.y / 3.5);
                    vec2 f = fract(cell);
                    vec2 id = floor(cell);
                    float isGlass = step(0.11, f.x) * step(f.x, 0.89) * step(0.17, f.y) * step(f.y, 0.86);
                    float winRnd = hash21(id);
                    float blinds = smoothstep(0.32, 0.72, f.y) * step(0.45, hash21(id + 7.3));
                    float litWin = step(0.72, winRnd);
                    vec3 reflSky = mix(uFogColor * 0.62, vec3(0.24, 0.45, 0.72), clamp(f.y * 0.7 + 0.2, 0.0, 1.0));
                    vec3 darkInterior = mix(vec3(0.05, 0.09, 0.14), reflSky, 0.48);
                    vec3 warmOffice = vec3(0.88, 0.76, 0.54) * (0.45 + 0.55 * f.y);
                    vec3 glassCol = mix(darkInterior, warmOffice, litWin * 0.55);
                    glassCol = mix(glassCol, vec3(0.34, 0.36, 0.38), blinds * 0.36);
                    float mullion = 1.0 - isGlass;
                    float spandrel = step(f.y, 0.17);
                    vec3 frameCol = mix(albedo * 0.72, albedo * 0.52, spandrel);
                    albedo = mix(glassCol, frameCol, mullion);
                    bumpH = mullion * 0.85 + texLuma * 0.15;
                    bumpStrength = 0.20;
                    specPower = mix(132.0, 18.0, mullion);
                    specStrength = mix(1.08, 0.12, mullion);
                    envReflect = mix(0.46, 0.05, mullion);
                    emissiveBoost = isGlass * litWin * 0.22;
                } else {
                    float roofTar = fbm2(triUv * 0.65);
                    albedo *= (0.76 + roofTar * 0.26);
                    bumpH = roofTar * 0.6 + texLuma * 0.4;
                    bumpStrength = 0.16;
                }
            } else if (uMaterialId == 7) {
                // MAT_BRICK_WALL: Textured running-bond weathered clay brickwork with recessed mortar
                if (abs(n.y) < 0.6) {
                    float rainStreak = fbm2(vec2(triUv.x * 0.45, triUv.y * 0.08));
                    albedo *= (0.88 + rainStreak * 0.20);
                    bumpH = texLuma * 0.80 + rainStreak * 0.20;
                    bumpStrength = 0.26;
                    specPower = 14.0;
                    specStrength = 0.09;
                } else {
                    float grit = fbm2(triUv * 1.4);
                    albedo *= (0.82 + grit * 0.22);
                    bumpH = grit;
                    bumpStrength = 0.14;
                }
            } else if (uMaterialId == 8) {
                // MAT_CONCRETE: Textured architectural poured concrete panels & weathering
                float weathering = fbm2(vec2(triUv.x * 0.28, triUv.y * 0.12));
                albedo *= (0.88 + weathering * 0.20);
                bumpH = texLuma * 0.75 + weathering * 0.25;
                bumpStrength = 0.20;
                specPower = 16.0;
                specStrength = 0.11;
            } else if (uMaterialId == 9) {
                // MAT_ASPHALT: Textured grainy highway tarmac with coarse aggregate, cracks & tire oil sheen
                float oilPatch = fbm2(vWorldPos.xz * 0.14);
                albedo *= (0.90 + oilPatch * 0.16);
                bumpH = texLuma * 0.72 + oilPatch * 0.28;
                bumpStrength = 0.22;
                specPower = mix(24.0, 56.0, smoothstep(0.45, 0.72, oilPatch));
                specStrength = mix(0.14, 0.36, smoothstep(0.45, 0.72, oilPatch));
            } else if (uMaterialId == 10) {
                // MAT_WOOD_CRATE: Textured military stenciled slatted timber crate
                bumpH = texLuma;
                bumpStrength = 0.22;
                specPower = 18.0;
                specStrength = 0.12;
            } else if (uMaterialId == 11) {
                // MAT_CAR_PAINT: Automotive clear-coat metallic paint
                float fres = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0);
                vec3 skyRefl = mix(uFogColor * 0.7, vec3(0.55, 0.70, 0.88), clamp(n.y * 0.5 + 0.5, 0.0, 1.0));
                albedo = mix(albedo, skyRefl, 0.14 + fres * 0.40);
                specPower = 104.0;
                specStrength = 0.98;
                envReflect = 0.38;
            } else if (uMaterialId == 12) {
                // MAT_TERRAIN: Textured grass/soil/pebble detail + macro biome mottling + cliff granite strata
                float macro = fbm2(vWorldPos.xz * 0.042);
                float mid = fbm2(vWorldPos.xz * 0.28);
                vec3 dryEarth = vec3(0.36, 0.30, 0.21);
                vec3 lushPatch = albedo * vec3(0.92, 1.08, 0.88);
                vec3 terrainCol = mix(albedo, lushPatch, smoothstep(0.35, 0.72, macro));
                terrainCol = mix(terrainCol, dryEarth, smoothstep(0.64, 0.86, mid) * 0.30);

                // Steep cliff layered granite rock
                float rockBand = smoothstep(0.86, 0.58, n.y);
                float strata = fbm2(vec2(vWorldPos.x * 0.16 + vWorldPos.z * 0.16, vWorldPos.y * 0.72));
                vec3 cliffCol = vec3(0.38, 0.36, 0.34) * (0.76 + strata * 0.42);
                terrainCol = mix(terrainCol, cliffCol, rockBand * 0.82);

                // Wet coastal shoreline darkening
                float wetShore = 1.0 - smoothstep(0.05, 1.35, vWorldPos.y);
                terrainCol *= mix(1.0, 0.62, wetShore);

                albedo = terrainCol;
                bumpH = texLuma * 0.62 + mid * 0.38;
                bumpStrength = mix(0.28, 0.08, clamp(camDist / 160.0, 0.0, 1.0));
                specPower = mix(14.0, 48.0, wetShore);
                specStrength = mix(0.06, 0.34, wetShore);
            } else if (uMaterialId == 13) {
                // MAT_STUDIO_FLOOR: Realistic tactical tarmac helipad pedestal + soft boot contact shadow
                float r = length(vWorldPos.xz);
                float grit = fbm2(vWorldPos.xz * 8.0);
                float ring1 = smoothstep(0.032, 0.0, abs(r - 0.88));
                float ring2 = smoothstep(0.024, 0.0, abs(r - 1.24));
                float tick = smoothstep(0.95, 1.0, abs(cos(atan(vWorldPos.z, vWorldPos.x) * 18.0))) * step(0.88, r) * step(r, 1.24);
                float shadowBoot = 1.0 - 0.64 * exp(-dot(vWorldPos.xz * vec2(1.45, 1.8), vWorldPos.xz * vec2(1.45, 1.8)) * 2.4);
                albedo = (albedo * (0.86 + grit * 0.22) + vec3(0.08, 0.78, 0.92) * (ring1 * 0.32 + tick * 0.14) + vec3(0.28, 0.34, 0.40) * ring2 * 0.24) * shadowBoot;
                bumpH = grit;
                bumpStrength = 0.14;
                specPower = 48.0;
                specStrength = 0.42;
            } else if (uMaterialId == 14) {
                // MAT_BARK: Deep vertical furrowed tree bark with lichen/moss
                float furrow = fbm2(vec2(atan(vLocalPos.z, vLocalPos.x) * 6.5, vWorldPos.y * 1.4));
                float grain = valueNoise(vec2(vWorldPos.x * 8.0 + vWorldPos.z * 8.0, vWorldPos.y * 4.5));
                albedo *= (0.68 + furrow * 0.48 + grain * 0.10);
                bumpH = furrow * 0.75 + grain * 0.25;
                bumpStrength = 0.34;
                specPower = 10.0;
                specStrength = 0.05;
            } else if (uMaterialId == 15) {
                // MAT_FOLIAGE: Leaf/needle clusters with backlit sun subsurface translucency
                float leaves = fbm2(vWorldPos.xz * 2.4 + vec2(vWorldPos.y * 1.7, -vWorldPos.y * 1.2));
                float microLeaf = valueNoise(vWorldPos.xz * 8.5 + vWorldPos.y * 6.0);
                float crownShade = clamp(vLocalPos.y * 0.45 + 0.78, 0.52, 1.15);
                albedo *= (0.76 + leaves * 0.38 + (microLeaf - 0.5) * 0.14) * crownShade;
                bumpH = leaves * 0.65 + microLeaf * 0.35;
                bumpStrength = 0.26;
                wrapDiffuse = 0.32;
                sssStrength = 0.36;
                specPower = 16.0;
                specStrength = 0.11;
            } else if (uMaterialId == 16) {
                // MAT_ROCK: Craggy stratified granite boulder with crevice AO and moss cap
                float strata = fbm2(vec2(triUv.x * 0.9, vWorldPos.y * 1.55));
                float crag = fbm2(triUv * 2.8);
                float moss = smoothstep(0.62, 0.88, n.y) * smoothstep(0.42, 0.70, fbm2(vWorldPos.xz * 0.8));
                vec3 rockCol = albedo * (0.70 + strata * 0.34 + crag * 0.22);
                vec3 mossCol = vec3(0.24, 0.34, 0.17);
                albedo = mix(rockCol, mossCol, moss * 0.55);
                bumpH = strata * 0.5 + crag * 0.5;
                bumpStrength = 0.30;
                microAo = 0.82 + 0.18 * strata;
                specPower = 20.0;
                specStrength = 0.12;
            } else if (uMaterialId == 17) {
                // MAT_METAL_BARREL: Industrial painted steel drum with rust patina
                float rust = smoothstep(0.55, 0.78, fbm2(triUv * 3.2));
                vec3 rustCol = vec3(0.42, 0.20, 0.10);
                albedo = mix(albedo, rustCol, rust * 0.45);
                bumpH = rust * 0.6;
                bumpStrength = 0.14;
                specPower = mix(64.0, 16.0, rust);
                specStrength = mix(0.68, 0.12, rust);
            } else if (uMaterialId == 18) {
                // MAT_CONTAINER: Corrugated ribbed steel shipping container with weathered paint & grime
                float corrug = 0.5 + 0.5 * sin(triUv.x * 16.0);
                float rust = smoothstep(0.60, 0.84, fbm2(triUv * 0.9));
                albedo = mix(albedo * (0.86 + corrug * 0.22), vec3(0.38, 0.21, 0.12), rust * 0.38);
                bumpH = corrug * 0.70 + texLuma * 0.30;
                bumpStrength = 0.28;
                specPower = mix(54.0, 14.0, rust);
                specStrength = mix(0.48, 0.10, rust);
            } else if (uMaterialId == 19) {
                // MAT_GRASS: Wind-swaying 3D wild meadow grass tuft with root darkening & sunlit tips
                float tip = clamp(vLocalPos.y, 0.0, 1.0);
                albedo *= mix(0.52, 1.24, tip);
                wrapDiffuse = 0.45;
                sssStrength = 0.42;
                specPower = 14.0;
                specStrength = 0.08;
            }

            if (bumpStrength > 0.001) {
                n = perturbNormal(n, vWorldPos, bumpH, bumpStrength);
            }

            // Dynamic Rain Wetness & Reflective Ground Puddles (asphalt, terrain, concrete, stone, gear sheen)
            if (uWetness > 0.01) {
                float porous = (uMaterialId == 4 || uMaterialId == 6 || uMaterialId == 11) ? 0.20 : 1.0;
                albedo *= mix(1.0, 0.72, uWetness * 0.65 * porous);
                specPower = mix(specPower, max(specPower, 82.0), uWetness * 0.72);
                specStrength = mix(specStrength, max(specStrength, 0.42), uWetness * 0.68);
                envReflect = max(envReflect, uWetness * 0.24);
                if (n.y > 0.76 && (uMaterialId == 9 || uMaterialId == 12 || uMaterialId == 8 || uMaterialId == 16)) {
                    float puddleNoise = fbm2(vWorldPos.xz * 0.22);
                    float puddleMask = smoothstep(0.56 - uWetness * 0.14, 0.74 - uWetness * 0.10, puddleNoise) * uWetness;
                    if (puddleMask > 0.02) {
                        n = normalize(mix(n, vec3(0.0, 1.0, 0.0), puddleMask * 0.85));
                        albedo *= mix(1.0, 0.58, puddleMask);
                        specPower = mix(specPower, 150.0, puddleMask);
                        specStrength = mix(specStrength, 1.15, puddleMask);
                        envReflect = max(envReflect, puddleMask * 0.68);
                    }
                }
            }

            vec3 halfVec = normalize(sun + viewDir);

            // Physical Hemisphere Ambient
            // Ground-contact architectural weathering & base ambient occlusion for buildings & containers
            float structBaseAo = 1.0;
            if (uMaterialId == 6 || uMaterialId == 7 || uMaterialId == 8 || uMaterialId == 18) {
                float baseT = clamp(vLocalPos.y + 0.5, 0.0, 1.0);
                structBaseAo = mix(0.68, 1.0, smoothstep(0.0, 0.24, baseT));
                albedo *= mix(vec3(0.84, 0.82, 0.78), vec3(1.0), smoothstep(0.0, 0.16, baseT));
            }

            float hemi = n.y * 0.5 + 0.5;
            vec3 stormTint = vec3(0.42, 0.48, 0.56);
            vec3 effFogCol = mix(uFogColor, mix(uFogColor * 0.72, stormTint, 0.55), clamp(uOvercast * 0.82 + uFogDensity * 0.35, 0.0, 1.0));
            vec3 skyAmb = mix(vec3(0.58, 0.72, 0.90), effFogCol * 1.12, 0.45 + uOvercast * 0.35);
            vec3 gndAmb = vec3(0.32, 0.28, 0.22) * (1.0 - uOvercast * 0.25);
            vec3 ambientLight = mix(gndAmb, skyAmb, hemi) * uAmbient * microAo * structBaseAo;
            vec3 effSunColor = uSunColor * (1.0 - uOvercast * 0.56);

            // Key Sun Light + Real-Time 9-Tap PCF Cast Shadow!
            float ndotlRaw = dot(n, sun);
            float ndotl = max((ndotlRaw + wrapDiffuse) / (1.0 + wrapDiffuse), 0.0);
            float fillDot = max(dot(n, normalize(vec3(-sun.x, 0.42, -sun.z))), 0.0);
            float shadowSoft = mix(1.0, 0.52 + 0.48 * smoothstep(0.0, 0.34, ndotl), uShadowsEnabled);
            float castShadow = (uShadowsEnabled > 0.5) ? sampleSunShadow(vLightSpacePos, ndotlRaw) : 1.0;

            // Foliage / Grass Backlit Subsurface Scattering
            vec3 sss = vec3(0.0);
            if (sssStrength > 0.001) {
                float backLight = pow(max(dot(viewDir, -sun), 0.0), 3.0) * 0.65 + 0.25 * max(0.0, 1.0 - abs(ndotlRaw));
                sss = albedo * effSunColor * backLight * sssStrength * castShadow;
            }

            // Blinn-Phong + Fresnel Specular (attenuated in cast shadow)
            float ndoth = max(dot(n, halfVec), 0.0);
            float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 3.2);
            float spec = pow(ndoth, specPower) * specStrength * step(0.0, ndotlRaw + 0.15) * castShadow;

            // Subtle Sky Environment Reflection (enhanced on puddles, optics, wet steel & car clear-coat)
            vec3 envCol = vec3(0.0);
            if (envReflect > 0.001) {
                vec3 reflDir = reflect(-viewDir, n);
                vec3 clearRefl = mix(effFogCol * 0.78, vec3(0.34, 0.58, 0.88), clamp(reflDir.y * 0.6 + 0.4, 0.0, 1.0));
                vec3 skyReflSample = mix(clearRefl, effFogCol * 1.15, uOvercast * 0.75);
                skyReflSample += vec3(0.75, 0.88, 1.0) * uLightningFlash * 0.75;
                envCol = skyReflSample * (0.25 + 0.75 * fresnel) * envReflect;
            }

            vec3 rim = uRimColor * fresnel * uRimStrength * (1.0 - uOvercast * 0.35);
            vec3 lightningAdd = albedo * vec3(0.68, 0.80, 1.0) * uLightningFlash * (0.45 + 0.55 * hemi);

            vec3 lit = albedo * (ambientLight + ndotl * shadowSoft * castShadow * effSunColor * 1.24 + fillDot * vec3(0.18, 0.22, 0.28) * structBaseAo)
                     + effSunColor * spec
                     + sss
                     + envCol
                     + rim
                     + lightningAdd
                     + albedo * emissiveBoost;

            // Tactical night flashlight spotlight cone
            if (uFlashlightOn > 0.5) {
                vec3 toFrag = vWorldPos - uCamPos;
                float dist = length(toFrag);
                if (dist < 82.0 && dist > 0.5) {
                    vec3 dir = toFrag / dist;
                    float spot = smoothstep(0.84, 0.96, dot(dir, normalize(uCamFwd)));
                    float atten = (1.0 - dist / 82.0);
                    lit += albedo * spot * atten * atten * 1.55;
                }
            }

            // Atmospheric Aerial Perspective + Dynamic Dense Weather Fog + Low-Lying Valley Mist
            if (uFogMaxDist > 1.0) {
                float weatherRangeScale = mix(1.0, 0.24, clamp(uFogDensity, 0.0, 1.0));
                float effFogMax = max(uFogMaxDist * weatherRangeScale, 58.0);
                float fogStart = effFogMax * mix(0.22, 0.04, uFogDensity);
                float fogLin = clamp((camDist - fogStart) / max(effFogMax - fogStart, 12.0), 0.0, 1.0);
                float distFog = fogLin * fogLin * (3.0 - 2.0 * fogLin);
                float valleyMist = exp(-max(vWorldPos.y - 1.0, 0.0) * 0.055)
                                 * clamp((camDist - mix(42.0, 12.0, uFogDensity)) / (effFogMax * 0.82), 0.0, 1.0)
                                 * mix(0.32, 0.72, uFogDensity);
                float fogFactor = clamp(distFog + valleyMist * (1.0 - distFog), 0.0, 0.98);
                float sunScatter = pow(max(dot(normalize(vWorldPos - uCamPos), sun), 0.0), 5.0) * (1.0 - uOvercast * 0.85);
                vec3 aerialFog = mix(effFogCol, effSunColor * 0.94 + effFogCol * 0.14, sunScatter * 0.36);
                aerialFog += vec3(0.55, 0.68, 0.85) * uLightningFlash * 0.45;
                lit = mix(lit, aerialFog, fogFactor);
            }

            lit = acesFilm(lit * 1.08);
            fragColor = vec4(lit, 1.0);
        }
    """

    // 2. Instanced Lit Shader for Trees, Rocks & Wind-Swaying 3D Grass Tufts (with Shadow Map coords!)
    const val INSTANCED_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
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

        void main() {
            float c = cos(aInstPosRot.w);
            float s = sin(aInstPosRot.w);
            vec3 scaled = aPos * aInstScale;
            vec3 rotated = vec3(scaled.x * c - scaled.z * s, scaled.y, scaled.x * s + scaled.z * c);
            vec3 wp = rotated + aInstPosRot.xyz;
            // Subtle organic wind sway on upper tree boughs & 3D meadow grass tips
            if (uWindStrength > 0.001) {
                float bend = max(aPos.y, 0.0);
                float gust = sin(uTime * 2.1 + aInstPosRot.x * 0.35 + aInstPosRot.z * 0.27);
                wp.x += gust * bend * uWindStrength;
                wp.z += cos(uTime * 1.7 + aInstPosRot.z * 0.31) * bend * uWindStrength * 0.65;
            }
            vec3 rn = vec3(aNormal.x * c - aNormal.z * s, aNormal.y, aNormal.x * s + aNormal.z * c);
            vWorldPos = wp;
            vLocalPos = aPos;
            vNormal = normalize(rn);
            vColor = aInstColor;
            vUv = vec2(0.5, 0.5);
            vLightSpacePos = uLightViewProj * vec4(wp, 1.0);
            gl_Position = uViewProj * vec4(wp, 1.0);
        }
    """

    // 3. Photorealistic Atmospheric Sky Dome with Drifting Volumetric-Style Clouds & Solar Halo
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

            vec3 stormTop = vec3(0.16, 0.21, 0.28) * mix(1.0, 0.36, uIsNight);
            vec3 stormHoriz = vec3(0.40, 0.46, 0.54) * mix(1.0, 0.34, uIsNight);
            vec3 skyTopEff = mix(uSkyTop, stormTop, uOvercast * 0.82);
            vec3 skyHorizEff = mix(uSkyHorizon, stormHoriz, clamp(uOvercast * 0.72 + uFogDensity * 0.35, 0.0, 1.0));

            vec3 sky = mix(skyHorizEff, skyTopEff, pow(h, 0.52));
            float horizGlow = exp(-abs(d.y) * 9.5);
            sky = mix(sky, skyHorizEff * 1.10, horizGlow * (0.42 + uFogDensity * 0.38));

            float sunVis = (1.0 - uOvercast * 0.88) * (1.0 - uFogDensity * 0.65);
            float sunDot = max(dot(d, sun), 0.0);
            sky += uSunColor * pow(sunDot, 5.0) * 0.22 * sunVis;
            sky += uSunColor * pow(sunDot, 42.0) * 0.55 * sunVis;
            float sunDisc = smoothstep(0.9986, 0.9995, sunDot);
            sky += uSunColor * sunDisc * 3.2 * sunVis;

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
                float silverLining = pow(sunDot, 8.0) * 0.48 * sunVis;

                vec3 cloudBright = mix(vec3(0.96, 0.97, 1.0), uSunColor * 1.15, 0.45) * mix(1.0, 0.28, uIsNight);
                vec3 stormBright = vec3(0.52, 0.57, 0.64) * mix(1.0, 0.30, uIsNight);
                cloudBright = mix(cloudBright, stormBright, uOvercast * 0.85);
                vec3 cloudShadow = mix(skyTopEff * 0.72 + vec3(0.16, 0.19, 0.24), skyHorizEff * 0.62, 0.45) * mix(1.0, 0.35, uIsNight);
                vec3 cloudCol = mix(cloudShadow, cloudBright, clamp(lightDiff + silverLining, 0.0, 1.0));
                cloudCol += vec3(0.78, 0.88, 1.0) * uLightningFlash * (0.35 + 0.65 * c2);
                sky = mix(sky, cloudCol, density);
            }

            if (uIsNight > 0.5 && uOvercast < 0.45 && d.y > 0.08) {
                vec2 starUv = floor(d.xz / (d.y + 0.25) * 160.0);
                float sVal = hash21(starUv);
                float star = step(0.994, sVal) * smoothstep(0.08, 0.35, d.y) * (1.0 - uOvercast * 2.0);
                sky += vec3(0.85, 0.92, 1.0) * star * 0.85;
            }

            sky += vec3(0.65, 0.78, 1.0) * uLightningFlash * 0.42;
            fragColor = vec4(acesFilm(sky * 1.06), 1.0);
        }
    """

    // 4. Fullscreen Textured Lobby Backdrop Shader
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
        out vec4 fragColor;
        void main() {
            vec3 img = texture(uBgTex, vUv).rgb;
            vec2 c = vUv - vec2(0.5, 0.48);
            float vig = smoothstep(0.88, 0.22, length(c * vec2(1.18, 1.0)));
            float bottomDark = smoothstep(0.0, 0.34, 1.0 - vUv.y);
            vec3 col = img * (0.48 + 0.52 * vig) * (0.42 + 0.58 * bottomDark);
            fragColor = vec4(col, 1.0);
        }
    """

    // 5. Realistic Reflective Ocean Water, Storm Wall, Soft Ground Contact Shadows & FX Shader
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

        vec3 acesFilm(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        void main() {
            vec4 col = uColor;
            if (uMode == 1) {
                float pulse = 0.5 + 0.5 * sin(vWorldPos.y * 0.18 - uTime * 3.8 + sin(vWorldPos.x * 0.04 + vWorldPos.z * 0.04) * 2.0);
                float grid = smoothstep(0.92, 1.0, abs(sin(vWorldPos.x * 0.35 + vWorldPos.z * 0.35))) * 0.18;
                float edge = smoothstep(0.0, 12.0, vWorldPos.y + 8.0);
                col.rgb = mix(vec3(0.06, 0.42, 0.88), vec3(0.28, 0.82, 1.0), pulse * 0.60 + grid);
                col.a = (0.22 + pulse * 0.16 + grid) * (1.0 - smoothstep(140.0, 240.0, vWorldPos.y)) * (0.4 + 0.6 * edge);
            } else if (uMode == 2) {
                vec2 wp = vWorldPos.xz;
                float w1 = sin(wp.x * 0.15 + uTime * 1.35 + wp.y * 0.09);
                float w2 = cos(wp.y * 0.22 - uTime * 1.15 + wp.x * 0.12);
                float w3 = wNoise(wp * 0.36 + vec2(uTime * 0.45, -uTime * 0.30));
                float w4 = wNoise(wp * 1.18 - vec2(uTime * 0.68, uTime * 0.50));
                float w5 = wNoise(wp * 2.85 + vec2(-uTime * 0.85, uTime * 0.62));

                vec3 wn = normalize(vec3(
                    (w1 * 0.09 + (w3 - 0.5) * 0.14 + (w4 - 0.5) * 0.09 + (w5 - 0.5) * 0.05),
                    1.0,
                    (w2 * 0.09 + (w4 - 0.5) * 0.14 - (w3 - 0.5) * 0.09 + (w5 - 0.5) * 0.05)
                ));
                vec3 viewDir = normalize(uCamPos - vWorldPos);
                vec3 sun = normalize(uSunDir);
                vec3 refl = reflect(-viewDir, wn);

                float fres = 0.04 + 0.96 * pow(1.0 - max(dot(wn, viewDir), 0.0), 4.4);
                vec3 skyRefl = mix(uSkyHorizon, uSkyTop, clamp(refl.y * 0.78 + 0.14, 0.0, 1.0));

                vec3 deepCol = vec3(0.020, 0.10, 0.18);
                vec3 shallowCol = vec3(0.045, 0.26, 0.33);
                float waveCrest = clamp(0.42 + 0.35 * w3 + 0.18 * (w1 * w2), 0.0, 1.0);
                vec3 waterBody = mix(deepCol, shallowCol, waveCrest);

                // Subsurface turquoise sunlight scatter through wave crests
                float crestSss = pow(max(dot(viewDir, -sun), 0.0), 3.0) * smoothstep(0.45, 0.92, waveCrest);
                waterBody += vec3(0.03, 0.22, 0.24) * crestSss * 0.65;

                vec3 halfV = normalize(sun + viewDir);
                float glitter = pow(max(dot(wn, halfV), 0.0), 220.0) * 2.15;
                float broadSpec = pow(max(dot(wn, halfV), 0.0), 30.0) * 0.30;
                float foam = smoothstep(0.75, 0.93, w3 * 0.45 + w4 * 0.35 + w5 * 0.20) * 0.28;

                vec3 waterRgb = mix(waterBody, skyRefl, clamp(fres * 0.86, 0.0, 0.90))
                              + uSunColor * (glitter + broadSpec)
                              + vec3(0.88, 0.94, 0.98) * foam;

                float dist = length(vWorldPos - uCamPos);
                float fog = clamp((dist - uFogMaxDist * 0.24) / (uFogMaxDist * 0.76), 0.0, 1.0);
                waterRgb = mix(waterRgb, uFogColor, fog * fog);
                col.rgb = acesFilm(waterRgb * 1.08);
                col.a = clamp(0.82 + fres * 0.16, 0.82, 0.97);
            } else if (uMode == 3) {
                vec2 p = vLocalPos.xz * 2.0;
                float r2 = dot(p, p);
                float soft = exp(-r2 * 2.8) * smoothstep(1.0, 0.18, sqrt(r2));
                col.rgb = uColor.rgb;
                col.a = uColor.a * soft;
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
