package com.example.game.render

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.R
import com.example.game.config.AvatarProfile
import com.example.game.config.WeaponClass
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// SECTION: FULL-SCREEN 360° LIVE PUBG / FREE FIRE HERO AVATAR MIRROR STUDIO
// ============================================================================

class LobbyStudioRenderer(private val context: Context) : GLSurfaceView.Renderer {

    @Volatile var turntableYawDeg: Float = 16f
    @Volatile var angularVelocityDeg: Float = 0f
    @Volatile var cameraPitchDeg: Float = 3.5f
    /** 0 = FULL BODY, 1 = UPPER TORSO / OUTFIT, 2 = FACE & HAIR CLOSE-UP */
    @Volatile var cameraFocusMode: Int = 0
    /** Horizontal framing offset in world meters so hero centers cleanly when Avatar Studio drawer opens */
    @Volatile var cameraFramingShiftX: Float = 0f
    @Volatile var previewGearLevel: Int = 0 // 0 = STYLE (Open Face & 3D Hair), 1 = Lv1, 2 = Lv2, 3 = Lv3
    @Volatile var weaponPose: LobbyWeaponPose = LobbyWeaponPose.VX47
    @Volatile var avatar: AvatarProfile = AvatarProfile()
    @Volatile var shirtRgb: FloatArray = floatArrayOf(0.24f, 0.28f, 0.25f)
    @Volatile var tieAccentRgb: FloatArray = floatArrayOf(0.95f, 0.66f, 0.14f)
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
    private val studioSunColor = floatArrayOf(1.26f, 1.13f, 0.98f)
    private val studioFogColor = floatArrayOf(0.08f, 0.10f, 0.14f)

    private var viewportW = 1280
    private var viewportH = 720
    private var lastNs = System.nanoTime()
    private var elapsedSec = 0f
    private var smoothDist = 3.45f
    private var smoothLookY = 0.98f
    private var smoothFov = 32f
    private var smoothShiftX = 0f

    fun addOrbitDelta(deltaYawDeg: Float, deltaPitchDeg: Float) {
        turntableYawDeg = (turntableYawDeg + deltaYawDeg) % 360f
        angularVelocityDeg = (deltaYawDeg * 13f).coerceIn(-220f, 220f)
        cameraPitchDeg = (cameraPitchDeg + deltaPitchDeg).coerceIn(-12f, 22f)
    }

    fun snapFrontForFaceEdit() {
        angularVelocityDeg = 0f
        turntableYawDeg = 8f
        cameraPitchDeg = 1.5f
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

        if (abs(angularVelocityDeg) > 0.5f) {
            turntableYawDeg = (turntableYawDeg + angularVelocityDeg * dt) % 360f
            angularVelocityDeg *= (1f - (dt * 4.4f).coerceAtMost(0.95f))
        }

        // Smooth 3-tier cinematic studio camera zoom (Full Body / Outfit Upper / Face & Hair Close-Up!)
        val targetDist: Float
        val targetLookY: Float
        val targetFov: Float
        when (cameraFocusMode) {
            2 -> { // Face & Hair portrait close-up!
                targetDist = 1.24f
                targetLookY = 1.62f
                targetFov = 24.5f
            }
            1 -> { // Upper Torso & Jacket showcase
                targetDist = 2.05f
                targetLookY = 1.34f
                targetFov = 27.5f
            }
            else -> { // Full-body heroic silhouette on pedestal
                targetDist = 3.45f
                targetLookY = 0.97f
                targetFov = 32f
            }
        }
        val lerpRate = (dt * 6.8f).coerceAtMost(1f)
        smoothDist += (targetDist - smoothDist) * lerpRate
        smoothLookY += (targetLookY - smoothLookY) * lerpRate
        smoothFov += (targetFov - smoothFov) * lerpRate
        smoothShiftX += (cameraFramingShiftX - smoothShiftX) * lerpRate

        val aspect = viewportW.toFloat() / viewportH.toFloat()
        Matrix.perspectiveM(projMat, 0, smoothFov, aspect, 0.1f, 60f)

        val pitchRad = Math.toRadians(cameraPitchDeg.toDouble()).toFloat()
        val driftX = sin(elapsedSec * 0.32f) * 0.025f
        val lookX = smoothShiftX
        val camX = lookX + driftX
        val camY = (smoothLookY + sin(pitchRad) * smoothDist + 0.04f).coerceAtLeast(0.28f)
        val camZ = cos(pitchRad) * smoothDist

        Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, lookX, smoothLookY, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)
        Matrix.invertM(invProjMat, 0, projMat, 0)
        Matrix.invertM(invViewProjMat, 0, viewProjMat, 0)
        val hdrActive = postPipeline.isReady
        val hdrOutputFlag = if (hdrActive) 1f else 0f
        val hdrScaleVal = postPipeline.hdrScale

        postPipeline.beginOpaquePass(0.05f, 0.07f, 0.10f)

        // 1. Full-Screen Golden-Hour Tactical City Backdrop
        drawFullscreenBackdrop(hdrOutputFlag, hdrScaleVal)

        // 2. Heroic 3-Point Cinema Portrait Studio Lighting (calibrated for face, skin SSS & Kajiya-Kay hair sheen!)
        val sunDir = floatArrayOf(0.46f, 0.54f, 0.70f)
        val accent = tieAccentRgb
        GLES30.glUseProgram(litProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uLightViewProj"), 1, false, identityMat, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(litProgram, "uSunDir"), 1, sunDir, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uSunColor"), 1.28f, 1.15f, 1.00f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uAmbient"), 0.50f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uFogColor"), 0.08f, 0.10f, 0.14f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uFogMaxDist"), 0f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uCamFwd"), 0f, 0f, -1f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uFlashlightOn"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uShadowsEnabled"), 1f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uShadowMapActive"), 0f)
        GLES30.glUniform3f(
            GLES30.glGetUniformLocation(litProgram, "uRimColor"),
            (accent[0] * 0.55f + 0.35f).coerceAtMost(1f),
            (accent[1] * 0.55f + 0.42f).coerceAtMost(1f),
            (accent[2] * 0.55f + 0.50f).coerceAtMost(1f)
        )
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uRimStrength"), 0.68f)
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

        // 3. Layered PUBG / Free Fire Cyber-Tactical Hero Stage Pedestal with Glowing Accent Rim
        drawPedestal(0f, -0.044f, 0f, 2.46f, 0.088f, 2.46f, 0.15f, 0.17f, 0.21f, MaterialIds.MAT_STUDIO_FLOOR)
        drawPedestal(0f, -0.094f, 0f, 2.58f, 0.022f, 2.58f, accent[0], accent[1], accent[2], MaterialIds.MAT_VISOR_GLASS)
        drawPedestal(0f, -0.138f, 0f, 2.86f, 0.072f, 2.86f, 0.08f, 0.10f, 0.13f, MaterialIds.MAT_GUNMETAL)

        // 4. Live 360° Customized PUBG / Free Fire Hero Avatar!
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
            backpackLevel = gearLvl, // Clean back in STYLE (0) so ponytail & trench coat shine!
            weaponClass = if (weaponPose == LobbyWeaponPose.K98) WeaponClass.SNIPER else WeaponClass.ASSAULT_RIFLE,
            hasScope = true,
            isSilenced = gearLvl >= 3 && weaponPose == LobbyWeaponPose.VX47,
            hasSecondaryWeapon = gearLvl > 0 || weaponPose == LobbyWeaponPose.COOL || weaponPose == LobbyWeaponPose.SALUTE,
            hasFryingPan = false,
            ultraDetail = true,
            avatar = avatar
        )
        soldierRenderer.draw(spec, litProgram, viewProjMat)

        // 5. Studio Deferred Pedestal SSR + Horizon SSAO + Volumetric Rim Haze + HDR Bloom + FXAA + ACES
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
                bloomIntensity = 0.24f,
                exposure = 1.14f,
                vignetteStrength = 0.12f,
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
