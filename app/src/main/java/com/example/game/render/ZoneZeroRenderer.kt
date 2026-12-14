package com.example.game.render

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.config.Biome
import com.example.game.config.GraphicsQuality
import com.example.game.config.WorldConfig
import com.example.game.engine.MatchEngine
import com.example.game.engine.ScopeMode
import com.example.game.engine.ScreenDamageNumber
import com.example.game.entities.DropPhase
import com.example.game.entities.LootKind
import com.example.game.entities.ProjectileKind
import com.example.game.entities.WorldLootItem
import com.example.game.world.ColliderKind
import com.example.game.world.InstancedProp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// SECTION: REALISTIC 3D WORLD RENDERER — PBR Atmosphere, Organic Flora & Shadows
// ============================================================================

class ZoneZeroRenderer(
    private val engine: MatchEngine,
    private val onRenderError: (Throwable) -> Unit
) : GLSurfaceView.Renderer {

    private var litProgram = 0
    private var instProgram = 0
    private var shadowProgram = 0
    private var shadowInstProgram = 0
    private var skyProgram = 0
    private var fxProgram = 0

    private var shadowFbo = 0
    private var shadowDepthTex = 0
    private var shadowFboReady = false
    private val shadowMapSize = 2048
    private val postPipeline = PostProcessPipeline()

    private lateinit var terrainMesh: GpuMesh
    private lateinit var roadMesh: GpuMesh
    private lateinit var worldTextures: WorldTextures
    private lateinit var soldierMeshes: SoldierMeshes
    private lateinit var soldierTextures: SoldierTextures
    private lateinit var soldierRenderer: SoldierRenderer
    private lateinit var cubeMesh: GpuMesh
    private lateinit var sphereMesh: GpuMesh
    private lateinit var limbMesh: GpuMesh
    private lateinit var treeTrunkMesh: GpuMesh
    private lateinit var treeCanopyMesh: GpuMesh
    private lateinit var rockMesh: GpuMesh
    private lateinit var grassTuftMesh: GpuMesh
    private lateinit var bushMesh: GpuMesh
    private lateinit var oilDrumMesh: GpuMesh
    private lateinit var pitchedRoofMesh: GpuMesh
    private lateinit var groundQuadMesh: GpuMesh
    private lateinit var cylinderMesh: GpuMesh
    private lateinit var waterMesh: GpuMesh

    private var treeTrunkInstVbo = 0
    private var treeCanopyInstVbo = 0
    private var rockInstVbo = 0
    private var grassInstVbo = 0
    private val maxInstances = 1100
    private val instanceFloatArray = FloatArray(maxInstances * 10)
    private val instanceBuf: FloatBuffer =
        ByteBuffer.allocateDirect(maxInstances * 10 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private val projMat = FloatArray(16)
    private val invProjMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
    private val invViewProjMat = FloatArray(16)
    private val lightProjMat = FloatArray(16)
    private val lightViewMat = FloatArray(16)
    private val lightViewProjMat = FloatArray(16)
    private val lightMvpMat = FloatArray(16)
    private val viewProjNoTrans = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val projVec = FloatArray(4)

    private var viewportW = 1280
    private var viewportH = 720
    private var lastFrameNs = System.nanoTime()
    private var elapsedSec = 0f
    private var camX = 0f; private var camY = 10f; private var camZ = 0f
    private var camFwdX = 0f; private var camFwdY = 0f; private var camFwdZ = 1f
    // Realistic spring-damped camera state
    private var smoothFov = 60f
    private var smoothEyeHeight = 1.62f
    private var smoothBackDist = 3.55f
    private var smoothShoulder = 0.66f
    private var smoothCamSafeDist = 3.55f
    private var walkBobPhase = 0f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glCullFace(GLES30.GL_BACK)

            litProgram = GlShaders.compileProgram(GlShaders.LIT_VERT, GlShaders.LIT_FRAG)
            instProgram = GlShaders.compileProgram(GlShaders.INSTANCED_VERT, GlShaders.LIT_FRAG)
            shadowProgram = GlShaders.compileProgram(GlShaders.SHADOW_VERT, GlShaders.SHADOW_FRAG)
            shadowInstProgram = GlShaders.compileProgram(GlShaders.SHADOW_INST_VERT, GlShaders.SHADOW_FRAG)
            skyProgram = GlShaders.compileProgram(GlShaders.SKY_VERT, GlShaders.SKY_FRAG)
            fxProgram = GlShaders.compileProgram(GlShaders.FX_VERT, GlShaders.FX_FRAG)

            initShadowMap()
            postPipeline.init()

            // High-resolution 212x212 terrain + anisotropic procedural textures + sculpted world meshes
            terrainMesh = MeshFactory.createTerrainMesh(engine.world.terrain, 212)
            roadMesh = MeshFactory.createRoadNetworkMesh(engine.world.terrain, engine.world.roadNetwork)
            worldTextures = WorldTextures()
            soldierMeshes = SoldierMeshes()
            soldierTextures = SoldierTextures()
            soldierRenderer = SoldierRenderer(soldierMeshes, soldierTextures)
            cubeMesh = soldierMeshes.cube
            sphereMesh = soldierMeshes.sphere
            limbMesh = soldierMeshes.cylinder
            treeTrunkMesh = MeshFactory.createTreeTrunkMesh(10, 6)
            treeCanopyMesh = MeshFactory.createRealisticCanopyMesh(12)
            rockMesh = MeshFactory.createCraggyRockMesh(8, 11)
            grassTuftMesh = MeshFactory.createGrassTuftMesh()
            bushMesh = MeshFactory.createFoliageBushMesh()
            oilDrumMesh = MeshFactory.createOilDrumMesh(18)
            pitchedRoofMesh = MeshFactory.createPitchedRoofMesh()
            groundQuadMesh = MeshFactory.createGroundQuadMesh()
            cylinderMesh = MeshFactory.createOpenCylinder(48)
            waterMesh = MeshFactory.createWaterPlane()

            val vbos = IntArray(4)
            GLES30.glGenBuffers(4, vbos, 0)
            treeTrunkInstVbo = vbos[0]
            treeCanopyInstVbo = vbos[1]
            rockInstVbo = vbos[2]
            grassInstVbo = vbos[3]
            Matrix.setIdentityM(lightViewProjMat, 0)
            lastFrameNs = System.nanoTime()
        } catch (t: Throwable) {
            onRenderError(t)
        }
    }

    private fun initShadowMap() {
        val fbos = IntArray(1)
        val texs = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        GLES30.glGenTextures(1, texs, 0)
        shadowFbo = fbos[0]
        shadowDepthTex = texs[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24,
            shadowMapSize, shadowMapSize, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_TEXTURE_2D, shadowDepthTex, 0
        )
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        shadowFboReady = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        postPipeline.resize(viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        try {
            val now = System.nanoTime()
            val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, WorldConfig.MAX_DELTA_TIME)
            lastFrameNs = now
            elapsedSec += dt

            val projectedDmg = projectDamageNumbers()
            engine.step(dt, projectedDmg)

            val quality = engine.settings.qualityEnum()
            val tod = engine.timeOfDay
            val obs = engine.getObservedActor()

            val scopeMode = engine.hudSnapshot.scopeMode
            val targetFov = when (scopeMode) {
                ScopeMode.HOLO_1X, ScopeMode.SCOPE_2X, ScopeMode.SCOPE_4X, ScopeMode.SCOPE_8X -> scopeMode.fovDeg
                ScopeMode.NONE -> when {
                    obs.dropPhase == DropPhase.IN_PLANE -> 68f
                    obs.vehicleId >= 0 -> 66f
                    obs.isAiming -> 48f
                    obs.isSprinting -> 65f
                    else -> 60f
                }
            }
            smoothFov += (targetFov - smoothFov) * (dt * 12f).coerceAtMost(1f)
            Matrix.perspectiveM(projMat, 0, smoothFov, viewportW.toFloat() / viewportH.toFloat(), 0.22f, quality.drawDistance + 260f)

            val yaw = obs.yaw
            // Realistic optical breathing sway (4x subtle, 8x noticeable, steadied cleanly by Hold Breath!)
            val swayScale = when (scopeMode) {
                ScopeMode.SCOPE_8X -> if (engine.holdingBreathActive) 0.12f else 1.0f
                ScopeMode.SCOPE_4X -> if (engine.holdingBreathActive) 0.10f else 0.45f
                ScopeMode.SCOPE_2X -> 0.16f
                else -> 0f
            }
            val scopeBreathPitch = sin(elapsedSec * 1.55f) * 0.0024f * swayScale
            val scopeBreathYaw = cos(elapsedSec * 0.92f) * 0.0016f * swayScale
            val effYaw = yaw + scopeBreathYaw + (if (obs.isHuman) engine.recoilYawOffset else 0f)
            val pitch = (obs.pitch + scopeBreathPitch + if (obs.isHuman) engine.recoilPitchOffset else 0f).coerceIn(-1.2f, 1.2f)
            val lookDx = sin(effYaw) * cos(pitch)
            val lookDy = sin(pitch)
            val lookDz = cos(effYaw) * cos(pitch)
            // Right-handed screen-right vector: forward x up = (-cos(yaw), 0, sin(yaw))
            val rightX = -cos(effYaw)
            val rightZ = sin(effYaw)

            val shakeX = if (engine.cameraShake > 0.01f) (sin(elapsedSec * 73f) * engine.cameraShake * 0.20f) else 0f
            val shakeY = if (engine.cameraShake > 0.01f) (cos(elapsedSec * 91f) * engine.cameraShake * 0.16f) else 0f

            // Subtle realistic stride head-bob when moving on foot
            val horizSpeed = sqrt(obs.vx * obs.vx + obs.vz * obs.vz)
            if (obs.grounded && obs.vehicleId < 0 && obs.dropPhase == DropPhase.LANDED && horizSpeed > 0.6f) {
                walkBobPhase += dt * (if (obs.isSprinting) 11.5f else 7.8f)
            }
            val bobAmp = if (obs.grounded && obs.vehicleId < 0 && scopeMode == ScopeMode.NONE && obs.dropPhase == DropPhase.LANDED) {
                (horizSpeed / 9.5f).coerceIn(0f, 1f) * (if (obs.isAiming) 0.018f else 0.048f)
            } else 0f
            val bobY = sin(walkBobPhase * 2f) * bobAmp
            val bobSide = cos(walkBobPhase) * bobAmp * 0.55f

            val targetEyeHeight = if (obs.isCrouching) 1.10f else 1.62f
            smoothEyeHeight += (targetEyeHeight - smoothEyeHeight) * (dt * 11f).coerceAtMost(1f)
            val anchorX = obs.x
            val anchorY = obs.y + smoothEyeHeight + bobY
            val anchorZ = obs.z

            if (obs.dropPhase == DropPhase.IN_PLANE) {
                camX = engine.planeX - sin(engine.planeYaw) * 28f
                camY = WorldConfig.PLANE_ALTITUDE + 10f
                camZ = engine.planeZ - cos(engine.planeYaw) * 28f
                Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, engine.planeX, WorldConfig.PLANE_ALTITUDE - 10f, engine.planeZ, 0f, 1f, 0f)
                camFwdX = sin(engine.planeYaw); camFwdY = -0.35f; camFwdZ = cos(engine.planeYaw)
            } else if (scopeMode != ScopeMode.NONE) {
                camX = anchorX + lookDx * 0.35f + shakeX * 0.35f
                camY = anchorY + 0.05f + shakeY * 0.35f
                camZ = anchorZ + lookDz * 0.35f
                Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, camX + lookDx * 40f, camY + lookDy * 40f, camZ + lookDz * 40f, 0f, 1f, 0f)
                camFwdX = lookDx; camFwdY = lookDy; camFwdZ = lookDz
            } else {
                val targetBack = when {
                    obs.dropPhase == DropPhase.FREEFALL || obs.dropPhase == DropPhase.PARACHUTE -> 8.2f
                    obs.vehicleId >= 0 -> 8.6f
                    obs.isAiming -> 1.95f
                    obs.isSprinting -> 3.95f
                    else -> 3.55f
                }
                val targetShoulder = if (obs.vehicleId >= 0 || obs.dropPhase != DropPhase.LANDED) 0f else if (obs.isAiming) 0.58f else 0.68f
                smoothBackDist += (targetBack - smoothBackDist) * (dt * 9f).coerceAtMost(1f)
                smoothShoulder += (targetShoulder - smoothShoulder) * (dt * 9f).coerceAtMost(1f)

                val shoulderWithBob = smoothShoulder + bobSide
                val targetCamX = anchorX - lookDx * smoothBackDist + rightX * shoulderWithBob
                val targetCamY = anchorY - lookDy * smoothBackDist + (if (obs.vehicleId >= 0) 2.2f else 0.36f)
                val targetCamZ = anchorZ - lookDz * smoothBackDist + rightZ * shoulderWithBob

                val rayDx = targetCamX - anchorX
                val rayDy = targetCamY - anchorY
                val rayDz = targetCamZ - anchorZ
                val rayLen = sqrt(rayDx * rayDx + rayDy * rayDy + rayDz * rayDz).coerceAtLeast(0.1f)
                val camHit = engine.world.spatialGrid.raycastWorld(
                    anchorX, anchorY, anchorZ,
                    rayDx / rayLen, rayDy / rayLen, rayDz / rayLen,
                    rayLen, engine.world.terrain
                )
                val safeDist = if (camHit.hit) (camHit.distance - 0.35f).coerceAtLeast(0.55f) else rayLen
                // Pull camera inward instantly on wall hit, ease back out smoothly when clear
                if (safeDist < smoothCamSafeDist) {
                    smoothCamSafeDist = safeDist
                } else {
                    smoothCamSafeDist += (safeDist - smoothCamSafeDist) * (dt * 8f).coerceAtMost(1f)
                }
                val ratio = (smoothCamSafeDist / rayLen).coerceIn(0.15f, 1f)
                camX = anchorX + rayDx * ratio + shakeX
                camY = (anchorY + rayDy * ratio + shakeY).coerceAtLeast(engine.world.terrain.getHeight(anchorX, anchorZ) + 0.45f)
                camZ = anchorZ + rayDz * ratio

                val targetX = anchorX + lookDx * 50f + rightX * smoothShoulder * 0.22f
                val targetY = anchorY + lookDy * 50f
                val targetZ = anchorZ + lookDz * 50f + rightZ * smoothShoulder * 0.22f
                Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, targetX, targetY, targetZ, 0f, 1f, 0f)
                camFwdX = lookDx; camFwdY = lookDy; camFwdZ = lookDz
            }

            Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)
            Matrix.invertM(invProjMat, 0, projMat, 0)
            Matrix.invertM(invViewProjMat, 0, viewProjMat, 0)
            val hdrActive = postPipeline.isReady
            val hdrOutputFlag = if (hdrActive) 1f else 0f
            val hdrScaleVal = postPipeline.hdrScale

            val sunDir = when {
                tod.isNight -> floatArrayOf(-0.35f, 0.68f, -0.58f)
                tod.label.contains("Golden") -> floatArrayOf(0.84f, 0.28f, 0.46f)
                else -> floatArrayOf(0.56f, 0.72f, 0.40f)
            }
            val flashlightFlag = if (obs.flashlightOn && tod.isNight) 1f else 0f
            val shadowFlag = if (quality.shadowsEnabled) 1f else 0f
            val shadowMapActive = shadowFboReady && quality.shadowsEnabled && obs.dropPhase != DropPhase.IN_PLANE

            // 0. Real-Time 2048x2048 Hardware Sun Shadow Depth Pass
            if (shadowMapActive) {
                renderSunShadowPass(sunDir, obs.x, obs.y, obs.z, quality.treeDensity)
            }

            // 1. Opaque HDR Pass Entry (binds opaqueFbo with sampleable color+ssrMask & 24-bit depth)
            postPipeline.beginOpaquePass(tod.fogColor[0], tod.fogColor[1], tod.fogColor[2])

            // 1a. Photorealistic HDR Sky Dome with Drifting Volumetric Clouds & Solar Halo
            drawSkyDome(sunDir, hdrOutputFlag, hdrScaleVal)

            // Bind shadow depth map to texture unit 1 for both lit & instanced passes
            if (shadowMapActive) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            }

            // 2. PBR-Lit Pass: High-Res Textured Terrain, Asphalt Highways, Metro Towers, Containers, Vehicles & Soldiers
            GLES30.glUseProgram(litProgram)
            bindLightingUniforms(litProgram, sunDir, flashlightFlag, shadowFlag, if (shadowMapActive) 1f else 0f, quality.drawDistance)

            // 2a. Multi-Octave Textured Island Terrain & Cracked Paved Asphalt Highways
            Matrix.setIdentityM(modelMat, 0)
            drawLitMesh(terrainMesh, modelMat, 1f, 1f, 1f, useOverride = 0f, materialId = MaterialIds.MAT_TERRAIN, texId = worldTextures.terrainTex, worldTexScale = 0.16f)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            drawLitMesh(roadMesh, modelMat, 1f, 1f, 1f, useOverride = 0f, materialId = MaterialIds.MAT_ASPHALT, texId = worldTextures.asphaltTex, worldTexScale = 0.20f)
            GLES30.glEnable(GLES30.GL_CULL_FACE)

            // 2b. Metro Skyscrapers, Brick Houses, Concrete Bridges, Shipping Containers, Timber Crates & Ribbed Steel Drums
            val maxBuildSq = (quality.drawDistance * 0.95f).let { it * it }
            val boxes = engine.world.spatialGrid.allColliders
            for (i in 0 until boxes.size) {
                val b = boxes[i]
                if (!b.active) continue
                if (b.kind == ColliderKind.TREE_TRUNK || b.kind == ColliderKind.ROCK) continue
                if (!isInFrustumAndRange(b.centerX, b.centerZ, maxBuildSq, 28f)) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, b.centerX, b.centerY, b.centerZ)
                if (b.kind == ColliderKind.BARREL) {
                    Matrix.scaleM(modelMat, 0, b.sizeX * 0.92f, b.sizeY, b.sizeZ * 0.92f)
                    drawLitMesh(oilDrumMesh, modelMat, b.colorRgb[0], b.colorRgb[1], b.colorRgb[2], 1f, materialId = MaterialIds.MAT_METAL_BARREL)
                } else {
                    val (texId, texScale) = worldTextureForMaterial(b.materialId)
                    if (b.rampAxis != 0) {
                        val angleDeg = if (b.rampAxis == -1) -34f else 34f
                        Matrix.rotateM(modelMat, 0, angleDeg, 0f, 0f, 1f)
                        Matrix.scaleM(modelMat, 0, b.sizeX * 1.15f, 0.35f, b.sizeZ)
                    } else {
                        Matrix.scaleM(modelMat, 0, b.sizeX, b.sizeY, b.sizeZ)
                    }
                    drawLitMesh(cubeMesh, modelMat, b.colorRgb[0], b.colorRgb[1], b.colorRgb[2], 1f, materialId = b.materialId, texId = texId, worldTexScale = texScale)
                }
            }

            // 2b-ii. Gabled Pitched Shingle Roofs on Outskirts Houses & Farm Barns
            for (i in 0 until engine.world.pitchedRoofs.size) {
                val rf = engine.world.pitchedRoofs[i]
                if (!isInFrustumAndRange(rf.cx, rf.cz, maxBuildSq, 24f)) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, rf.cx, rf.baseY, rf.cz)
                Matrix.scaleM(modelMat, 0, rf.w, rf.h, rf.d)
                drawLitMesh(
                    pitchedRoofMesh, modelMat, rf.r, rf.g, rf.b, 1f,
                    materialId = MaterialIds.MAT_ROOF_SHINGLE,
                    texId = worldTextures.roofShingleTex,
                    worldTexScale = 0.34f
                )
            }

            // 2c. Realistic Downtown Streetlamps with Cantilever Overhang Arms
            val maxLampSq = (quality.drawDistance * 0.55f).let { it * it }
            for (lamp in engine.world.streetLamps) {
                if (!isInFrustumAndRange(lamp[0], lamp[2], maxLampSq, 6f)) continue
                // Tapered steel mast pole
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, lamp[0], lamp[1] + 3.4f, lamp[2])
                Matrix.scaleM(modelMat, 0, 0.22f, 6.8f, 0.22f)
                drawLitMesh(limbMesh, modelMat, 0.20f, 0.22f, 0.25f, 1f, materialId = MaterialIds.MAT_GUNMETAL)

                // Horizontal overhang luminaire arm
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, lamp[0] + 0.72f, lamp[1] + 6.72f, lamp[2])
                Matrix.rotateM(modelMat, 0, 90f, 0f, 0f, 1f)
                Matrix.scaleM(modelMat, 0, 0.14f, 1.55f, 0.14f)
                drawLitMesh(limbMesh, modelMat, 0.22f, 0.24f, 0.27f, 1f, materialId = MaterialIds.MAT_GUNMETAL)

                // Luminaire lamp housing
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, lamp[0] + 1.48f, lamp[1] + 6.66f, lamp[2])
                Matrix.scaleM(modelMat, 0, 0.72f, 0.20f, 0.38f)
                val glow = if (tod.isNight) 1.0f else 0.74f
                drawLitMesh(soldierMeshes.beveledBox, modelMat, glow, glow * 0.88f, glow * 0.58f, 1f, materialId = MaterialIds.MAT_VISOR_GLASS)
            }

            // 2d. Multi-Frond Organic Concealment Bushes (double-sided serrated leaf fronds!)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            for (i in 0 until engine.world.bushes.size) {
                val b = engine.world.bushes[i]
                if (!isInFrustumAndRange(b.x, b.z, maxLampSq, 4f)) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, b.x, b.y + 0.66f, b.z)
                Matrix.rotateM(modelMat, 0, (i * 47f) % 360f, 0f, 1f, 0f)
                Matrix.scaleM(modelMat, 0, b.radius * 1.9f, 1.98f, b.radius * 1.9f)
                drawLitMesh(bushMesh, modelMat, 0.18f, 0.32f, 0.14f, 1f, materialId = MaterialIds.MAT_FOLIAGE)
            }
            GLES30.glEnable(GLES30.GL_CULL_FACE)

            // 2e. Detailed Clear-Coat Tactical SUVs / UAZ 4x4s
            for (v in engine.world.vehicles) {
                if (v.exploded) continue
                if (!isInFrustumAndRange(v.x, v.z, maxBuildSq, 6f)) continue
                drawTacticalVehicle(v.x, v.y, v.z, v.yaw, v.colorRgb)
            }

            // 2f. Detailed C-130 Hercules Military Transport Plane with Spinning Turboprops
            if (engine.planeProgress < 1.12f) {
                drawPlane(engine.planeX, WorldConfig.PLANE_ALTITUDE, engine.planeZ, engine.planeYaw)
            }

            // 2g. Military Airdrop Supply Crates
            for (d in engine.airdrops) {
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, d.x, d.y + 0.9f, d.z)
                Matrix.scaleM(modelMat, 0, 1.85f, 1.85f, 1.85f)
                drawLitMesh(soldierMeshes.beveledBox, modelMat, if (d.looted) 0.32f else 0.72f, if (d.looted) 0.32f else 0.14f, if (d.looted) 0.34f else 0.15f, 1f, materialId = MaterialIds.MAT_METAL_BARREL)
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, d.x, d.y + 1.84f, d.z)
                Matrix.scaleM(modelMat, 0, 1.96f, 0.24f, 1.96f)
                drawLitMesh(soldierMeshes.beveledBox, modelMat, 0.14f, 0.32f, 0.58f, 1f, materialId = MaterialIds.MAT_CLOTH)
                if (!d.landed) {
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, d.x, d.y + 5.2f, d.z)
                    Matrix.scaleM(modelMat, 0, 4.8f, 1.4f, 4.8f)
                    drawLitMesh(sphereMesh, modelMat, 0.85f, 0.82f, 0.72f, 1f, materialId = MaterialIds.MAT_CLOTH)
                }
            }

            // 2h. Grounded Realistic 3D World Loot Pickups (Rifles, Ammo Cans, Medkits, Helmets)
            val maxLootSq = 95f * 95f
            for (i in 0 until engine.world.lootItems.size) {
                val item = engine.world.lootItems[i]
                if (item.pickedUp || !isInFrustumAndRange(item.x, item.z, maxLootSq, 2f)) continue
                drawRealisticLootItem(item)
            }

            // 2i. High-Detail Sculpted & Textured PUBG Tactical Soldiers
            val maxActorSq = quality.drawDistance * quality.drawDistance
            val ultraDistSq = 55f * 55f
            for (i in 0 until engine.actors.size) {
                val a = engine.actors[i]
                if (a.dropPhase == DropPhase.IN_PLANE || a.vehicleId >= 0) continue
                if (!a.alive && a.deathTimer > 6f) continue
                if (a === obs && scopeMode != ScopeMode.NONE) continue
                if (!isInFrustumAndRange(a.x, a.z, maxActorSq, 3f)) continue
                val dx = a.x - camX; val dz = a.z - camZ
                val ultra = (a === obs) || (dx * dx + dz * dz < ultraDistSq)
                soldierRenderer.drawActor(a, elapsedSec, ultraDetail = ultra, litProgram = litProgram, viewProjMat = viewProjMat)
            }

            // 3. Instanced Multi-Tier Pine Trees, Flared Trunks, Craggy Rocks & Wind-Swaying 3D Grass Tufts
            GLES30.glUseProgram(instProgram)
            bindLightingUniforms(instProgram, sunDir, flashlightFlag, shadowFlag, if (shadowMapActive) 1f else 0f, quality.drawDistance)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(instProgram, "uViewProj"), 1, false, viewProjMat, 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(instProgram, "uTime"), elapsedSec)
            val uWind = GLES30.glGetUniformLocation(instProgram, "uWindStrength")

            val windBoost = 1.0f + engine.weatherWindStrength * 2.5f
            GLES30.glUniform1f(uWind, 0f)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_BARK)
            drawInstancedProps(treeTrunkMesh, treeTrunkInstVbo, engine.world.treeTrunks, quality.drawDistance * 0.85f, quality.treeDensity)

            GLES30.glUniform1f(uWind, 0.055f * windBoost)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_FOLIAGE)
            drawInstancedProps(treeCanopyMesh, treeCanopyInstVbo, engine.world.treeCanopies, quality.drawDistance * 0.94f, quality.treeDensity)

            GLES30.glUniform1f(uWind, 0f)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_ROCK)
            drawInstancedProps(rockMesh, rockInstVbo, engine.world.rocks, quality.drawDistance * 0.78f, quality.treeDensity)

            // Camera-relative dense 3D wind-swaying meadow grass field around operative (double-sided)
            if (obs.dropPhase != DropPhase.IN_PLANE && camY < 75f) {
                GLES30.glDisable(GLES30.GL_CULL_FACE)
                GLES30.glUniform1f(uWind, 0.16f * windBoost)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_GRASS)
                drawDynamicLocalGrass(quality.drawDistance, quality.treeDensity)
                GLES30.glEnable(GLES30.GL_CULL_FACE)
            }

            // 3b. Full-Screen Deferred SSR + Horizon SSAO Pass & 24-bit Depth Blit into HDR FBO
            if (hdrActive) {
                val enableSsr = quality != GraphicsQuality.LOW
                val enableSsao = quality != GraphicsQuality.LOW
                val ssrSteps = when (quality) {
                    GraphicsQuality.HIGH -> 16
                    GraphicsQuality.MEDIUM -> 10
                    GraphicsQuality.LOW -> 0
                }
                postPipeline.runDeferredSsrSsaoAndBlitDepth(projMat, invProjMat, enableSsr, enableSsao, ssrSteps)
            }

            // 4. Translucent HDR Pass into hdrFbo: Depth-Aware SSR Ocean, Contact Shadows, Tracers, Smoke, Rain & Storm
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glUseProgram(fxProgram)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uTime"), elapsedSec)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(fxProgram, "uFogColor"), 1, tod.fogColor, 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uFogMaxDist"), quality.drawDistance)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(fxProgram, "uCamPos"), camX, camY, camZ)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(fxProgram, "uSunDir"), 1, sunDir, 0)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(fxProgram, "uSunColor"), 1, tod.sunColor, 0)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(fxProgram, "uSkyTop"), 1, tod.skyTop, 0)
            GLES30.glUniform3fv(GLES30.glGetUniformLocation(fxProgram, "uSkyHorizon"), 1, tod.skyHorizon, 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uOvercast"), engine.weatherOvercast)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uFogDensity"), engine.weatherFogDensity)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uLightningFlash"), engine.lightningFlashAlpha)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uHdrOutput"), hdrOutputFlag)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uHdrScale"), hdrScaleVal)

            val waterSsrActive = hdrActive && quality != GraphicsQuality.LOW
            GLES30.glUniform1f(GLES30.glGetUniformLocation(fxProgram, "uWaterSsrActive"), if (waterSsrActive) 1f else 0f)
            if (hdrActive) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, postPipeline.opaqueColorTex)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(fxProgram, "uOpaqueColorTex"), 2)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, postPipeline.opaqueDepthTex)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(fxProgram, "uOpaqueDepthTex"), 3)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(fxProgram, "uViewProj"), 1, false, viewProjMat, 0)
                GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(fxProgram, "uInvViewProj"), 1, false, invViewProjMat, 0)
                GLES30.glUniform2f(GLES30.glGetUniformLocation(fxProgram, "uScreenSize"), viewportW.toFloat(), viewportH.toFloat())
            }

            // 4a. Depth-Aware Screen-Space Reflected Ocean & Inland Lakes
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, 0f, WorldConfig.WATER_LEVEL, 0f)
            drawFxMesh(waterMesh, modelMat, 0.06f, 0.24f, 0.38f, 0.88f, mode = 2)

            // 4b. Soft Grounded Contact Shadows beneath Soldiers, Vehicles & Airdrops (grounds objects realistically!)
            if (quality.shadowsEnabled) {
                val shadowRangeSq = 110f * 110f
                for (i in 0 until engine.actors.size) {
                    val a = engine.actors[i]
                    if (a.dropPhase == DropPhase.IN_PLANE || a.vehicleId >= 0) continue
                    if (!a.alive && a.deathTimer > 6f) continue
                    if (!isInFrustumAndRange(a.x, a.z, shadowRangeSq, 3f)) continue
                    val gy = if (a.dropPhase == DropPhase.LANDED) a.y else engine.world.terrain.getHeight(a.x, a.z)
                    val sRad = if (a.dropPhase == DropPhase.LANDED) 1.45f else 3.2f
                    val alpha = if (a.dropPhase == DropPhase.LANDED) 0.56f else 0.34f
                    drawContactShadow(a.x, gy + 0.06f, a.z, sRad, sRad * 1.15f, 0f, alpha)
                }
                for (v in engine.world.vehicles) {
                    if (v.exploded || !isInFrustumAndRange(v.x, v.z, shadowRangeSq, 6f)) continue
                    drawContactShadow(v.x, v.y + 0.08f, v.z, 3.35f, 5.85f, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0.66f)
                }
                for (d in engine.airdrops) {
                    if (!isInFrustumAndRange(d.x, d.z, shadowRangeSq, 4f)) continue
                    val gy = if (d.landed) d.y else engine.world.terrain.getHeight(d.x, d.z)
                    drawContactShadow(d.x, gy + 0.07f, d.z, 2.9f, 2.9f, 0f, if (d.landed) 0.58f else 0.28f)
                }
            }

            // 4c. Subtle Ground Tactical Rarity Ring beneath Loot (replaces tall arcade laser beams)
            for (i in 0 until engine.world.lootItems.size) {
                val item = engine.world.lootItems[i]
                if (item.pickedUp || !isInFrustumAndRange(item.x, item.z, 55f * 55f, 2f)) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, item.x, item.y + 0.04f, item.z)
                val pulse = 0.86f + 0.14f * sin(elapsedSec * 2.8f + item.id)
                Matrix.scaleM(modelMat, 0, 0.95f * pulse, 1f, 0.95f * pulse)
                drawFxMesh(groundQuadMesh, modelMat, item.rarity.rgb[0], item.rarity.rgb[1], item.rarity.rgb[2], 0.30f, mode = 3)
            }

            // 4d. Ballistic Tracers
            for (t in engine.pools.tracers) {
                if (!t.active) continue
                val mx = (t.x1 + t.x2) * 0.5f; val my = (t.y1 + t.y2) * 0.5f; val mz = (t.z1 + t.z2) * 0.5f
                val dx = t.x2 - t.x1; val dy = t.y2 - t.y1; val dz = t.z2 - t.z1
                val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1f)
                val yawDeg = Math.toDegrees(kotlin.math.atan2(dx.toDouble(), dz.toDouble())).toFloat()
                val pitchDeg = -Math.toDegrees(kotlin.math.asin((dy / len).coerceIn(-1f, 1f).toDouble())).toFloat()
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, mx, my, mz)
                Matrix.rotateM(modelMat, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMat, 0, pitchDeg, 1f, 0f, 0f)
                Matrix.scaleM(modelMat, 0, 0.045f, 0.045f, len)
                drawFxMesh(cubeMesh, modelMat, t.r, t.g, t.b, (t.life / t.maxLife).coerceIn(0f, 1f) * 0.88f, mode = 0)
            }

            // 4e. Visible Large Projectiles (Rockets, Grenades & Bolts — bullets render via curved ballistic tracers!)
            for (p in engine.pools.projectiles) {
                if (!p.active || p.kind == ProjectileKind.BULLET) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                val sz = if (p.kind == ProjectileKind.ROCKET) 0.62f else 0.24f
                Matrix.scaleM(modelMat, 0, 0.22f, 0.22f, sz)
                drawFxMesh(limbMesh, modelMat, 0.95f, 0.58f, 0.14f, 1f, mode = 0)
            }

            // 4f. Volumetric-Style Smoke Clouds & Impact Debris Particles
            for (s in engine.pools.smokeClouds) {
                if (!s.active) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, s.x, s.y + 1.8f, s.z)
                Matrix.scaleM(modelMat, 0, s.radius * 1.45f, 5.8f, s.radius * 1.45f)
                drawFxMesh(sphereMesh, modelMat, 0.72f, 0.74f, 0.76f, 0.62f, mode = 0)
            }
            for (p in engine.pools.particles) {
                if (!p.active) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                Matrix.scaleM(modelMat, 0, p.size, p.size, p.size)
                val alpha = (p.life / p.maxLife).coerceIn(0f, 1f) * (if (p.isSmoke) 0.52f else 0.94f)
                drawFxMesh(if (p.isSmoke) sphereMesh else cubeMesh, modelMat, p.r, p.g, p.b, alpha, mode = 0)
            }

            // 4g. Dynamic 3D Wind-Slanted Falling Rain Streaks around Camera
            if (engine.weatherRainIntensity > 0.06f && obs.dropPhase != DropPhase.IN_PLANE) {
                drawWeatherRainPass(engine.weatherRainIntensity, engine.weatherWindX, engine.weatherWindZ)
            }

            // 4h. Visible Translucent Blue-Zone Storm Curtain
            if (engine.stormRadius > 2f) {
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, engine.stormCenterX, -10f, engine.stormCenterZ)
                Matrix.scaleM(modelMat, 0, engine.stormRadius, 260f, engine.stormRadius)
                drawFxMesh(cylinderMesh, modelMat, 0.18f, 0.48f, 0.96f, 0.36f, mode = 1)
            }

            GLES30.glDepthMask(true)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glDisable(GLES30.GL_BLEND)

            // 5. Half-Res Shadow-Mapped Volumetric God-Rays + Bilateral Blur + HDR Bloom + FXAA+ACES Present
            if (hdrActive) {
                val volSteps = when (quality) {
                    GraphicsQuality.HIGH -> 16
                    GraphicsQuality.MEDIUM -> 12
                    GraphicsQuality.LOW -> 8
                }
                val bloomIntensity = when {
                    tod.isNight -> 0.42f
                    tod.label.contains("Golden") -> 0.34f
                    else -> 0.26f
                }
                postPipeline.runVolumetricBloomAndPresent(
                    invViewProjMat = invViewProjMat,
                    lightViewProjMat = lightViewProjMat,
                    shadowDepthTex = shadowDepthTex,
                    shadowMapActive = shadowMapActive,
                    camX = camX,
                    camY = camY,
                    camZ = camZ,
                    sunDir = sunDir,
                    sunColor = tod.sunColor,
                    fogColor = tod.fogColor,
                    time = elapsedSec,
                    overcast = engine.weatherOvercast,
                    fogDensity = engine.weatherFogDensity,
                    lightningFlash = engine.lightningFlashAlpha,
                    isNight = tod.isNight,
                    volSteps = volSteps,
                    bloomIntensity = bloomIntensity,
                    exposure = 1.08f,
                    vignetteStrength = 0.22f,
                    studioMode = false
                )
            }
        } catch (t: Throwable) {
            onRenderError(t)
        }
    }

    private fun drawContactShadow(x: Float, y: Float, z: Float, sx: Float, sz: Float, yawDeg: Float, alpha: Float) {
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, x, y, z)
        if (yawDeg != 0f) Matrix.rotateM(modelMat, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMat, 0, sx, 1f, sz)
        drawFxMesh(groundQuadMesh, modelMat, 0.02f, 0.03f, 0.04f, alpha, mode = 3)
    }

    /** Renders realistic 3D wind-slanted rain streaks continuously wrapping around the active camera volume. */
    private fun drawWeatherRainPass(rainIntensity: Float, windX: Float, windZ: Float) {
        val count = (45 + rainIntensity * 125f).toInt().coerceIn(24, 170)
        val boxSpan = 26f
        val boxH = 18f
        val fallSpeed = 24f + rainIntensity * 10f
        val slantX = (windX * 0.42f).coerceIn(-12f, 12f)
        val slantZ = (windZ * 0.42f).coerceIn(-12f, 12f)
        val tiltYawDeg = Math.toDegrees(kotlin.math.atan2(slantX.toDouble(), slantZ.toDouble())).toFloat()
        val tiltHoriz = sqrt(slantX * slantX + slantZ * slantZ)
        val tiltPitchDeg = Math.toDegrees(kotlin.math.atan2(tiltHoriz.toDouble(), fallSpeed.toDouble())).toFloat()
        val flashBoost = engine.lightningFlashAlpha * 0.25f
        val rCol = (0.72f + flashBoost).coerceAtMost(1f)
        val gCol = (0.80f + flashBoost).coerceAtMost(1f)
        val bCol = (0.90f + flashBoost).coerceAtMost(1f)
        val baseAlpha = (0.14f + rainIntensity * 0.26f).coerceIn(0.10f, 0.42f)

        for (i in 0 until count) {
            val h1 = ((i * 73856093) and 0x7FFF) / 32768f
            val h2 = ((i * 19349663) and 0x7FFF) / 32768f
            val h3 = ((i * 83492791) and 0x7FFF) / 32768f

            val rawX = h1 * boxSpan + elapsedSec * slantX
            val rawY = h2 * boxH - elapsedSec * fallSpeed
            val rawZ = h3 * boxSpan + elapsedSec * slantZ

            val wx = camX + (((rawX - camX) % boxSpan + boxSpan) % boxSpan) - boxSpan * 0.5f
            val wy = camY + (((rawY - camY) % boxH + boxH) % boxH) - boxH * 0.35f
            val wz = camZ + (((rawZ - camZ) % boxSpan + boxSpan) % boxSpan) - boxSpan * 0.5f

            val dx = wx - camX
            val dz = wz - camZ
            if (dx * dx + dz * dz < 1.3f) continue // Keep camera lens clear

            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, wx, wy, wz)
            if (tiltHoriz > 0.2f) {
                Matrix.rotateM(modelMat, 0, tiltYawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMat, 0, tiltPitchDeg, 1f, 0f, 0f)
            }
            Matrix.scaleM(modelMat, 0, 0.016f, 0.85f + rainIntensity * 0.55f, 0.016f)
            drawFxMesh(cubeMesh, modelMat, rCol, gCol, bCol, baseAlpha, mode = 0)
        }
    }

    /** Renders recognizable grounded 3D military gear models instead of floating neon cubes. */
    private fun drawRealisticLootItem(item: WorldLootItem) {
        val rotDeg = (item.id * 53f) % 360f
        fun part(mesh: GpuMesh, ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, mat: Int) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, item.x, item.y + 0.08f, item.z)
            Matrix.rotateM(modelMat, 0, rotDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMat, 0, ox, oy, oz)
            Matrix.scaleM(modelMat, 0, sx, sy, sz)
            drawLitMesh(mesh, modelMat, r, g, b, 1f, materialId = mat)
        }
        when (item.kind) {
            LootKind.WEAPON -> {
                // Grounded tactical rifle silhouette (receiver + barrel + magazine + stock)
                part(soldierMeshes.beveledBox, 0f, 0.08f, 0f, 0.14f, 0.10f, 0.56f, 0.14f, 0.15f, 0.17f, MaterialIds.MAT_GUNMETAL)
                part(limbMesh, 0f, 0.09f, 0.42f, 0.05f, 0.05f, 0.36f, 0.10f, 0.11f, 0.13f, MaterialIds.MAT_GUNMETAL)
                part(soldierMeshes.beveledBox, 0f, 0.06f, -0.34f, 0.10f, 0.12f, 0.24f, 0.22f, 0.18f, 0.14f, MaterialIds.MAT_WOOD_CRATE)
            }
            LootKind.AMMO -> {
                // Military olive steel ammo box
                part(soldierMeshes.beveledBox, 0f, 0.12f, 0f, 0.42f, 0.24f, 0.24f, 0.24f, 0.30f, 0.20f, MaterialIds.MAT_GUNMETAL)
                part(cubeMesh, 0f, 0.24f, 0f, 0.44f, 0.04f, 0.26f, 0.58f, 0.48f, 0.18f, MaterialIds.MAT_GUNMETAL)
            }
            LootKind.CONSUMABLE -> {
                // Tactical white/red medkit case
                part(soldierMeshes.beveledBox, 0f, 0.11f, 0f, 0.42f, 0.20f, 0.34f, 0.86f, 0.86f, 0.84f, MaterialIds.MAT_CLOTH)
                part(cubeMesh, 0f, 0.22f, 0f, 0.18f, 0.02f, 0.06f, 0.78f, 0.14f, 0.14f, MaterialIds.MAT_DEFAULT)
                part(cubeMesh, 0f, 0.22f, 0f, 0.06f, 0.02f, 0.18f, 0.78f, 0.14f, 0.14f, MaterialIds.MAT_DEFAULT)
            }
            LootKind.HELMET -> {
                // Tactical Kevlar / Altyn helmet resting on ground
                part(soldierMeshes.altynHelmet, 0f, 0.22f, 0f, 0.36f, 0.34f, 0.38f, 0.20f, 0.23f, 0.21f, MaterialIds.MAT_GUNMETAL)
                if (item.gearLevel >= 3) {
                    part(soldierMeshes.altynVisor, 0f, 0.21f, 0f, 0.36f, 0.34f, 0.38f, 0.14f, 0.16f, 0.18f, MaterialIds.MAT_VISOR_GLASS)
                }
            }
            LootKind.ARMOR -> {
                // Kevlar plate carrier vest folded on ground
                part(soldierMeshes.beveledBox, 0f, 0.10f, 0f, 0.52f, 0.16f, 0.48f, 0.22f, 0.25f, 0.21f, MaterialIds.MAT_CLOTH)
            }
            LootKind.BACKPACK -> {
                // Tactical rucksack
                part(soldierMeshes.beveledBox, 0f, 0.14f, 0f, 0.46f, 0.26f, 0.52f, 0.34f, 0.30f, 0.22f, MaterialIds.MAT_CLOTH)
            }
            LootKind.GRENADE -> {
                part(oilDrumMesh, 0f, 0.14f, 0f, 0.18f, 0.26f, 0.18f, 0.24f, 0.32f, 0.20f, MaterialIds.MAT_GUNMETAL)
            }
            LootKind.ATTACHMENT -> {
                part(limbMesh, 0f, 0.10f, 0f, 0.14f, 0.42f, 0.14f, 0.16f, 0.17f, 0.20f, MaterialIds.MAT_GUNMETAL)
            }
        }
    }

    /** Detailed GTA/PUBG UAZ / Tactical SUV with sloped hood/windshield, wheel arches, mirrors, roof rack & alloy rims! */
    private fun drawTacticalVehicle(x: Float, y: Float, z: Float, yaw: Float, rgb: FloatArray) {
        val yd = Math.toDegrees(yaw.toDouble()).toFloat()
        fun part(
            mesh: GpuMesh, ox: Float, oy: Float, oz: Float,
            sx: Float, sy: Float, sz: Float, rotX: Float, rotZ: Float,
            r: Float, g: Float, b: Float, matId: Int
        ) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, x, y, z)
            Matrix.rotateM(modelMat, 0, yd, 0f, 1f, 0f)
            Matrix.translateM(modelMat, 0, ox, oy, oz)
            if (rotX != 0f) Matrix.rotateM(modelMat, 0, rotX, 1f, 0f, 0f)
            if (rotZ != 0f) Matrix.rotateM(modelMat, 0, rotZ, 0f, 0f, 1f)
            Matrix.scaleM(modelMat, 0, sx, sy, sz)
            drawLitMesh(mesh, modelMat, r, g, b, 1f, materialId = matId)
        }
        // Lower dark steel underbody skirt
        part(soldierMeshes.beveledBox, 0f, 0.58f, 0f, 2.12f, 0.34f, 4.38f, 0f, 0f, 0.12f, 0.13f, 0.14f, MaterialIds.MAT_GUNMETAL)
        // Main clear-coat SUV chassis + sculpted front hood + cabin body
        part(soldierMeshes.beveledBox, 0f, 0.94f, 0f, 2.24f, 0.72f, 4.62f, 0f, 0f, rgb[0], rgb[1], rgb[2], MaterialIds.MAT_CAR_PAINT)
        part(soldierMeshes.beveledBox, 0f, 1.30f, 1.48f, 1.98f, 0.18f, 1.42f, 4f, 0f, rgb[0] * 1.03f, rgb[1] * 1.03f, rgb[2] * 1.03f, MaterialIds.MAT_CAR_PAINT)
        part(soldierMeshes.beveledBox, 0f, 1.66f, -0.38f, 1.96f, 0.78f, 2.48f, 0f, 0f, rgb[0] * 0.94f, rgb[1] * 0.94f, rgb[2] * 0.94f, MaterialIds.MAT_CAR_PAINT)
        // Sloped front windshield glass + side cabin windows
        part(soldierMeshes.beveledBox, 0f, 1.60f, 0.88f, 1.82f, 0.62f, 0.14f, -24f, 0f, 0.07f, 0.12f, 0.18f, MaterialIds.MAT_VISOR_GLASS)
        part(soldierMeshes.beveledBox, 0f, 1.64f, -0.44f, 2.01f, 0.48f, 2.16f, 0f, 0f, 0.08f, 0.13f, 0.18f, MaterialIds.MAT_VISOR_GLASS)
        // Tactical steel roof cargo rack rails
        part(cubeMesh, -0.84f, 2.08f, -0.44f, 0.08f, 0.12f, 2.08f, 0f, 0f, 0.14f, 0.15f, 0.17f, MaterialIds.MAT_GUNMETAL)
        part(cubeMesh, 0.84f, 2.08f, -0.44f, 0.08f, 0.12f, 2.08f, 0f, 0f, 0.14f, 0.15f, 0.17f, MaterialIds.MAT_GUNMETAL)
        // Side mirrors
        part(soldierMeshes.beveledBox, -1.20f, 1.38f, 0.72f, 0.22f, 0.16f, 0.14f, 0f, 0f, 0.12f, 0.13f, 0.14f, MaterialIds.MAT_GUNMETAL)
        part(soldierMeshes.beveledBox, 1.20f, 1.38f, 0.72f, 0.22f, 0.16f, 0.14f, 0f, 0f, 0.12f, 0.13f, 0.14f, MaterialIds.MAT_GUNMETAL)
        // Front steel bullbar bumper, slatted radiator grille, headlights & rear taillights
        part(soldierMeshes.beveledBox, 0f, 0.72f, 2.40f, 2.18f, 0.26f, 0.24f, 0f, 0f, 0.14f, 0.15f, 0.17f, MaterialIds.MAT_GUNMETAL)
        part(cubeMesh, 0f, 0.98f, 2.34f, 1.72f, 0.30f, 0.10f, 0f, 0f, 0.10f, 0.11f, 0.12f, MaterialIds.MAT_GUNMETAL)
        part(soldierMeshes.beveledBox, -0.78f, 0.98f, 2.36f, 0.34f, 0.20f, 0.08f, 0f, 0f, 1.0f, 0.96f, 0.78f, MaterialIds.MAT_VISOR_GLASS)
        part(soldierMeshes.beveledBox, 0.78f, 0.98f, 2.36f, 0.34f, 0.20f, 0.08f, 0f, 0f, 1.0f, 0.96f, 0.78f, MaterialIds.MAT_VISOR_GLASS)
        part(soldierMeshes.beveledBox, -0.78f, 0.98f, -2.34f, 0.34f, 0.18f, 0.08f, 0f, 0f, 0.88f, 0.14f, 0.12f, MaterialIds.MAT_VISOR_GLASS)
        part(soldierMeshes.beveledBox, 0.78f, 0.98f, -2.34f, 0.34f, 0.18f, 0.08f, 0f, 0f, 0.88f, 0.14f, 0.12f, MaterialIds.MAT_VISOR_GLASS)
        // Rear tailgate mounted spare wheel & chrome exhaust tailpipe
        part(limbMesh, 0f, 1.12f, -2.40f, 0.80f, 0.28f, 0.80f, 90f, 0f, 0.11f, 0.11f, 0.12f, MaterialIds.MAT_DEFAULT)
        part(limbMesh, -0.68f, 0.46f, -2.38f, 0.12f, 0.38f, 0.12f, 90f, 0f, 0.56f, 0.58f, 0.62f, MaterialIds.MAT_GUNMETAL)
        // 4 Deep-Tread Off-Road Tires + Brushed Alloy Hubcap Rims + Wheel Flares
        for ((wx, wz) in listOf(-1.14f to 1.40f, 1.14f to 1.40f, -1.14f to -1.40f, 1.14f to -1.40f)) {
            part(limbMesh, wx, 0.46f, wz, 0.90f, 0.44f, 0.90f, 0f, 90f, 0.10f, 0.10f, 0.11f, MaterialIds.MAT_DEFAULT)
            val rimX = wx + if (wx < 0f) -0.05f else 0.05f
            part(limbMesh, rimX, 0.46f, wz, 0.50f, 0.40f, 0.50f, 0f, 90f, 0.64f, 0.67f, 0.72f, MaterialIds.MAT_GUNMETAL)
        }
    }

    /** Detailed C-130 Hercules Military Cargo Plane with cylindrical fuselage, cockpit, 4 turboprop engines & spinning props. */
    private fun drawPlane(x: Float, y: Float, z: Float, yaw: Float) {
        val yd = Math.toDegrees(yaw.toDouble()).toFloat()
        fun part(mesh: GpuMesh, ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, rx: Float, rz: Float, r: Float, g: Float, b: Float, mat: Int) {
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, x, y, z)
            Matrix.rotateM(modelMat, 0, yd, 0f, 1f, 0f)
            Matrix.translateM(modelMat, 0, ox, oy, oz)
            if (rx != 0f) Matrix.rotateM(modelMat, 0, rx, 1f, 0f, 0f)
            if (rz != 0f) Matrix.rotateM(modelMat, 0, rz, 0f, 0f, 1f)
            Matrix.scaleM(modelMat, 0, sx, sy, sz)
            drawLitMesh(mesh, modelMat, r, g, b, 1f, materialId = mat)
        }
        // Cylindrical military fuselage + rounded radar nose + cockpit glass
        part(limbMesh, 0f, 0f, 0f, 4.4f, 24.5f, 4.1f, 90f, 0f, 0.34f, 0.37f, 0.34f, MaterialIds.MAT_GUNMETAL)
        part(sphereMesh, 0f, -0.1f, 12.2f, 4.2f, 3.8f, 5.4f, 0f, 0f, 0.28f, 0.31f, 0.29f, MaterialIds.MAT_GUNMETAL)
        part(soldierMeshes.beveledBox, 0f, 1.05f, 11.4f, 2.6f, 0.95f, 2.2f, 18f, 0f, 0.08f, 0.14f, 0.20f, MaterialIds.MAT_VISOR_GLASS)
        // High tactical main wing + horizontal tailplane + vertical stabilizer fin
        part(soldierMeshes.beveledBox, 0f, 1.65f, 1.4f, 32.0f, 0.65f, 4.6f, 0f, 0f, 0.37f, 0.40f, 0.37f, MaterialIds.MAT_GUNMETAL)
        part(soldierMeshes.beveledBox, 0f, 1.45f, -11.2f, 12.6f, 0.45f, 2.8f, 0f, 0f, 0.34f, 0.37f, 0.34f, MaterialIds.MAT_GUNMETAL)
        part(soldierMeshes.beveledBox, 0f, 4.2f, -11.4f, 0.65f, 5.8f, 3.8f, -12f, 0f, 0.30f, 0.33f, 0.30f, MaterialIds.MAT_GUNMETAL)
        // 4 Under-wing turboprop engine nacelles + animated propeller blades
        val propSpin = (elapsedSec * 920f) % 360f
        for (ex in floatArrayOf(-9.6f, -5.2f, 5.2f, 9.6f)) {
            part(limbMesh, ex, 1.05f, 2.6f, 1.15f, 3.8f, 1.15f, 90f, 0f, 0.24f, 0.26f, 0.25f, MaterialIds.MAT_GUNMETAL)
            part(cubeMesh, ex, 1.05f, 4.6f, 3.4f, 0.22f, 0.08f, 0f, propSpin, 0.14f, 0.14f, 0.15f, MaterialIds.MAT_GUNMETAL)
            part(cubeMesh, ex, 1.05f, 4.6f, 0.22f, 3.4f, 0.08f, 0f, propSpin, 0.14f, 0.14f, 0.15f, MaterialIds.MAT_GUNMETAL)
        }
    }

    private fun drawSkyDome(sunDir: FloatArray, hdrOutputFlag: Float, hdrScaleVal: Float) {
        val tod = engine.timeOfDay
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(skyProgram)
        System.arraycopy(viewMat, 0, viewProjNoTrans, 0, 16)
        viewProjNoTrans[12] = 0f; viewProjNoTrans[13] = 0f; viewProjNoTrans[14] = 0f
        Matrix.multiplyMM(mvpMat, 0, projMat, 0, viewProjNoTrans, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(skyProgram, "uViewProjNoTrans"), 1, false, mvpMat, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProgram, "uSkyTop"), 1, tod.skyTop, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProgram, "uSkyHorizon"), 1, tod.skyHorizon, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProgram, "uSunDir"), 1, sunDir, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(skyProgram, "uSunColor"), 1, tod.sunColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uTime"), elapsedSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uIsNight"), if (tod.isNight) 1f else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uOvercast"), engine.weatherOvercast)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uFogDensity"), engine.weatherFogDensity)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uLightningFlash"), engine.lightningFlashAlpha)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uHdrOutput"), hdrOutputFlag)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(skyProgram, "uHdrScale"), hdrScaleVal)
        GLES30.glBindVertexArray(cubeMesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, cubeMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    /** Renders a 2048x2048 texel-snapped orthographic sun depth map centered on the observed operative. */
    private fun renderSunShadowPass(sunDir: FloatArray, focusX: Float, focusY: Float, focusZ: Float, treeDensity: Float) {
        val len = sqrt(sunDir[0] * sunDir[0] + sunDir[1] * sunDir[1] + sunDir[2] * sunDir[2]).coerceAtLeast(0.001f)
        val sx = sunDir[0] / len
        val sy = sunDir[1] / len
        val sz = sunDir[2] / len

        // Snap shadow focus in world steps to eliminate sub-texel shadow shimmer during movement
        val snapX = floor(focusX / 1.5f) * 1.5f
        val snapY = floor(focusY / 1.5f) * 1.5f
        val snapZ = floor(focusZ / 1.5f) * 1.5f
        val halfExtent = 64f
        Matrix.orthoM(lightProjMat, 0, -halfExtent, halfExtent, -halfExtent, halfExtent, 2f, 240f)
        Matrix.setLookAtM(
            lightViewMat, 0,
            snapX + sx * 115f, snapY + sy * 115f, snapZ + sz * 115f,
            snapX, snapY, snapZ,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(lightViewProjMat, 0, lightProjMat, 0, lightViewMat, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowMapSize, shadowMapSize)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(2.2f, 4.0f)

        // 1. Standard static & dynamic shadow casters (buildings, pitched roofs, shipping containers, walls, vehicles, soldiers)
        GLES30.glUseProgram(shadowProgram)
        val uLightMvp = GLES30.glGetUniformLocation(shadowProgram, "uLightMVP")
        fun drawShadowMesh(mesh: GpuMesh, model: FloatArray) {
            Matrix.multiplyMM(lightMvpMat, 0, lightViewProjMat, 0, model, 0)
            GLES30.glUniformMatrix4fv(uLightMvp, 1, false, lightMvpMat, 0)
            GLES30.glBindVertexArray(mesh.vao)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            GLES30.glBindVertexArray(0)
        }

        val maxShadowSq = 76f * 76f
        val boxes = engine.world.spatialGrid.allColliders
        for (i in 0 until boxes.size) {
            val b = boxes[i]
            if (!b.active) continue
            if (b.kind == ColliderKind.TREE_TRUNK || b.kind == ColliderKind.ROCK) continue
            val dx = b.centerX - snapX
            val dz = b.centerZ - snapZ
            if (dx * dx + dz * dz > maxShadowSq) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, b.centerX, b.centerY, b.centerZ)
            if (b.kind == ColliderKind.BARREL) {
                Matrix.scaleM(modelMat, 0, b.sizeX * 0.92f, b.sizeY, b.sizeZ * 0.92f)
                drawShadowMesh(oilDrumMesh, modelMat)
            } else if (b.rampAxis != 0) {
                val angleDeg = if (b.rampAxis == -1) -34f else 34f
                Matrix.rotateM(modelMat, 0, angleDeg, 0f, 0f, 1f)
                Matrix.scaleM(modelMat, 0, b.sizeX * 1.15f, 0.35f, b.sizeZ)
                drawShadowMesh(cubeMesh, modelMat)
            } else {
                Matrix.scaleM(modelMat, 0, b.sizeX, b.sizeY, b.sizeZ)
                drawShadowMesh(cubeMesh, modelMat)
            }
        }

        // Gabled pitched roofs cast crisp angled roof shadows
        for (i in 0 until engine.world.pitchedRoofs.size) {
            val rf = engine.world.pitchedRoofs[i]
            val dx = rf.cx - snapX; val dz = rf.cz - snapZ
            if (dx * dx + dz * dz > maxShadowSq) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, rf.cx, rf.baseY, rf.cz)
            Matrix.scaleM(modelMat, 0, rf.w, rf.h, rf.d)
            drawShadowMesh(pitchedRoofMesh, modelMat)
        }

        // Vehicles cast solid body shadows
        for (v in engine.world.vehicles) {
            if (v.exploded) continue
            val dx = v.x - snapX; val dz = v.z - snapZ
            if (dx * dx + dz * dz > maxShadowSq) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, v.x, v.y + 1.05f, v.z)
            Matrix.rotateM(modelMat, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(modelMat, 0, 2.2f, 1.55f, 4.55f)
            drawShadowMesh(cubeMesh, modelMat)
        }

        // Soldiers cast crisp directional human shadows
        for (i in 0 until engine.actors.size) {
            val a = engine.actors[i]
            if (!a.alive || a.dropPhase == DropPhase.IN_PLANE || a.vehicleId >= 0) continue
            val dx = a.x - snapX; val dz = a.z - snapZ
            if (dx * dx + dz * dz > maxShadowSq) continue
            val h = if (a.isCrouching) 1.25f else 1.78f
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, a.x, a.y + h * 0.5f, a.z)
            Matrix.rotateM(modelMat, 0, Math.toDegrees(a.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(modelMat, 0, 0.52f, h, 0.36f)
            drawShadowMesh(limbMesh, modelMat)
        }

        // 2. Instanced Trees & Rocks cast real directional forest shadows
        GLES30.glUseProgram(shadowInstProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(shadowInstProgram, "uLightViewProj"), 1, false, lightViewProjMat, 0)
        drawInstancedShadowProps(treeTrunkMesh, treeTrunkInstVbo, engine.world.treeTrunks, snapX, snapZ, 72f, treeDensity)
        drawInstancedShadowProps(treeCanopyMesh, treeCanopyInstVbo, engine.world.treeCanopies, snapX, snapZ, 72f, treeDensity)
        drawInstancedShadowProps(rockMesh, rockInstVbo, engine.world.rocks, snapX, snapZ, 72f, treeDensity)

        // Restore main framebuffer & viewport
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    private fun drawInstancedShadowProps(
        mesh: GpuMesh,
        instVbo: Int,
        props: List<InstancedProp>,
        focusX: Float,
        focusZ: Float,
        maxDist: Float,
        density: Float
    ) {
        val maxDistSq = maxDist * maxDist
        val strideStep = if (density < 0.6f) 2 else 1
        var count = 0
        var idx = 0
        while (idx < props.size && count < maxInstances) {
            val p = props[idx]
            idx += strideStep
            val dx = p.x - focusX
            val dz = p.z - focusZ
            if (dx * dx + dz * dz > maxDistSq) continue
            val base = count * 10
            instanceFloatArray[base] = p.x
            instanceFloatArray[base + 1] = p.y
            instanceFloatArray[base + 2] = p.z
            instanceFloatArray[base + 3] = p.rotY
            instanceFloatArray[base + 4] = p.scaleX
            instanceFloatArray[base + 5] = p.scaleY
            instanceFloatArray[base + 6] = p.scaleZ
            instanceFloatArray[base + 7] = p.r
            instanceFloatArray[base + 8] = p.g
            instanceFloatArray[base + 9] = p.b
            count++
        }
        if (count == 0) return

        instanceBuf.clear()
        instanceBuf.put(instanceFloatArray, 0, count * 10)
        instanceBuf.position(0)

        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 10 * 4, instanceBuf, GLES30.GL_STREAM_DRAW)

        val stride = 10 * 4
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glVertexAttribDivisor(3, 1)

        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 3, GLES30.GL_FLOAT, false, stride, 4 * 4)
        GLES30.glVertexAttribDivisor(4, 1)

        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0, count)

        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glBindVertexArray(0)
    }

    private fun worldTextureForMaterial(materialId: Int): Pair<Int, Float> = when (materialId) {
        MaterialIds.MAT_CONCRETE -> worldTextures.concreteTex to 0.15f
        MaterialIds.MAT_BRICK_WALL -> worldTextures.brickTex to 0.26f
        MaterialIds.MAT_WOOD_CRATE -> worldTextures.woodCrateTex to 0.72f
        MaterialIds.MAT_CONTAINER -> worldTextures.containerTex to 0.30f
        MaterialIds.MAT_ASPHALT -> worldTextures.asphaltTex to 0.20f
        MaterialIds.MAT_ROOF_SHINGLE -> worldTextures.roofShingleTex to 0.34f
        else -> 0 to 0f
    }

    private fun bindLightingUniforms(
        program: Int,
        sunDir: FloatArray,
        flashlightFlag: Float,
        shadowFlag: Float,
        shadowMapActive: Float,
        drawDist: Float
    ) {
        val tod = engine.timeOfDay
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uSunDir"), 1, sunDir, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uSunColor"), 1, tod.sunColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uAmbient"), tod.ambientStrength)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uFogColor"), 1, tod.fogColor, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFogMaxDist"), drawDist)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uCamFwd"), camFwdX, camFwdY, camFwdZ)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFlashlightOn"), flashlightFlag)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uShadowsEnabled"), shadowFlag)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uRimColor"), 1, tod.skyHorizon, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uRimStrength"), 0.22f)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uAlbedoTex"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uUseTex"), 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uWorldTexScale"), 0f)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "uLightViewProj"), 1, false, lightViewProjMat, 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uShadowMap"), 1)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uShadowMapActive"), shadowMapActive)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uWetness"), engine.weatherWetness)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFogDensity"), engine.weatherFogDensity)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uOvercast"), engine.weatherOvercast)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uLightningFlash"), engine.lightningFlashAlpha)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uHdrOutput"), if (postPipeline.isReady) 1f else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uHdrScale"), postPipeline.hdrScale)
    }

    private fun drawLitMesh(
        mesh: GpuMesh,
        model: FloatArray,
        r: Float, g: Float, b: Float,
        useOverride: Float,
        materialId: Int = MaterialIds.MAT_DEFAULT,
        texId: Int = 0,
        worldTexScale: Float = 0f
    ) {
        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, model, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uMVP"), 1, false, mvpMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uModel"), 1, false, model, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uColorOverride"), r, g, b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseOverride"), useOverride)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(litProgram, "uMaterialId"), materialId)
        if (texId != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseTex"), 1f)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uWorldTexScale"), worldTexScale)
        } else {
            GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseTex"), 0f)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uWorldTexScale"), 0f)
        }
        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun drawFxMesh(mesh: GpuMesh, model: FloatArray, r: Float, g: Float, b: Float, a: Float, mode: Int) {
        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, model, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(fxProgram, "uMVP"), 1, false, mvpMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(fxProgram, "uModel"), 1, false, model, 0)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(fxProgram, "uColor"), r, g, b, a)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(fxProgram, "uMode"), mode)
        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun drawInstancedProps(mesh: GpuMesh, instVbo: Int, props: List<InstancedProp>, maxDist: Float, density: Float) {
        val maxDistSq = maxDist * maxDist
        val strideStep = if (density < 0.6f) 2 else 1
        var count = 0
        var idx = 0
        while (idx < props.size && count < maxInstances) {
            val p = props[idx]
            idx += strideStep
            if (!isInFrustumAndRange(p.x, p.z, maxDistSq, 8f)) continue
            val base = count * 10
            instanceFloatArray[base] = p.x
            instanceFloatArray[base + 1] = p.y
            instanceFloatArray[base + 2] = p.z
            instanceFloatArray[base + 3] = p.rotY
            instanceFloatArray[base + 4] = p.scaleX
            instanceFloatArray[base + 5] = p.scaleY
            instanceFloatArray[base + 6] = p.scaleZ
            instanceFloatArray[base + 7] = p.r
            instanceFloatArray[base + 8] = p.g
            instanceFloatArray[base + 9] = p.b
            count++
        }
        if (count == 0) return

        instanceBuf.clear()
        instanceBuf.put(instanceFloatArray, 0, count * 10)
        instanceBuf.position(0)

        GLES30.glBindVertexArray(mesh.vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 10 * 4, instanceBuf, GLES30.GL_STREAM_DRAW)

        val stride = 10 * 4
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glVertexAttribDivisor(3, 1)

        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 3, GLES30.GL_FLOAT, false, stride, 4 * 4)
        GLES30.glVertexAttribDivisor(4, 1)

        GLES30.glEnableVertexAttribArray(5)
        GLES30.glVertexAttribPointer(5, 3, GLES30.GL_FLOAT, false, stride, 7 * 4)
        GLES30.glVertexAttribDivisor(5, 1)

        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0, count)

        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glDisableVertexAttribArray(5)
        GLES30.glBindVertexArray(0)
    }

    /** Populates a lush, deterministic, camera-relative field of swaying 3D grass clumps around the operative. */
    private fun drawDynamicLocalGrass(drawDist: Float, density: Float) {
        val step = if (density < 0.6f) 2.9f else 2.25f
        val radius = minOf(drawDist * 0.24f, 44f)
        val radiusSq = radius * radius
        val cellRad = (radius / step).toInt()
        val cxCell = floor(camX / step).toInt()
        val czCell = floor(camZ / step).toInt()

        val terrain = engine.world.terrain
        val roads = engine.world.roadNetwork
        val footprints = engine.world.buildingFootprints

        var count = 0
        for (gz in (czCell - cellRad)..(czCell + cellRad)) {
            if (count >= maxInstances) break
            for (gx in (cxCell - cellRad)..(cxCell + cellRad)) {
                if (count >= maxInstances) break
                val h = (gx * 374761393) xor (gz * 668265263) xor (gx * gz * 1274126177)
                val h1 = ((h ushr 0) and 0xFF) / 255f
                val h2 = ((h ushr 8) and 0xFF) / 255f
                val h3 = ((h ushr 16) and 0xFF) / 255f
                val h4 = ((h ushr 24) and 0xFF) / 255f

                val wx = (gx + 0.12f + h1 * 0.76f) * step
                val wz = (gz + 0.12f + h2 * 0.76f) * step
                if (!isInFrustumAndRange(wx, wz, radiusSq, 2.5f)) continue
                if (roads.isInsideDowntown(wx, wz)) continue

                val (rd, rh) = roads.distanceToNearestRoad(wx, wz)
                if (rd < rh + 2.6f) continue

                val wy = terrain.getHeight(wx, wz)
                if (wy < 1.55f) continue

                val biome = terrain.getBiome(wx, wz)
                if (biome == Biome.SNOW) continue
                if (biome == Biome.DESERT && h3 > 0.24f) continue

                // Skip steep bare granite cliffs
                val hx = terrain.getHeight(wx + 1.4f, wz)
                val hz = terrain.getHeight(wx, wz + 1.4f)
                if (abs(hx - wy) > 0.80f || abs(hz - wy) > 0.80f) continue

                // Skip interior building footprints so grass never clips through floors
                var insideBldg = false
                for (bi in 0 until footprints.size) {
                    val fp = footprints[bi]
                    if (wx >= fp.minX - 0.8f && wx <= fp.maxX + 0.8f && wz >= fp.minZ - 0.8f && wz <= fp.maxZ + 0.8f) {
                        insideBldg = true
                        break
                    }
                }
                if (insideBldg) continue

                val dx = wx - camX; val dz = wz - camZ
                val distFrac = (sqrt(dx * dx + dz * dz) / radius).coerceIn(0f, 1f)
                val fadeScale = (1f - ((distFrac - 0.72f) / 0.28f).coerceIn(0f, 1f))
                val sc = (0.78f + h3 * 0.68f) * fadeScale
                if (sc < 0.12f) continue

                val (gr, gg, gb) = when (biome) {
                    Biome.DESERT -> Triple(0.45f + h4 * 0.08f, 0.40f + h3 * 0.06f, 0.20f)
                    Biome.SWAMP -> Triple(0.20f + h4 * 0.06f, 0.30f + h3 * 0.07f, 0.14f)
                    else -> Triple(0.22f + h4 * 0.10f, 0.36f + h3 * 0.11f, 0.14f + h4 * 0.04f)
                }

                val base = count * 10
                instanceFloatArray[base] = wx
                instanceFloatArray[base + 1] = wy - 0.05f
                instanceFloatArray[base + 2] = wz
                instanceFloatArray[base + 3] = h4 * 6.283185f
                instanceFloatArray[base + 4] = sc * 1.18f
                instanceFloatArray[base + 5] = sc * 0.82f
                instanceFloatArray[base + 6] = sc * 1.18f
                instanceFloatArray[base + 7] = gr
                instanceFloatArray[base + 8] = gg
                instanceFloatArray[base + 9] = gb
                count++
            }
        }
        if (count == 0) return

        instanceBuf.clear()
        instanceBuf.put(instanceFloatArray, 0, count * 10)
        instanceBuf.position(0)

        GLES30.glBindVertexArray(grassTuftMesh.vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, grassInstVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 10 * 4, instanceBuf, GLES30.GL_STREAM_DRAW)

        val stride = 10 * 4
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glVertexAttribDivisor(3, 1)

        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 3, GLES30.GL_FLOAT, false, stride, 4 * 4)
        GLES30.glVertexAttribDivisor(4, 1)

        GLES30.glEnableVertexAttribArray(5)
        GLES30.glVertexAttribPointer(5, 3, GLES30.GL_FLOAT, false, stride, 7 * 4)
        GLES30.glVertexAttribDivisor(5, 1)

        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, grassTuftMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0, count)

        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glDisableVertexAttribArray(5)
        GLES30.glBindVertexArray(0)
    }

    private fun isInFrustumAndRange(x: Float, z: Float, maxDistSq: Float, pad: Float): Boolean {
        val dx = x - camX
        val dz = z - camZ
        val dSq = dx * dx + dz * dz
        if (dSq > maxDistSq) return false
        if (dSq < pad * pad) return true
        val dot = dx * camFwdX + dz * camFwdZ
        return dot > -pad * 1.5f
    }

    private fun projectDamageNumbers(): List<ScreenDamageNumber> {
        val list = ArrayList<ScreenDamageNumber>(12)
        val nums = engine.pools.damageNumbers
        for (i in nums.indices) {
            val d = nums[i]
            if (!d.active) continue
            projVec[0] = d.worldX; projVec[1] = d.worldY; projVec[2] = d.worldZ; projVec[3] = 1f
            Matrix.multiplyMV(projVec, 0, viewProjMat, 0, projVec, 0)
            if (projVec[3] > 0.1f) {
                val ndcX = projVec[0] / projVec[3]
                val ndcY = projVec[1] / projVec[3]
                if (ndcX in -1f..1f && ndcY in -1f..1f) {
                    list.add(
                        ScreenDamageNumber(
                            id = i,
                            normX = (ndcX + 1f) * 0.5f,
                            normY = (1f - ndcY) * 0.5f,
                            amount = d.amount,
                            isHeadshot = d.isHeadshot,
                            isShield = d.isShield,
                            alpha = (d.life / d.maxLife).coerceIn(0f, 1f)
                        )
                    )
                }
            }
        }
        return list
    }
}
