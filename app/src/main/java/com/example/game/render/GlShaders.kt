package com.example.game.render

import android.opengl.GLES30

// ============================================================================
// SECTION: REALISTIC PBR-INSPIRED WORLD, SKY, WATER & CHARACTER SHADERS (GL ES 3.0)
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
}

object GlShaders {

    // 1. Standard Lit PBR-Inspired World & Textured Character Shader
    // Note: aUv uses location = 6 so it never collides with INSTANCED_VERT locations 3, 4, 5!
    const val LIT_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        layout(location = 6) in vec2 aUv;

        uniform mat4 uMVP;
        uniform mat4 uModel;
        uniform vec3 uColorOverride;
        uniform float uUseOverride;

        out vec3 vWorldPos;
        out vec3 vLocalPos;
        out vec3 vNormal;
        out vec3 vColor;
        out vec2 vUv;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vLocalPos = aPos;
            vNormal = normalize(mat3(uModel) * aNormal);
            vColor = mix(aColor, uColorOverride, uUseOverride);
            vUv = aUv;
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

        // Screen-space micro-bump normal perturbation from scalar height field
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

        // ACES Filmic Tone Mapping for natural daylight highlights & realistic contrast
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

            vec3 albedo = vColor;
            if (uUseTex > 0.5) {
                vec3 texSample = texture(uAlbedoTex, vUv).rgb;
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

            vec2 triUv = (abs(n.y) > 0.65) ? vWorldPos.xz :
                         (abs(n.x) > abs(n.z) ? vWorldPos.zy : vWorldPos.xy);

            if (uMaterialId == 1) {
                // MAT_CLOTH: Woven tactical cotton / ripstop fabric micro-grain
                float weave = sin(vUv.x * 240.0) * sin(vUv.y * 240.0) * 0.025;
                albedo *= (0.98 + weave);
                specPower = 14.0;
                specStrength = 0.08;
                wrapDiffuse = 0.14;
            } else if (uMaterialId == 2) {
                // MAT_SKIN: Warm subsurface-wrapped realistic skin shading
                specPower = 28.0;
                specStrength = 0.18;
                wrapDiffuse = 0.34;
            } else if (uMaterialId == 3) {
                // MAT_GUNMETAL: Brushed dark steel for Altyn helmet, M416 rifle & buckles
                float brush = fbm2(vec2(vUv.x * 48.0, vUv.y * 14.0));
                albedo *= (0.92 + brush * 0.14);
                bumpH = brush;
                bumpStrength = 0.08;
                specPower = 72.0;
                specStrength = 0.76;
                envReflect = 0.18;
            } else if (uMaterialId == 4) {
                // MAT_VISOR_GLASS: Glossy reflective dark Spetsnaz visor & tinted car glass
                float fres = pow(1.0 - max(dot(n, viewDir), 0.0), 2.5);
                vec3 skyRefl = mix(vec3(0.22, 0.33, 0.46), uSunColor * 1.28, clamp(n.y * 0.5 + 0.5, 0.0, 1.0));
                albedo = mix(albedo, skyRefl, 0.36 + fres * 0.54);
                specPower = 160.0;
                specStrength = 1.45;
                envReflect = 0.45;
            } else if (uMaterialId == 5) {
                // MAT_CAST_IRON: Pebbled dark cast iron for the iconic PUBG frying pan
                float pebble = valueNoise(vLocalPos.xz * 52.0 + vLocalPos.xy * 40.0);
                albedo *= (0.90 + pebble * 0.16);
                bumpH = pebble;
                bumpStrength = 0.12;
                specPower = 52.0;
                specStrength = 0.65;
            } else if (uMaterialId == 6) {
                // MAT_GLASS_TOWER: Photorealistic GTA downtown skyscraper curtain wall with mullions, blinds & sky reflection
                if (abs(n.y) < 0.5) {
                    vec2 cell = vec2(triUv.x / 2.5, triUv.y / 3.5);
                    vec2 f = fract(cell);
                    vec2 id = floor(cell);
                    float isGlass = step(0.11, f.x) * step(f.x, 0.89) * step(0.17, f.y) * step(f.y, 0.86);
                    float winRnd = hash21(id);
                    float blinds = smoothstep(0.35, 0.72, f.y) * step(0.45, hash21(id + 7.3));
                    float litWin = step(0.70, winRnd);
                    // Sky reflection gradient across pane
                    vec3 reflSky = mix(uFogColor * 0.65, vec3(0.26, 0.44, 0.68), clamp(f.y * 0.7 + 0.2, 0.0, 1.0));
                    vec3 darkInterior = mix(vec3(0.06, 0.10, 0.15), reflSky, 0.46);
                    vec3 warmOffice = vec3(0.86, 0.74, 0.52) * (0.45 + 0.55 * f.y);
                    vec3 glassCol = mix(darkInterior, warmOffice, litWin * 0.55);
                    glassCol = mix(glassCol, vec3(0.32, 0.34, 0.36), blinds * 0.35);
                    float mullion = 1.0 - isGlass;
                    float spandrel = step(f.y, 0.17);
                    vec3 frameCol = mix(albedo * 0.68, albedo * 0.52, spandrel);
                    albedo = mix(glassCol, frameCol, mullion);
                    bumpH = mullion * 0.85;
                    bumpStrength = 0.18;
                    specPower = mix(128.0, 18.0, mullion);
                    specStrength = mix(1.05, 0.12, mullion);
                    envReflect = mix(0.42, 0.04, mullion);
                    emissiveBoost = isGlass * litWin * 0.22;
                } else {
                    float roofTar = fbm2(triUv * 0.65);
                    albedo *= (0.76 + roofTar * 0.26);
                    bumpH = roofTar;
                    bumpStrength = 0.14;
                }
            } else if (uMaterialId == 7) {
                // MAT_BRICK_WALL: Deep-mortared running-bond weathered masonry with vertical rain grime
                if (abs(n.y) < 0.6) {
                    vec2 bUv = vec2(triUv.x * 1.45, triUv.y * 3.1);
                    float row = floor(bUv.y);
                    bUv.x += mod(row, 2.0) * 0.5;
                    vec2 f = fract(bUv);
                    vec2 id = floor(bUv);
                    float mx = smoothstep(0.04, 0.09, f.x) * smoothstep(0.04, 0.09, 1.0 - f.x);
                    float my = smoothstep(0.06, 0.13, f.y) * smoothstep(0.06, 0.13, 1.0 - f.y);
                    float mortar = mx * my;
                    float tone = 0.76 + hash21(id) * 0.38;
                    float grit = valueNoise(triUv * 8.0) * 0.12;
                    float rainStreak = fbm2(vec2(triUv.x * 0.5, triUv.y * 0.08));
                    vec3 brickCol = albedo * (tone + grit - 0.06) * (0.86 + rainStreak * 0.22);
                    vec3 mortarCol = vec3(0.42, 0.40, 0.36);
                    albedo = mix(mortarCol, brickCol, mortar);
                    bumpH = mortar * 0.75 + grit;
                    bumpStrength = 0.22;
                    specPower = 14.0;
                    specStrength = 0.09;
                } else {
                    float grit = fbm2(triUv * 1.4);
                    albedo *= (0.82 + grit * 0.22);
                    bumpH = grit;
                    bumpStrength = 0.12;
                }
            } else if (uMaterialId == 8) {
                // MAT_CONCRETE: Architectural poured concrete with form-tie seams, weathering & damp streaks
                vec2 pUv = triUv * 0.32;
                vec2 pf = fract(pUv);
                float seam = smoothstep(0.015, 0.035, pf.x) * smoothstep(0.015, 0.035, pf.y);
                float fineGrit = fbm2(triUv * 2.8);
                float weathering = fbm2(vec2(triUv.x * 0.35, triUv.y * 0.12));
                albedo = albedo * (0.80 + fineGrit * 0.24) * (0.88 + weathering * 0.20) * mix(0.72, 1.0, seam);
                bumpH = fineGrit * 0.65 + seam * 0.35;
                bumpStrength = 0.18;
                specPower = 16.0;
                specStrength = 0.10;
            } else if (uMaterialId == 9) {
                // MAT_ASPHALT: Realistic grainy highway tarmac with coarse aggregate, micro-cracks & tire sheen
                float agg = fbm2(vWorldPos.xz * 3.8);
                float coarse = valueNoise(vWorldPos.xz * 14.0);
                float oilPatch = fbm2(vWorldPos.xz * 0.14);
                float crackNoise = abs(fbm2(vWorldPos.xz * 0.55) - 0.5);
                float crack = smoothstep(0.012, 0.038, crackNoise);
                albedo *= (0.84 + agg * 0.22 + (coarse - 0.5) * 0.10) * mix(0.62, 1.0, crack);
                bumpH = agg * 0.6 + coarse * 0.4;
                bumpStrength = 0.20;
                specPower = mix(22.0, 52.0, smoothstep(0.45, 0.72, oilPatch));
                specStrength = mix(0.14, 0.34, smoothstep(0.45, 0.72, oilPatch));
            } else if (uMaterialId == 10) {
                // MAT_WOOD_CRATE: Realistic military slatted pine crates with wood grain & iron corner bands
                vec2 wUv = triUv * 2.2;
                float plankSeam = smoothstep(0.03, 0.08, abs(fract(wUv.y) - 0.5));
                float grain = fbm2(vec2(wUv.x * 1.6, wUv.y * 14.0));
                albedo *= (0.82 + grain * 0.28) * mix(0.62, 1.0, plankSeam);
                bumpH = grain * 0.5 + plankSeam * 0.5;
                bumpStrength = 0.18;
                specPower = 18.0;
                specStrength = 0.12;
            } else if (uMaterialId == 11) {
                // MAT_CAR_PAINT: Realistic automotive metallic clear-coat with sky reflection & Fresnel
                float fres = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0);
                vec3 skyRefl = mix(uFogColor * 0.7, vec3(0.55, 0.70, 0.88), clamp(n.y * 0.5 + 0.5, 0.0, 1.0));
                albedo = mix(albedo, skyRefl, 0.14 + fres * 0.38);
                specPower = 96.0;
                specStrength = 0.95;
                envReflect = 0.35;
            } else if (uMaterialId == 12) {
                // MAT_TERRAIN: High-detail multi-octave natural grass, earth soil, cliff granite & wet coastal sand
                float macro = fbm2(vWorldPos.xz * 0.045);
                float mid = fbm2(vWorldPos.xz * 0.32);
                float micro = valueNoise(vWorldPos.xz * 2.4);
                float blades = valueNoise(vWorldPos.xz * 9.5);

                // Organic grass/dirt mottling so fields look like real countryside
                vec3 dryEarth = vec3(0.36, 0.30, 0.21);
                vec3 lushPatch = albedo * vec3(0.92, 1.08, 0.88);
                vec3 terrainCol = mix(albedo, lushPatch, smoothstep(0.35, 0.72, macro));
                terrainCol = mix(terrainCol, dryEarth, smoothstep(0.62, 0.86, mid) * 0.32);
                terrainCol *= (0.86 + mid * 0.20 + (blades - 0.5) * 0.10);

                // Steep cliff layered granite rock
                float rockBand = smoothstep(0.86, 0.58, n.y);
                float strata = fbm2(vec2(vWorldPos.x * 0.16 + vWorldPos.z * 0.16, vWorldPos.y * 0.72));
                vec3 cliffCol = vec3(0.38, 0.36, 0.34) * (0.76 + strata * 0.42);
                terrainCol = mix(terrainCol, cliffCol, rockBand * 0.82);

                // Damp dark sand right along the shoreline
                float wetShore = 1.0 - smoothstep(0.05, 1.35, vWorldPos.y);
                terrainCol *= mix(1.0, 0.62, wetShore);

                albedo = terrainCol;
                bumpH = mid * 0.55 + micro * 0.30 + blades * 0.15;
                bumpStrength = mix(0.24, 0.08, clamp(camDist / 160.0, 0.0, 1.0));
                specPower = mix(14.0, 46.0, wetShore);
                specStrength = mix(0.06, 0.32, wetShore);
            } else if (uMaterialId == 13) {
                // MAT_STUDIO_FLOOR: Realistic PUBG tarmac helipad pedestal + soft boot contact shadow!
                float r = length(vWorldPos.xz);
                float grit = fbm2(vWorldPos.xz * 8.0);
                float ring1 = smoothstep(0.032, 0.0, abs(r - 0.88));
                float ring2 = smoothstep(0.024, 0.0, abs(r - 1.24));
                float tick = smoothstep(0.95, 1.0, abs(cos(atan(vWorldPos.z, vWorldPos.x) * 18.0))) * step(0.88, r) * step(r, 1.24);
                float shadowBoot = 1.0 - 0.64 * exp(-dot(vWorldPos.xz * vec2(1.45, 1.8), vWorldPos.xz * vec2(1.45, 1.8)) * 2.4);
                albedo = (albedo * (0.86 + grit * 0.22) + vec3(0.85, 0.62, 0.22) * (ring1 * 0.38 + tick * 0.14) + vec3(0.28, 0.34, 0.40) * ring2 * 0.24) * shadowBoot;
                bumpH = grit;
                bumpStrength = 0.14;
                specPower = 48.0;
                specStrength = 0.42;
            } else if (uMaterialId == 14) {
                // MAT_BARK: Deep vertical furrowed tree bark with lichen/moss shading
                float furrow = fbm2(vec2(atan(vLocalPos.z, vLocalPos.x) * 6.5, vWorldPos.y * 1.4));
                float grain = valueNoise(vec2(vWorldPos.x * 8.0 + vWorldPos.z * 8.0, vWorldPos.y * 4.5));
                albedo *= (0.68 + furrow * 0.48 + grain * 0.10);
                bumpH = furrow * 0.75 + grain * 0.25;
                bumpStrength = 0.32;
                specPower = 10.0;
                specStrength = 0.05;
            } else if (uMaterialId == 15) {
                // MAT_FOLIAGE: Natural leaf/pine needle clusters with backlit sun translucency & crown AO
                float leaves = fbm2(vWorldPos.xz * 2.4 + vec2(vWorldPos.y * 1.7, -vWorldPos.y * 1.2));
                float microLeaf = valueNoise(vWorldPos.xz * 8.5 + vWorldPos.y * 6.0);
                float crownShade = clamp(vLocalPos.y * 0.45 + 0.78, 0.52, 1.15);
                albedo *= (0.76 + leaves * 0.38 + (microLeaf - 0.5) * 0.14) * crownShade;
                bumpH = leaves * 0.65 + microLeaf * 0.35;
                bumpStrength = 0.26;
                wrapDiffuse = 0.32;
                sssStrength = 0.34;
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
                // MAT_METAL_BARREL: Industrial painted steel drum with rust patina & wear
                float rust = smoothstep(0.55, 0.78, fbm2(triUv * 3.2));
                vec3 rustCol = vec3(0.42, 0.20, 0.10);
                albedo = mix(albedo, rustCol, rust * 0.45);
                bumpH = rust * 0.6;
                bumpStrength = 0.14;
                specPower = mix(64.0, 16.0, rust);
                specStrength = mix(0.68, 0.12, rust);
            }

            if (bumpStrength > 0.001) {
                n = perturbNormal(n, vWorldPos, bumpH, bumpStrength);
            }

            vec3 halfVec = normalize(sun + viewDir);

            // Physical Hemisphere Ambient (atmospheric sky dome + earthy warm ground bounce)
            float hemi = n.y * 0.5 + 0.5;
            vec3 skyAmb = mix(vec3(0.58, 0.72, 0.90), uFogColor * 1.12, 0.45);
            vec3 gndAmb = vec3(0.32, 0.28, 0.22);
            vec3 ambientLight = mix(gndAmb, skyAmb, hemi) * uAmbient * microAo;

            // Key Sun Light + Soft Sky Bounce Fill from Opposite Side
            float ndotlRaw = dot(n, sun);
            float ndotl = max((ndotlRaw + wrapDiffuse) / (1.0 + wrapDiffuse), 0.0);
            float fillDot = max(dot(n, normalize(vec3(-sun.x, 0.42, -sun.z))), 0.0);
            float shadowSoft = mix(1.0, 0.50 + 0.50 * smoothstep(0.0, 0.34, ndotl), uShadowsEnabled);

            // Foliage Backlit Subsurface Scattering
            vec3 sss = vec3(0.0);
            if (sssStrength > 0.001) {
                float backLight = pow(max(dot(viewDir, -sun), 0.0), 3.0) * 0.65 + 0.25 * max(0.0, 1.0 - abs(ndotlRaw));
                sss = albedo * uSunColor * backLight * sssStrength;
            }

            // Blinn-Phong + Fresnel Microfacet Specular
            float ndoth = max(dot(n, halfVec), 0.0);
            float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 3.2);
            float spec = pow(ndoth, specPower) * specStrength * step(0.0, ndotlRaw + 0.15);

            // Subtle Sky Environment Reflection on Metallic/Glass/Paint surfaces
            vec3 envCol = vec3(0.0);
            if (envReflect > 0.001) {
                vec3 reflDir = reflect(-viewDir, n);
                vec3 skyReflSample = mix(uFogColor * 0.75, vec3(0.34, 0.58, 0.88), clamp(reflDir.y * 0.6 + 0.4, 0.0, 1.0));
                envCol = skyReflSample * (0.25 + 0.75 * fresnel) * envReflect;
            }

            vec3 rim = uRimColor * fresnel * uRimStrength;

            vec3 lit = albedo * (ambientLight + ndotl * shadowSoft * uSunColor * 1.18 + fillDot * vec3(0.18, 0.22, 0.28))
                     + uSunColor * spec
                     + sss
                     + envCol
                     + rim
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

            // Realistic Atmospheric Aerial Perspective (distance haze + subtle sun in-scattering)
            if (uFogMaxDist > 1.0) {
                float fogLin = clamp((camDist - uFogMaxDist * 0.24) / (uFogMaxDist * 0.76), 0.0, 1.0);
                float fogFactor = fogLin * fogLin * (3.0 - 2.0 * fogLin);
                float sunScatter = pow(max(dot(normalize(vWorldPos - uCamPos), sun), 0.0), 5.0);
                vec3 aerialFog = mix(uFogColor, uSunColor * 0.92 + uFogColor * 0.15, sunScatter * 0.34);
                lit = mix(lit, aerialFog, fogFactor);
            }

            // Filmic ACES Tone Mapping
            lit = acesFilm(lit * 1.08);
            fragColor = vec4(lit, 1.0);
        }
    """

    // 2. Instanced Lit Shader for Multi-Tier Trees, Trunks & Craggy Rocks (glDrawElementsInstanced)
    const val INSTANCED_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 3) in vec4 aInstPosRot;
        layout(location = 4) in vec3 aInstScale;
        layout(location = 5) in vec3 aInstColor;

        uniform mat4 uViewProj;

        out vec3 vWorldPos;
        out vec3 vLocalPos;
        out vec3 vNormal;
        out vec3 vColor;
        out vec2 vUv;

        void main() {
            float c = cos(aInstPosRot.w);
            float s = sin(aInstPosRot.w);
            vec3 scaled = aPos * aInstScale;
            vec3 rotated = vec3(scaled.x * c - scaled.z * s, scaled.y, scaled.x * s + scaled.z * c);
            vec3 wp = rotated + aInstPosRot.xyz;
            vec3 rn = vec3(aNormal.x * c - aNormal.z * s, aNormal.y, aNormal.x * s + aNormal.z * c);
            vWorldPos = wp;
            vLocalPos = aPos;
            vNormal = normalize(rn);
            vColor = aInstColor;
            vUv = vec2(0.5, 0.5);
            gl_Position = uViewProj * vec4(wp, 1.0);
        }
    """

    // 3. Photorealistic Atmospheric Sky Dome with Volumetric-Style Drifting Clouds & Solar Halo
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

            // Rayleigh-inspired zenith-to-horizon atmospheric gradient
            vec3 sky = mix(uSkyHorizon, uSkyTop, pow(h, 0.52));
            // Subtle horizon haze band
            float horizGlow = exp(-abs(d.y) * 9.5);
            sky = mix(sky, uSkyHorizon * 1.12, horizGlow * 0.42);

            // Mie Forward Sun Scattering + Crisp Solar Disc
            float sunDot = max(dot(d, sun), 0.0);
            sky += uSunColor * pow(sunDot, 5.0) * 0.22;
            sky += uSunColor * pow(sunDot, 42.0) * 0.55;
            float sunDisc = smoothstep(0.9986, 0.9995, sunDot);
            sky += uSunColor * sunDisc * 3.2;

            // Volumetric-style layered drifting cumulus cloud deck
            if (d.y > 0.025) {
                vec2 cloudUv = d.xz / (d.y + 0.18) * 1.45 + vec2(uTime * 0.0085, uTime * 0.0042);
                float c1 = cloudFbm(cloudUv);
                float c2 = cloudFbm(cloudUv * 2.15 + vec2(-uTime * 0.004, 11.3));
                float density = smoothstep(0.46, 0.78, c1 * 0.76 + c2 * 0.24);
                // Distance horizon fade for smooth cloud horizon blending
                float horizonFade = smoothstep(0.025, 0.24, d.y);
                density *= horizonFade * 0.88;

                // Lit top/edge vs shadowed base using offset sample toward sun
                vec2 sunOffset = normalize(sun.xz + vec2(0.0001)) * 0.14;
                float cLit = cloudFbm(cloudUv + sunOffset);
                float lightDiff = clamp((c1 - cLit) * 2.4 + 0.55, 0.0, 1.0);
                float silverLining = pow(sunDot, 8.0) * 0.48;

                vec3 cloudBright = mix(vec3(0.96, 0.97, 1.0), uSunColor * 1.15, 0.45) * mix(1.0, 0.28, uIsNight);
                vec3 cloudShadow = mix(uSkyTop * 0.72 + vec3(0.18, 0.21, 0.26), uSkyHorizon * 0.65, 0.45) * mix(1.0, 0.35, uIsNight);
                vec3 cloudCol = mix(cloudShadow, cloudBright, clamp(lightDiff + silverLining, 0.0, 1.0));
                sky = mix(sky, cloudCol, density);
            }

            // Crisp pinpoint stars on clear tactical night sky
            if (uIsNight > 0.5 && d.y > 0.08) {
                vec2 starUv = floor(d.xz / (d.y + 0.25) * 160.0);
                float sVal = hash21(starUv);
                float star = step(0.994, sVal) * smoothstep(0.08, 0.35, d.y);
                sky += vec3(0.85, 0.92, 1.0) * star * 0.85;
            }

            fragColor = vec4(acesFilm(sky * 1.06), 1.0);
        }
    """

    // 4. Fullscreen Textured Lobby Backdrop Shader (with subtle cinema vignette & bottom ground fade)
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

    // 5. Realistic Animated Ocean Water, Storm Wall, Soft Ground Contact Shadows & FX Shader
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
                // Realistic Electric Blue Zone Storm Curtain
                float pulse = 0.5 + 0.5 * sin(vWorldPos.y * 0.18 - uTime * 3.8 + sin(vWorldPos.x * 0.04 + vWorldPos.z * 0.04) * 2.0);
                float grid = smoothstep(0.92, 1.0, abs(sin(vWorldPos.x * 0.35 + vWorldPos.z * 0.35))) * 0.18;
                float edge = smoothstep(0.0, 12.0, vWorldPos.y + 8.0);
                col.rgb = mix(vec3(0.10, 0.36, 0.88), vec3(0.38, 0.72, 1.0), pulse * 0.60 + grid);
                col.a = (0.22 + pulse * 0.16 + grid) * (1.0 - smoothstep(140.0, 240.0, vWorldPos.y)) * (0.4 + 0.6 * edge);
            } else if (uMode == 2) {
                // Realistic Reflective Ocean & Lake Water with Multi-Wave Normals, Sky Fresnel & Sun Glitter
                vec2 wp = vWorldPos.xz;
                float w1 = sin(wp.x * 0.16 + uTime * 1.35 + wp.y * 0.08);
                float w2 = cos(wp.y * 0.21 - uTime * 1.10 + wp.x * 0.11);
                float w3 = wNoise(wp * 0.38 + vec2(uTime * 0.45, -uTime * 0.32));
                float w4 = wNoise(wp * 1.15 - vec2(uTime * 0.65, uTime * 0.52));

                vec3 wn = normalize(vec3(
                    (w1 * 0.09 + (w3 - 0.5) * 0.14 + (w4 - 0.5) * 0.08),
                    1.0,
                    (w2 * 0.09 + (w4 - 0.5) * 0.14 - (w3 - 0.5) * 0.08)
                ));
                vec3 viewDir = normalize(uCamPos - vWorldPos);
                vec3 sun = normalize(uSunDir);
                vec3 refl = reflect(-viewDir, wn);

                // Fresnel reflection (Schlick)
                float fres = 0.04 + 0.96 * pow(1.0 - max(dot(wn, viewDir), 0.0), 4.2);
                vec3 skyRefl = mix(uSkyHorizon, uSkyTop, clamp(refl.y * 0.75 + 0.15, 0.0, 1.0));

                // Deep coastal ocean absorption + turquoise shallow tint
                vec3 deepCol = vec3(0.025, 0.11, 0.19);
                vec3 shallowCol = vec3(0.05, 0.24, 0.31);
                vec3 waterBody = mix(deepCol, shallowCol, clamp(0.35 + 0.35 * w3, 0.0, 1.0));

                // Crisp sparkling sunlight reflection on wave crests
                vec3 halfV = normalize(sun + viewDir);
                float glitter = pow(max(dot(wn, halfV), 0.0), 190.0) * 1.85;
                float broadSpec = pow(max(dot(wn, halfV), 0.0), 28.0) * 0.28;

                // Subtle whitecap foam flecks on high ripples
                float foam = smoothstep(0.76, 0.94, w3 * 0.55 + w4 * 0.45) * 0.24;

                vec3 waterRgb = mix(waterBody, skyRefl, clamp(fres * 0.85, 0.0, 0.88))
                              + uSunColor * (glitter + broadSpec)
                              + vec3(0.86, 0.92, 0.96) * foam;

                float dist = length(vWorldPos - uCamPos);
                float fog = clamp((dist - uFogMaxDist * 0.26) / (uFogMaxDist * 0.74), 0.0, 1.0);
                waterRgb = mix(waterRgb, uFogColor, fog * fog);
                col.rgb = acesFilm(waterRgb * 1.08);
                col.a = clamp(0.80 + fres * 0.18, 0.80, 0.96);
            } else if (uMode == 3) {
                // Soft Grounded Contact Shadow Decal (Ambient Occlusion beneath Soldiers, Vehicles & Props)
                vec2 p = vLocalPos.xz * 2.0; // [-1..1]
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
