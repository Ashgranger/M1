package com.example.game.render

import android.opengl.GLES30

// ============================================================================
// SECTION: PBR-INSPIRED MATERIAL & TEXTURED CHARACTER SHADERS (OpenGL ES 3.0)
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

        void main() {
            vec3 n = normalize(vNormal);
            vec3 sun = normalize(uSunDir);
            vec3 viewDir = normalize(uCamPos - vWorldPos);
            vec3 halfVec = normalize(sun + viewDir);

            vec3 albedo = vColor;
            if (uUseTex > 0.5) {
                vec3 texSample = texture(uAlbedoTex, vUv).rgb;
                albedo *= texSample;
            }

            float specPower = 18.0;
            float specStrength = 0.14;
            float wrapDiffuse = 0.0;
            float emissiveBoost = 0.0;

            vec2 triUv = (abs(n.y) > 0.65) ? vWorldPos.xz :
                         (abs(n.x) > abs(n.z) ? vWorldPos.zy : vWorldPos.xy);

            if (uMaterialId == 1) {
                // MAT_CLOTH: Woven tactical cotton / cargo fabric micro-grain
                float weave = sin(vUv.x * 220.0) * sin(vUv.y * 220.0) * 0.025;
                albedo *= (0.98 + weave);
                specPower = 12.0;
                specStrength = 0.09;
                wrapDiffuse = 0.14;
            } else if (uMaterialId == 2) {
                // MAT_SKIN: Warm subsurface-wrapped realistic skin shading
                specPower = 26.0;
                specStrength = 0.18;
                wrapDiffuse = 0.34;
            } else if (uMaterialId == 3) {
                // MAT_GUNMETAL: Brushed dark steel for Altyn helmet, M416 rifle & buckles
                float brush = (valueNoise(vec2(vUv.x * 60.0, vUv.y * 18.0)) - 0.5) * 0.08;
                albedo *= (0.97 + brush);
                specPower = 68.0;
                specStrength = 0.72;
            } else if (uMaterialId == 4) {
                // MAT_VISOR_GLASS: Glossy reflective dark Spetsnaz visor & tinted glass
                float fres = pow(1.0 - max(dot(n, viewDir), 0.0), 2.6);
                vec3 skyRefl = mix(vec3(0.24, 0.34, 0.46), uSunColor * 1.25, clamp(n.y * 0.5 + 0.5, 0.0, 1.0));
                albedo = mix(albedo, skyRefl, 0.36 + fres * 0.52);
                specPower = 140.0;
                specStrength = 1.35;
            } else if (uMaterialId == 5) {
                // MAT_CAST_IRON: Pebbled dark cast iron for the iconic PUBG frying pan
                float pebble = (valueNoise(vLocalPos.xz * 48.0 + vLocalPos.xy * 36.0) - 0.5) * 0.12;
                albedo *= (0.95 + pebble);
                specPower = 48.0;
                specStrength = 0.62;
            } else if (uMaterialId == 6) {
                // MAT_GLASS_TOWER: GTA/PUBG downtown skyscraper glass window grid
                if (abs(n.y) < 0.5) {
                    vec2 cell = vec2(triUv.x / 2.6, triUv.y / 3.4);
                    vec2 f = fract(cell);
                    vec2 id = floor(cell);
                    float isGlass = step(0.13, f.x) * step(f.x, 0.87) * step(0.18, f.y) * step(f.y, 0.84);
                    float winRnd = hash21(id);
                    float litWin = step(0.68, winRnd);
                    vec3 darkGlass = mix(vec3(0.10, 0.17, 0.24), vec3(0.24, 0.36, 0.48), f.y);
                    vec3 warmOffice = vec3(0.76, 0.66, 0.46) * (0.55 + 0.45 * f.y);
                    vec3 glassCol = mix(darkGlass, warmOffice, litWin * 0.58);
                    float mullion = 1.0 - isGlass;
                    albedo = mix(glassCol, albedo * 0.78, mullion);
                    specPower = mix(88.0, 14.0, mullion);
                    specStrength = mix(0.85, 0.10, mullion);
                    emissiveBoost = isGlass * litWin * 0.18;
                } else {
                    float grit = (valueNoise(triUv * 1.4) - 0.5) * 0.12;
                    albedo *= (0.86 + grit);
                }
            } else if (uMaterialId == 7) {
                // MAT_BRICK_WALL: Running-bond weathered brick courses & mortar lines
                if (abs(n.y) < 0.6) {
                    vec2 bUv = vec2(triUv.x * 1.35, triUv.y * 2.8);
                    float row = floor(bUv.y);
                    bUv.x += mod(row, 2.0) * 0.5;
                    vec2 f = fract(bUv);
                    vec2 id = floor(bUv);
                    float mortar = step(0.07, f.x) * step(f.x, 0.94) * step(0.10, f.y) * step(f.y, 0.90);
                    float tone = 0.84 + hash21(id) * 0.30;
                    vec3 brickCol = albedo * tone;
                    vec3 mortarCol = vec3(0.46, 0.44, 0.40);
                    albedo = mix(mortarCol, brickCol, mortar);
                    specPower = 12.0;
                    specStrength = 0.08;
                } else {
                    float grit = (valueNoise(triUv * 1.2) - 0.5) * 0.10;
                    albedo *= (0.90 + grit);
                }
            } else if (uMaterialId == 8) {
                // MAT_CONCRETE: Poured concrete panels, expansion seams & weathering grain
                vec2 pUv = triUv * 0.35;
                vec2 pf = fract(pUv);
                float seam = step(0.025, pf.x) * step(0.025, pf.y);
                float grit = (valueNoise(triUv * 2.2) - 0.5) * 0.13;
                float grime = (valueNoise(triUv * 0.25) - 0.5) * 0.10;
                albedo = albedo * (0.94 + grit + grime) * mix(0.76, 1.0, seam);
                specPower = 14.0;
                specStrength = 0.10;
            } else if (uMaterialId == 9) {
                // MAT_ASPHALT: Grainy city highway asphalt
                float agg = (valueNoise(vWorldPos.xz * 4.5) - 0.5) * 0.14;
                float patchNoise = (valueNoise(vWorldPos.xz * 0.18) - 0.5) * 0.09;
                albedo *= (0.95 + agg + patchNoise);
                specPower = 24.0;
                specStrength = 0.18;
            } else if (uMaterialId == 10) {
                // MAT_WOOD_CRATE: Slatted timber planks & wood grain
                vec2 wUv = triUv * 2.4;
                float plankSeam = smoothstep(0.04, 0.09, abs(fract(wUv.y) - 0.5));
                float grain = (valueNoise(vec2(wUv.x * 1.4, wUv.y * 12.0)) - 0.5) * 0.16;
                albedo *= (0.92 + grain) * mix(0.68, 1.0, plankSeam);
                specPower = 14.0;
                specStrength = 0.12;
            } else if (uMaterialId == 11) {
                // MAT_CAR_PAINT: Metallic clear-coat vehicle paint
                specPower = 72.0;
                specStrength = 0.85;
            } else if (uMaterialId == 12) {
                // MAT_TERRAIN: Natural grass/dirt/rock micro-detail
                float micro = (valueNoise(vWorldPos.xz * 0.95) - 0.5) * 0.14;
                float macro = (valueNoise(vWorldPos.xz * 0.09) - 0.5) * 0.12;
                float rockBand = smoothstep(0.84, 0.62, n.y);
                albedo = mix(albedo * (0.98 + micro + macro), vec3(0.42, 0.40, 0.37) * (0.92 + micro), rockBand * 0.55);
                specPower = 12.0;
                specStrength = 0.06;
            } else if (uMaterialId == 13) {
                // MAT_STUDIO_FLOOR: Realistic PUBG tarmac helipad pedestal + soft boot contact shadow!
                float r = length(vWorldPos.xz);
                float grit = (valueNoise(vWorldPos.xz * 12.0) - 0.5) * 0.08;
                float ring1 = smoothstep(0.032, 0.0, abs(r - 0.88));
                float ring2 = smoothstep(0.024, 0.0, abs(r - 1.24));
                float tick = smoothstep(0.95, 1.0, abs(cos(atan(vWorldPos.z, vWorldPos.x) * 18.0))) * step(0.88, r) * step(r, 1.24);
                // Soft elliptical contact shadow directly beneath the soldier's boots
                float shadowBoot = 1.0 - 0.62 * exp(-dot(vWorldPos.xz * vec2(1.45, 1.8), vWorldPos.xz * vec2(1.45, 1.8)) * 2.4);
                albedo = (albedo * (0.92 + grit) + vec3(0.85, 0.62, 0.22) * (ring1 * 0.38 + tick * 0.14) + vec3(0.28, 0.34, 0.40) * ring2 * 0.24) * shadowBoot;
                specPower = 48.0;
                specStrength = 0.42;
            }

            // Hemisphere Ambient (sky dome top + warm ground bounce)
            float hemi = n.y * 0.5 + 0.5;
            vec3 skyAmb = vec3(0.78, 0.86, 0.98);
            vec3 gndAmb = vec3(0.36, 0.31, 0.26);
            vec3 ambientLight = mix(gndAmb, skyAmb, hemi) * uAmbient;

            // Key Sun Light + Soft Fill Bounce from Opposite Side (prevents harsh muddy black shadows)
            float ndotlRaw = dot(n, sun);
            float ndotl = max((ndotlRaw + wrapDiffuse) / (1.0 + wrapDiffuse), 0.0);
            float fillDot = max(dot(n, normalize(vec3(-sun.x, 0.35, -sun.z))), 0.0);
            float shadowSoft = mix(1.0, 0.55 + 0.45 * smoothstep(0.0, 0.38, ndotl), uShadowsEnabled);

            // Blinn-Phong Specular
            float ndoth = max(dot(n, halfVec), 0.0);
            float spec = pow(ndoth, specPower) * specStrength * step(0.0, ndotlRaw + 0.15);

            // Fresnel Rim Light
            float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0);
            vec3 rim = uRimColor * fresnel * uRimStrength;

            vec3 lit = albedo * (ambientLight + ndotl * shadowSoft * uSunColor + fillDot * vec3(0.22, 0.26, 0.32))
                     + uSunColor * spec
                     + rim
                     + albedo * emissiveBoost;

            // Tactical night flashlight spotlight cone
            if (uFlashlightOn > 0.5) {
                vec3 toFrag = vWorldPos - uCamPos;
                float dist = length(toFrag);
                if (dist < 75.0 && dist > 0.5) {
                    vec3 dir = toFrag / dist;
                    float spot = smoothstep(0.84, 0.96, dot(dir, normalize(uCamFwd)));
                    float atten = (1.0 - dist / 75.0);
                    lit += albedo * spot * atten * atten * 1.45;
                }
            }

            // Atmospheric Distance Fog
            if (uFogMaxDist > 1.0) {
                float camDist = length(vWorldPos - uCamPos);
                float fogFactor = clamp((camDist - uFogMaxDist * 0.32) / (uFogMaxDist * 0.68), 0.0, 1.0);
                lit = mix(lit, uFogColor, fogFactor * fogFactor);
            }

            fragColor = vec4(lit, 1.0);
        }
    """

    // 2. Instanced Lit Shader for Trees & Rocks (glDrawElementsInstanced)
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

    // 3. Sky Gradient Dome Shader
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
        out vec4 fragColor;
        void main() {
            float h = clamp(vDir.y, 0.0, 1.0);
            vec3 col = mix(uSkyHorizon, uSkyTop, pow(h, 0.55));
            float sunDot = max(dot(normalize(vDir), normalize(uSunDir)), 0.0);
            col += uSunColor * pow(sunDot, 48.0) * 0.95;
            col += uSunColor * pow(sunDot, 6.0) * 0.16;
            fragColor = vec4(col, 1.0);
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
            // Subtle warm cinematic depth vignette keeping center hero brightly framed
            vec2 c = vUv - vec2(0.5, 0.48);
            float vig = smoothstep(0.88, 0.22, length(c * vec2(1.18, 1.0)));
            float bottomDark = smoothstep(0.0, 0.34, 1.0 - vUv.y);
            vec3 col = img * (0.48 + 0.52 * vig) * (0.42 + 0.58 * bottomDark);
            fragColor = vec4(col, 1.0);
        }
    """

    // 5. Translucent Animated 3D Storm Cylinder & Water & Glow Beam Shader
    const val FX_VERT = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        uniform mat4 uMVP;
        uniform mat4 uModel;
        out vec3 vWorldPos;
        out vec3 vLocalPos;
        void main() {
            vLocalPos = aPos;
            vWorldPos = (uModel * vec4(aPos, 1.0)).xyz;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val FX_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorldPos;
        in vec3 vLocalPos;
        uniform vec4 uColor;
        uniform float uTime;
        uniform int uMode;
        uniform vec3 uFogColor;
        uniform float uFogMaxDist;
        uniform vec3 uCamPos;
        out vec4 fragColor;

        void main() {
            vec4 col = uColor;
            if (uMode == 1) {
                float pulse = 0.5 + 0.5 * sin(vWorldPos.y * 0.18 - uTime * 3.8 + sin(vWorldPos.x * 0.04 + vWorldPos.z * 0.04) * 2.0);
                float edge = smoothstep(0.0, 12.0, vWorldPos.y + 8.0);
                col.rgb = mix(vec3(0.45, 0.12, 0.85), vec3(0.85, 0.35, 1.0), pulse * 0.65);
                col.a = (0.28 + pulse * 0.22) * (1.0 - smoothstep(140.0, 240.0, vWorldPos.y)) * (0.4 + 0.6 * edge);
            } else if (uMode == 2) {
                float wave = sin(vWorldPos.x * 0.09 + uTime * 1.9) * cos(vWorldPos.z * 0.09 - uTime * 1.4);
                col.rgb = mix(vec3(0.04, 0.24, 0.44), vec3(0.08, 0.52, 0.68), 0.5 + 0.5 * wave);
                float dist = length(vWorldPos - uCamPos);
                float fog = clamp((dist - uFogMaxDist * 0.35) / (uFogMaxDist * 0.65), 0.0, 1.0);
                col.rgb = mix(col.rgb, uFogColor, fog * fog);
                col.a = 0.84;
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
