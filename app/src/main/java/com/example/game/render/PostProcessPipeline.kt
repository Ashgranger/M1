package com.example.game.render

import android.opengl.GLES30

// ============================================================================
// SECTION: MULTI-PASS HDR POST-PROCESS PIPELINE — Deferred SSR, Horizon SSAO,
// Shadow-Mapped Volumetric God-Rays, Bilateral Blur, HDR Bloom & FXAA+ACES
// ============================================================================

class PostProcessPipeline {

    var isReady: Boolean = false
        private set
    var hdrScale: Float = 1.0f
        private set
    var opaqueColorTex: Int = 0
        private set
    var opaqueDepthTex: Int = 0
        private set
    var width: Int = 0
        private set
    var height: Int = 0
        private set

    private var volW = 0
    private var volH = 0
    private var bloomW = 0
    private var bloomH = 0

    private var quadMesh: GpuMesh? = null
    private var programsCompiled = false

    // Compiled shader programs
    private var ssrSsaoProg = 0
    private var volumetricProg = 0
    private var bilateralProg = 0
    private var bloomExtractProg = 0
    private var bloomBlurProg = 0
    private var compositeProg = 0

    // Framebuffers & attachments
    private var opaqueFbo = 0
    private var hdrFbo = 0
    private var hdrColorTex = 0
    private var hdrDepthRbo = 0
    private var volFbo = 0
    private var volTex = 0
    private var volBlurFbo = 0
    private var volBlurTex = 0
    private var bloomFboA = 0
    private var bloomTexA = 0
    private var bloomFboB = 0
    private var bloomTexB = 0

    // Cached uniform locations for zero-allocation frame execution
    private var uSsrColorTex = -1
    private var uSsrDepthTex = -1
    private var uSsrProj = -1
    private var uSsrInvProj = -1
    private var uSsrScreenSize = -1
    private var uSsrHdrScale = -1
    private var uSsrEnableSsr = -1
    private var uSsrEnableSsao = -1
    private var uSsrSteps = -1

    private var uVolDepthTex = -1
    private var uVolShadowMap = -1
    private var uVolShadowActive = -1
    private var uVolInvViewProj = -1
    private var uVolLightViewProj = -1
    private var uVolCamPos = -1
    private var uVolSunDir = -1
    private var uVolSunColor = -1
    private var uVolFogColor = -1
    private var uVolTime = -1
    private var uVolOvercast = -1
    private var uVolFogDensity = -1
    private var uVolLightning = -1
    private var uVolIsNight = -1
    private var uVolSteps = -1
    private var uVolHdrScale = -1
    private var uVolStudioMode = -1

    private var uBiVolTex = -1
    private var uBiDepthTex = -1
    private var uBiTexelSize = -1

    private var uExtHdrTex = -1
    private var uExtTexelSize = -1
    private var uExtHdrScale = -1

    private var uBlurTex = -1
    private var uBlurDir = -1

    private var uCompHdrTex = -1
    private var uCompVolTex = -1
    private var uCompBloomTex = -1
    private var uCompScreenSize = -1
    private var uCompHdrScale = -1
    private var uCompBloomIntensity = -1
    private var uCompExposure = -1
    private var uCompVignette = -1

    fun init() {
        quadMesh = MeshFactory.createFullscreenQuadMesh()
        ssrSsaoProg = GlShaders.compileProgram(PostProcessShaders.FULLSCREEN_VERT, PostProcessShaders.DEFERRED_SSR_SSAO_FRAG)
        volumetricProg = GlShaders.compileProgram(PostProcessShaders.FULLSCREEN_VERT, PostProcessShaders.VOLUMETRIC_LIGHT_FRAG)
        bilateralProg = GlShaders.compileProgram(PostProcessShaders.FULLSCREEN_VERT, PostProcessShaders.BILATERAL_BLUR_FRAG)
        bloomExtractProg = GlShaders.compileProgram(PostProcessShaders.FULLSCREEN_VERT, PostProcessShaders.BLOOM_EXTRACT_FRAG)
        bloomBlurProg = GlShaders.compileProgram(PostProcessShaders.FULLSCREEN_VERT, PostProcessShaders.BLOOM_BLUR_FRAG)
        compositeProg = GlShaders.compileProgram(PostProcessShaders.FULLSCREEN_VERT, PostProcessShaders.FINAL_COMPOSITE_FRAG)
        cacheUniformLocations()
        programsCompiled = true
    }

    private fun cacheUniformLocations() {
        uSsrColorTex = GLES30.glGetUniformLocation(ssrSsaoProg, "uColorTex")
        uSsrDepthTex = GLES30.glGetUniformLocation(ssrSsaoProg, "uDepthTex")
        uSsrProj = GLES30.glGetUniformLocation(ssrSsaoProg, "uProj")
        uSsrInvProj = GLES30.glGetUniformLocation(ssrSsaoProg, "uInvProj")
        uSsrScreenSize = GLES30.glGetUniformLocation(ssrSsaoProg, "uScreenSize")
        uSsrHdrScale = GLES30.glGetUniformLocation(ssrSsaoProg, "uHdrScale")
        uSsrEnableSsr = GLES30.glGetUniformLocation(ssrSsaoProg, "uEnableSsr")
        uSsrEnableSsao = GLES30.glGetUniformLocation(ssrSsaoProg, "uEnableSsao")
        uSsrSteps = GLES30.glGetUniformLocation(ssrSsaoProg, "uSsrSteps")

        uVolDepthTex = GLES30.glGetUniformLocation(volumetricProg, "uDepthTex")
        uVolShadowMap = GLES30.glGetUniformLocation(volumetricProg, "uShadowMap")
        uVolShadowActive = GLES30.glGetUniformLocation(volumetricProg, "uShadowMapActive")
        uVolInvViewProj = GLES30.glGetUniformLocation(volumetricProg, "uInvViewProj")
        uVolLightViewProj = GLES30.glGetUniformLocation(volumetricProg, "uLightViewProj")
        uVolCamPos = GLES30.glGetUniformLocation(volumetricProg, "uCamPos")
        uVolSunDir = GLES30.glGetUniformLocation(volumetricProg, "uSunDir")
        uVolSunColor = GLES30.glGetUniformLocation(volumetricProg, "uSunColor")
        uVolFogColor = GLES30.glGetUniformLocation(volumetricProg, "uFogColor")
        uVolTime = GLES30.glGetUniformLocation(volumetricProg, "uTime")
        uVolOvercast = GLES30.glGetUniformLocation(volumetricProg, "uOvercast")
        uVolFogDensity = GLES30.glGetUniformLocation(volumetricProg, "uFogDensity")
        uVolLightning = GLES30.glGetUniformLocation(volumetricProg, "uLightningFlash")
        uVolIsNight = GLES30.glGetUniformLocation(volumetricProg, "uIsNight")
        uVolSteps = GLES30.glGetUniformLocation(volumetricProg, "uVolSteps")
        uVolHdrScale = GLES30.glGetUniformLocation(volumetricProg, "uHdrScale")
        uVolStudioMode = GLES30.glGetUniformLocation(volumetricProg, "uStudioMode")

        uBiVolTex = GLES30.glGetUniformLocation(bilateralProg, "uVolTex")
        uBiDepthTex = GLES30.glGetUniformLocation(bilateralProg, "uDepthTex")
        uBiTexelSize = GLES30.glGetUniformLocation(bilateralProg, "uVolTexelSize")

        uExtHdrTex = GLES30.glGetUniformLocation(bloomExtractProg, "uHdrTex")
        uExtTexelSize = GLES30.glGetUniformLocation(bloomExtractProg, "uHdrTexelSize")
        uExtHdrScale = GLES30.glGetUniformLocation(bloomExtractProg, "uHdrScale")

        uBlurTex = GLES30.glGetUniformLocation(bloomBlurProg, "uTex")
        uBlurDir = GLES30.glGetUniformLocation(bloomBlurProg, "uTexelDir")

        uCompHdrTex = GLES30.glGetUniformLocation(compositeProg, "uHdrTex")
        uCompVolTex = GLES30.glGetUniformLocation(compositeProg, "uVolTex")
        uCompBloomTex = GLES30.glGetUniformLocation(compositeProg, "uBloomTex")
        uCompScreenSize = GLES30.glGetUniformLocation(compositeProg, "uScreenSize")
        uCompHdrScale = GLES30.glGetUniformLocation(compositeProg, "uHdrScale")
        uCompBloomIntensity = GLES30.glGetUniformLocation(compositeProg, "uBloomIntensity")
        uCompExposure = GLES30.glGetUniformLocation(compositeProg, "uExposure")
        uCompVignette = GLES30.glGetUniformLocation(compositeProg, "uVignetteStrength")
    }

    fun resize(w: Int, h: Int) {
        val safeW = w.coerceAtLeast(1)
        val safeH = h.coerceAtLeast(1)
        if (!programsCompiled) return
        if (isReady && width == safeW && height == safeH) return

        releaseTargets()
        width = safeW
        height = safeH
        volW = (safeW / 2).coerceAtLeast(1)
        volH = (safeH / 2).coerceAtLeast(1)
        bloomW = (safeW / 4).coerceAtLeast(1)
        bloomH = (safeH / 4).coerceAtLeast(1)

        // Probe true 16-bit floating-point HDR FBOs first; gracefully fall back to packed RGBA8 if unsupported
        if (buildTargets(useHalfFloat = true)) {
            hdrScale = 1.0f
            isReady = true
        } else {
            releaseTargets()
            if (buildTargets(useHalfFloat = false)) {
                hdrScale = 0.35f
                isReady = true
            } else {
                releaseTargets()
                hdrScale = 1.0f
                isReady = false
            }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    private fun buildTargets(useHalfFloat: Boolean): Boolean {
        val internalFmt = if (useHalfFloat) GLES30.GL_RGBA16F else GLES30.GL_RGBA8
        val dataType = if (useHalfFloat) GLES30.GL_HALF_FLOAT else GLES30.GL_UNSIGNED_BYTE

        // 1. Opaque scene target (HDR color + SSR mask in alpha + 24-bit sampleable depth texture)
        opaqueColorTex = createColorTexture(width, height, internalFmt, dataType)
        opaqueDepthTex = createDepthTexture(width, height)
        opaqueFbo = createFboWithDepthTex(opaqueColorTex, opaqueDepthTex)
        if (opaqueFbo == 0) return false

        // 2. Main HDR target (receives Deferred SSR+SSAO pass + blitted 24-bit depth + translucent water/FX)
        hdrColorTex = createColorTexture(width, height, internalFmt, dataType)
        val rbos = IntArray(1)
        GLES30.glGenRenderbuffers(1, rbos, 0)
        hdrDepthRbo = rbos[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, hdrDepthRbo)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, width, height)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)
        hdrFbo = createFboWithDepthRbo(hdrColorTex, hdrDepthRbo)
        if (hdrFbo == 0) return false

        // 3. Half-res Volumetric God-Rays + Bilateral Blur ping-pong targets
        volTex = createColorTexture(volW, volH, internalFmt, dataType)
        volFbo = createColorOnlyFbo(volTex)
        if (volFbo == 0) return false

        volBlurTex = createColorTexture(volW, volH, internalFmt, dataType)
        volBlurFbo = createColorOnlyFbo(volBlurTex)
        if (volBlurFbo == 0) return false

        // 4. Quarter-res Bloom bright-pass + separable Gaussian ping-pong targets
        bloomTexA = createColorTexture(bloomW, bloomH, internalFmt, dataType)
        bloomFboA = createColorOnlyFbo(bloomTexA)
        if (bloomFboA == 0) return false

        bloomTexB = createColorTexture(bloomW, bloomH, internalFmt, dataType)
        bloomFboB = createColorOnlyFbo(bloomTexB)
        if (bloomFboB == 0) return false

        return true
    }

    private fun createColorTexture(w: Int, h: Int, internalFmt: Int, type: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFmt, w, h, 0, GLES30.GL_RGBA, type, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return tex
    }

    private fun createDepthTexture(w: Int, h: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, w, h, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return tex
    }

    private fun createFboWithDepthTex(colorTex: Int, depthTex: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenFramebuffers(1, ids, 0)
        val fbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, colorTex, 0)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, depthTex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_COLOR_ATTACHMENT0), 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glDeleteFramebuffers(1, ids, 0)
            return 0
        }
        return fbo
    }

    private fun createFboWithDepthRbo(colorTex: Int, depthRbo: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenFramebuffers(1, ids, 0)
        val fbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, colorTex, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthRbo)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_COLOR_ATTACHMENT0), 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glDeleteFramebuffers(1, ids, 0)
            return 0
        }
        return fbo
    }

    private fun createColorOnlyFbo(colorTex: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenFramebuffers(1, ids, 0)
        val fbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, colorTex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_COLOR_ATTACHMENT0), 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glDeleteFramebuffers(1, ids, 0)
            return 0
        }
        return fbo
    }

    private fun releaseTargets() {
        val fbos = intArrayOf(opaqueFbo, hdrFbo, volFbo, volBlurFbo, bloomFboA, bloomFboB)
        for (f in fbos) if (f != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(f), 0)
        val texs = intArrayOf(opaqueColorTex, opaqueDepthTex, hdrColorTex, volTex, volBlurTex, bloomTexA, bloomTexB)
        for (t in texs) if (t != 0) GLES30.glDeleteTextures(1, intArrayOf(t), 0)
        if (hdrDepthRbo != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(hdrDepthRbo), 0)

        opaqueFbo = 0; hdrFbo = 0; volFbo = 0; volBlurFbo = 0; bloomFboA = 0; bloomFboB = 0
        opaqueColorTex = 0; opaqueDepthTex = 0; hdrColorTex = 0; volTex = 0; volBlurTex = 0
        bloomTexA = 0; bloomTexB = 0; hdrDepthRbo = 0
        isReady = false
    }

    /**
     * Pass 1 Entry: Binds opaque HDR FBO (or FBO 0 fallback), sets viewport, and clears buffers.
     */
    fun beginOpaquePass(clearR: Float, clearG: Float, clearB: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, if (isReady) opaqueFbo else 0)
        GLES30.glViewport(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
        GLES30.glClearColor(clearR, clearG, clearB, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /**
     * Pass 2a & 2b: Runs full-screen Deferred SSR + Horizon SSAO reading opaqueColorTex/opaqueDepthTex
     * into hdrFbo, then blits the exact 24-bit depth buffer into hdrFbo so translucent water, contact
     * shadows, tracers, rain, and storm wall render seamlessly with zero feedback loops.
     */
    fun runDeferredSsrSsaoAndBlitDepth(
        projMat: FloatArray,
        invProjMat: FloatArray,
        enableSsr: Boolean,
        enableSsao: Boolean,
        ssrSteps: Int
    ) {
        if (!isReady) return
        val quad = quadMesh ?: return

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, hdrFbo)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)

        GLES30.glUseProgram(ssrSsaoProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, opaqueColorTex)
        GLES30.glUniform1i(uSsrColorTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, opaqueDepthTex)
        GLES30.glUniform1i(uSsrDepthTex, 1)

        GLES30.glUniformMatrix4fv(uSsrProj, 1, false, projMat, 0)
        GLES30.glUniformMatrix4fv(uSsrInvProj, 1, false, invProjMat, 0)
        GLES30.glUniform2f(uSsrScreenSize, width.toFloat(), height.toFloat())
        GLES30.glUniform1f(uSsrHdrScale, hdrScale)
        GLES30.glUniform1f(uSsrEnableSsr, if (enableSsr) 1f else 0f)
        GLES30.glUniform1f(uSsrEnableSsao, if (enableSsao) 1f else 0f)
        GLES30.glUniform1i(uSsrSteps, ssrSteps)

        drawFullscreenQuad(quad)

        // Blit 24-bit opaque depth buffer into hdrFbo so water & translucent FX depth-test accurately
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, opaqueFbo)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, hdrFbo)
        GLES30.glBlitFramebuffer(
            0, 0, width, height,
            0, 0, width, height,
            GLES30.GL_DEPTH_BUFFER_BIT, GLES30.GL_NEAREST
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, hdrFbo)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    /**
     * Pass 3, 4 & 5: Half-Res Shadow-Mapped Volumetrics + Bilateral Denoise ->
     * Quarter-Res HDR Bloom (Bright-Pass + H/V Gaussian) ->
     * Full-Res FXAA 3.11 + CAS + ACES Filmic Composite to Screen (FBO 0).
     */
    fun runVolumetricBloomAndPresent(
        invViewProjMat: FloatArray,
        lightViewProjMat: FloatArray,
        shadowDepthTex: Int,
        shadowMapActive: Boolean,
        camX: Float,
        camY: Float,
        camZ: Float,
        sunDir: FloatArray,
        sunColor: FloatArray,
        fogColor: FloatArray,
        time: Float,
        overcast: Float,
        fogDensity: Float,
        lightningFlash: Float,
        isNight: Boolean,
        volSteps: Int,
        bloomIntensity: Float,
        exposure: Float = 1.08f,
        vignetteStrength: Float = 0.24f,
        studioMode: Boolean = false
    ) {
        if (!isReady) return
        val quad = quadMesh ?: return

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)

        // --- Pass 3a: Half-Res Shadow-Mapped Volumetric Crepuscular Rays ---
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, volFbo)
        GLES30.glViewport(0, 0, volW, volH)
        GLES30.glUseProgram(volumetricProg)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, opaqueDepthTex)
        GLES30.glUniform1i(uVolDepthTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (shadowMapActive && shadowDepthTex != 0) shadowDepthTex else opaqueDepthTex)
        GLES30.glUniform1i(uVolShadowMap, 1)

        GLES30.glUniform1f(uVolShadowActive, if (shadowMapActive && shadowDepthTex != 0) 1f else 0f)
        GLES30.glUniformMatrix4fv(uVolInvViewProj, 1, false, invViewProjMat, 0)
        GLES30.glUniformMatrix4fv(uVolLightViewProj, 1, false, lightViewProjMat, 0)
        GLES30.glUniform3f(uVolCamPos, camX, camY, camZ)
        GLES30.glUniform3fv(uVolSunDir, 1, sunDir, 0)
        GLES30.glUniform3fv(uVolSunColor, 1, sunColor, 0)
        GLES30.glUniform3fv(uVolFogColor, 1, fogColor, 0)
        GLES30.glUniform1f(uVolTime, time)
        GLES30.glUniform1f(uVolOvercast, overcast)
        GLES30.glUniform1f(uVolFogDensity, fogDensity)
        GLES30.glUniform1f(uVolLightning, lightningFlash)
        GLES30.glUniform1f(uVolIsNight, if (isNight) 1f else 0f)
        GLES30.glUniform1i(uVolSteps, volSteps)
        GLES30.glUniform1f(uVolHdrScale, hdrScale)
        GLES30.glUniform1f(uVolStudioMode, if (studioMode) 1f else 0f)
        drawFullscreenQuad(quad)

        // --- Pass 3b: Depth-Aware Cross-Bilateral Volumetric Denoiser ---
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, volBlurFbo)
        GLES30.glViewport(0, 0, volW, volH)
        GLES30.glUseProgram(bilateralProg)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, volTex)
        GLES30.glUniform1i(uBiVolTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, opaqueDepthTex)
        GLES30.glUniform1i(uBiDepthTex, 1)

        GLES30.glUniform2f(uBiTexelSize, 1f / volW.toFloat(), 1f / volH.toFloat())
        drawFullscreenQuad(quad)

        // --- Pass 4a: Quarter-Res HDR Bloom Bright-Pass Extraction ---
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA)
        GLES30.glViewport(0, 0, bloomW, bloomH)
        GLES30.glUseProgram(bloomExtractProg)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdrColorTex)
        GLES30.glUniform1i(uExtHdrTex, 0)
        GLES30.glUniform2f(uExtTexelSize, 1f / width.toFloat(), 1f / height.toFloat())
        GLES30.glUniform1f(uExtHdrScale, hdrScale)
        drawFullscreenQuad(quad)

        // --- Pass 4b: Horizontal 9-Tap Gaussian Blur ---
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboB)
        GLES30.glViewport(0, 0, bloomW, bloomH)
        GLES30.glUseProgram(bloomBlurProg)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA)
        GLES30.glUniform1i(uBlurTex, 0)
        GLES30.glUniform2f(uBlurDir, 1.35f / bloomW.toFloat(), 0f)
        drawFullscreenQuad(quad)

        // --- Pass 4c: Vertical 9-Tap Gaussian Blur ---
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA)
        GLES30.glViewport(0, 0, bloomW, bloomH)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexB)
        GLES30.glUniform1i(uBlurTex, 0)
        GLES30.glUniform2f(uBlurDir, 0f, 1.35f / bloomH.toFloat())
        drawFullscreenQuad(quad)

        // --- Pass 5: Final FXAA 3.11 + CAS + ACES Filmic Composite to Screen (FBO 0) ---
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(compositeProg)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hdrColorTex)
        GLES30.glUniform1i(uCompHdrTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, volBlurTex)
        GLES30.glUniform1i(uCompVolTex, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA)
        GLES30.glUniform1i(uCompBloomTex, 2)

        GLES30.glUniform2f(uCompScreenSize, width.toFloat(), height.toFloat())
        GLES30.glUniform1f(uCompHdrScale, hdrScale)
        GLES30.glUniform1f(uCompBloomIntensity, bloomIntensity)
        GLES30.glUniform1f(uCompExposure, exposure)
        GLES30.glUniform1f(uCompVignette, vignetteStrength)
        drawFullscreenQuad(quad)

        // Restore clean default GL state for next frame
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawFullscreenQuad(quad: GpuMesh) {
        GLES30.glBindVertexArray(quad.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, quad.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }
}
