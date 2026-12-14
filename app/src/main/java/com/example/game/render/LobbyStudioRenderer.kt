package com.example.game.render

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.R
import com.example.game.config.WeaponClass
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// SECTION: FULL-SCREEN 360° LIVE PUBG LOBBY CHARACTER MIRROR STUDIO
// ============================================================================

class LobbyStudioRenderer(private val context: Context) : GLSurfaceView.Renderer {

    @Volatile var turntableYawDeg: Float = 14f
    @Volatile var angularVelocityDeg: Float = 0f
    @Volatile var cameraPitchDeg: Float = 4f
    @Volatile var closeUpZoom: Boolean = false
    @Volatile var previewGearLevel: Int = 3 // 0 = Face/ComTac, 1 = Recon, 2 = Spec-Ops, 3 = Vanguard NVG
    @Volatile var weaponPose: LobbyWeaponPose = LobbyWeaponPose.VX47
    @Volatile var shirtRgb: FloatArray = floatArrayOf(0.28f, 0.32f, 0.29f)
    @Volatile var tieAccentRgb: FloatArray = floatArrayOf(0.14f, 0.68f, 0.78f)
    @Volatile var parachuteRgb: FloatArray = floatArrayOf(0.22f, 0.30f, 0.42f)

    private var litProgram = 0
    private var bgProgram = 0
    private var backdropTex = 0

    private lateinit var meshes: SoldierMeshes
    private lateinit var textures: SoldierTextures
    private lateinit var soldierRenderer: SoldierRenderer
    private lateinit var pedestalMesh: GpuMesh
    private lateinit var bgQuadMesh: GpuMesh

    private val projMat = FloatArray(16)
    private val invProjMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
    private val invViewProjMat = FloatArray(16)
    private val identityMat = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val postPipeline = PostProcessPipeline()
    private val studioSunColor = floatArrayOf(1.18f, 1.05f, 0.90f)
    private val studioFogColor = floatArrayOf(0.08f, 0.10f, 0.14f)

    private var viewportW = 1280
    private var viewportH = 720
    private var lastNs = System.nanoTime()
    private var elapsedSec = 0f
    private var smoothZoom = 0f // 0 = full body hero framing, 1 = close-up upper torso & helmet detail

    fun addOrbitDelta(deltaYawDeg: Float, deltaPitchDeg: Float) {
        turntableYawDeg = (turntableYawDeg + deltaYawDeg) % 360f
        angularVelocityDeg = (deltaYawDeg * 13f).coerceIn(-220f, 220f)
        cameraPitchDeg = (cameraPitchDeg + deltaPitchDeg).coerceIn(-10f, 22f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        litProgram = GlShaders.compileProgram(GlShaders.LIT_VERT, GlShaders.LIT_FRAG)
        bgProgram = GlShaders.compileProgram(GlShaders.BG_VERT, GlShaders.BG_FRAG)

        meshes = SoldierMeshes()
        textures = SoldierTextures()
        soldierRenderer = SoldierRenderer(meshes, textures)
        pedestalMesh = MeshFactory.createLimbCylinderMesh(48, 0.96f)
        bgQuadMesh = MeshFactory.createFullscreenQuadMesh()
        backdropTex = SoldierTextures.loadDrawableTexture(context, R.drawable.img_tactical_city_backdrop_1795254037973)
        postPipeline.init()
        lastNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        postPipeline.resize(viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastNs = now
        elapsedSec += dt

        // Smooth rotational inertia after finger flick
        if (abs(angularVelocityDeg) > 0.5f) {
            turntableYawDeg = (turntableYawDeg + angularVelocityDeg * dt) % 360f
            angularVelocityDeg *= (1f - (dt * 4.4f).coerceAtMost(0.95f))
        }

        val targetZoom = if (closeUpZoom) 1f else 0f
        smoothZoom += (targetZoom - smoothZoom) * (dt * 6.5f).coerceAtMost(1f)

        val aspect = viewportW.toFloat() / viewportH.toFloat()
        val fov = 32f - smoothZoom * 5f
        Matrix.perspectiveM(projMat, 0, fov, aspect, 0.1f, 60f)

        val camDist = 3.50f - smoothZoom * 1.72f
        val lookY = 0.98f + smoothZoom * 0.44f
        val pitchRad = Math.toRadians(cameraPitchDeg.toDouble()).toFloat()
        val camX = sin(elapsedSec * 0.32f) * 0.04f
        val camY = (lookY + sin(pitchRad) * camDist + 0.08f).coerceAtLeast(0.28f)
        val camZ = cos(pitchRad) * camDist

        Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, 0f, lookY, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)
        Matrix.invertM(invProjMat, 0, projMat, 0)
        Matrix.invertM(invViewProjMat, 0, viewProjMat, 0)
        val hdrActive = postPipeline.isReady
        val hdrOutputFlag = if (hdrActive) 1f else 0f
        val hdrScaleVal = postPipeline.hdrScale

        postPipeline.beginOpaquePass(0.05f, 0.07f, 0.10f)

        // 1. Seamless Full-Screen Golden-Hour Tactical City Lobby Backdrop
        drawFullscreenBackdrop(hdrOutputFlag, hdrScaleVal)

        // 2. 3-Point Cinema Studio Lighting Pass (calibrated for linear-space Cook-Torrance PBR + ACES)
        val sunDir = floatArrayOf(0.56f, 0.60f, 0.57f)
        GLES30.glUseProgram(litProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uLightViewProj"), 1, false, identityMat, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(litProgram, "uSunDir"), 1, sunDir, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uSunColor"), 1.24f, 1.08f, 0.92f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uAmbient"), 0.44f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uFogColor"), 0.08f, 0.10f, 0.14f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uFogMaxDist"), 0f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uCamFwd"), 0f, 0f, -1f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uFlashlightOn"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uShadowsEnabled"), 1f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uShadowMapActive"), 0f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uRimColor"), 0.56f, 0.84f, 1.0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uRimStrength"), 0.62f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseTex"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uWorldTexScale"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uWetness"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uFogDensity"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uOvercast"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uLightningFlash"), 0f)
        val uTimeLoc = GLES30.glGetUniformLocation(litProgram, "uTime")
        if (uTimeLoc >= 0) GLES30.glUniform1f(uTimeLoc, elapsedSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uHdrOutput"), hdrOutputFlag)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uHdrScale"), hdrScaleVal)

        // 3. Grounded Tactical Tarmac Helipad Pedestal with Soft Contact Shadow
        drawPedestal(0f, -0.048f, 0f, 2.55f, 0.095f, 2.55f, 0.16f, 0.18f, 0.21f, MaterialIds.MAT_STUDIO_FLOOR)
        drawPedestal(0f, -0.125f, 0f, 2.86f, 0.065f, 2.86f, 0.09f, 0.11f, 0.14f, MaterialIds.MAT_GUNMETAL)

        // 4. Full-Detail Live 360° Rotatable Zone Zero Spec-Ops Vanguard!
        val gearLvl = previewGearLevel.coerceIn(0, 3)
        val spec = SoldierRenderSpec(
            x = 0f,
            y = 0f,
            z = 0f,
            yawDeg = turntableYawDeg,
            idleTime = elapsedSec,
            isMoving = false,
            isLobbyHeroPose = true,
            lobbyWeaponPose = weaponPose,
            alive = true,
            shirtRgb = shirtRgb,
            tieAccentRgb = tieAccentRgb,
            parachuteRgb = parachuteRgb,
            armorLevel = gearLvl,
            helmetLevel = gearLvl,
            backpackLevel = if (gearLvl == 0) 1 else gearLvl,
            weaponClass = if (weaponPose == LobbyWeaponPose.K98) WeaponClass.SNIPER else WeaponClass.ASSAULT_RIFLE,
            hasScope = true,
            isSilenced = gearLvl >= 3 && weaponPose == LobbyWeaponPose.VX47,
            hasSecondaryWeapon = true,
            hasFryingPan = false,
            ultraDetail = true
        )
        soldierRenderer.draw(spec, litProgram, viewProjMat)

        // 5. Studio Deferred Pedestal SSR + Horizon SSAO + Volumetric Hangar Rim Haze + HDR Bloom + FXAA+ACES
        if (hdrActive) {
            postPipeline.runDeferredSsrSsaoAndBlitDepth(
                projMat = projMat,
                invProjMat = invProjMat,
                enableSsr = true,
                enableSsao = true,
                ssrSteps = 16
            )
            postPipeline.runVolumetricBloomAndPresent(
                invViewProjMat = invViewProjMat,
                lightViewProjMat = identityMat,
                shadowDepthTex = 0,
                shadowMapActive = false,
                camX = camX,
                camY = camY,
                camZ = camZ,
                sunDir = sunDir,
                sunColor = studioSunColor,
                fogColor = studioFogColor,
                time = elapsedSec,
                overcast = 0f,
                fogDensity = 0f,
                lightningFlash = 0f,
                isNight = false,
                volSteps = 10,
                bloomIntensity = 0.26f,
                exposure = 1.12f,
                vignetteStrength = 0.14f,
                studioMode = true
            )
        }
    }

    private fun drawFullscreenBackdrop(hdrOutputFlag: Float, hdrScaleVal: Float) {
        if (backdropTex == 0) return
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(bgProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, backdropTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(bgProgram, "uBgTex"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uHdrOutput"), hdrOutputFlag)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bgProgram, "uHdrScale"), hdrScaleVal)
        GLES30.glBindVertexArray(bgQuadMesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, bgQuadMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawPedestal(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float,
        matId: Int
    ) {
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, x, y, z)
        Matrix.rotateM(modelMat, 0, turntableYawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMat, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, modelMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uMVP"), 1, false, mvpMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uModel"), 1, false, modelMat, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uColorOverride"), r, g, b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseOverride"), 1f)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(litProgram, "uMaterialId"), matId)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseTex"), 0f)
        GLES30.glBindVertexArray(pedestalMesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, pedestalMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }
}
