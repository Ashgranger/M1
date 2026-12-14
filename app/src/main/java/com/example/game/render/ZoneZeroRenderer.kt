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
import com.example.game.entities.VehicleEntity
import com.example.game.entities.VehicleType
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
import kotlin.math.max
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
    private val maxInstances = 2000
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
            treeTrunkMesh = MeshFactory.createTreeTrunkMesh(12, 7)
            treeCanopyMesh = MeshFactory.createRealisticCanopyMesh(16)
            rockMesh = MeshFactory.createCraggyRockMesh(12, 16)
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
            val obsVehicle = if (obs.vehicleId >= 0) engine.world.vehicles.getOrNull(obs.vehicleId) else null

            val scopeMode = engine.hudSnapshot.scopeMode
            val targetFov = when (scopeMode) {
                ScopeMode.HOLO_1X, ScopeMode.SCOPE_2X, ScopeMode.SCOPE_4X, ScopeMode.SCOPE_8X -> scopeMode.fovDeg
                ScopeMode.NONE -> when {
                    obs.dropPhase == DropPhase.IN_PLANE -> 68f
                    obsVehicle != null -> {
                        val baseFov = when (obsVehicle.type) {
                            VehicleType.BUGGY -> 68f
                            VehicleType.SPEEDBOAT -> 70f
                            VehicleType.SUV -> 66f
                        }
                        baseFov + if (obsVehicle.isBoosting) 6.5f else 0f
                    }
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
                    obsVehicle != null -> {
                        val baseBack = when (obsVehicle.type) {
                            VehicleType.BUGGY -> 7.45f
                            VehicleType.SPEEDBOAT -> 9.65f
                            VehicleType.SUV -> 8.60f
                        }
                        baseBack + if (obsVehicle.isBoosting) 0.70f else 0f
                    }
                    obs.isAiming -> 1.95f
                    obs.isSprinting -> 3.95f
                    else -> 3.55f
                }
                val targetShoulder = if (obs.vehicleId >= 0 || obs.dropPhase != DropPhase.LANDED) 0f else if (obs.isAiming) 0.58f else 0.68f
                smoothBackDist += (targetBack - smoothBackDist) * (dt * 9f).coerceAtMost(1f)
                smoothShoulder += (targetShoulder - smoothShoulder) * (dt * 9f).coerceAtMost(1f)

                val shoulderWithBob = smoothShoulder + bobSide
                val vehicleCamLift = when (obsVehicle?.type) {
                    VehicleType.BUGGY -> 2.05f
                    VehicleType.SPEEDBOAT -> 2.75f
                    VehicleType.SUV -> 2.25f
                    null -> 0.36f
                }
                val targetCamX = anchorX - lookDx * smoothBackDist + rightX * shoulderWithBob
                val targetCamY = anchorY - lookDy * smoothBackDist + vehicleCamLift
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
                camZ = anchorZ + rayDz * ratio
                val minCamFloor = max(engine.world.terrain.getHeight(camX, camZ), WorldConfig.WATER_LEVEL + 0.15f) + 0.45f
                camY = (anchorY + rayDy * ratio + shakeY).coerceAtLeast(minCamFloor)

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

            // 2b-iii. Architectural Detail Props: Rooftop HVAC Fans, Elevator Penthouses, Aviation Beacons, Chimneys & Coastal Wooden Piers
            drawWorldDetailProps(maxBuildSq)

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

            // 2e. Detailed PBR Tactical Buggies, Assault Speedboats & Clear-Coat SUVs
            for (v in engine.world.vehicles) {
                if (v.exploded) continue
                if (!isInFrustumAndRange(v.x, v.z, maxBuildSq, 7f)) continue
                drawVehicle(v)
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
                    if (v.exploded || !isInFrustumAndRange(v.x, v.z, shadowRangeSq, 7f)) continue
                    val vYawDeg = Math.toDegrees(v.yaw.toDouble()).toFloat()
                    when (v.type) {
                        VehicleType.SPEEDBOAT -> drawContactShadow(v.x, WorldConfig.WATER_LEVEL + 0.04f, v.z, 2.75f, 6.20f, vYawDeg, 0.38f)
                        VehicleType.BUGGY -> drawContactShadow(v.x, v.y + 0.08f, v.z, 2.75f, 4.45f, vYawDeg, 0.64f)
                        VehicleType.SUV -> drawContactShadow(v.x, v.y + 0.08f, v.z, 3.35f, 5.85f, vYawDeg, 0.66f)
                    }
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

            // 4f. Volumetric-Style Smoke Clouds, Airdrop Crimson Signal Smoke Flares & Impact Debris Particles
            for (d in engine.airdrops) {
                if (!d.landed || d.looted) continue
                if (!isInFrustumAndRange(d.x, d.z, (quality.drawDistance * 0.95f).let { it * it }, 18f)) continue
                // Tall rising billowing red signal flare column visible across the island
                for (puff in 0 until 8) {
                    val phase = (elapsedSec * 0.48f + puff * 0.125f) % 1.0f
                    val py = d.y + 2.1f + phase * 34f
                    val driftX = sin(elapsedSec * 0.85f + puff * 1.1f) * (0.4f + phase * 3.8f) + engine.weatherWindStrength * phase * 11f
                    val driftZ = cos(elapsedSec * 0.65f + puff * 0.9f) * (0.3f + phase * 2.6f)
                    val puffRad = 0.65f + phase * 3.1f
                    val puffAlpha = (sin(phase * 3.14159f) * 0.56f).coerceIn(0f, 0.58f)
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, d.x + driftX, py, d.z + driftZ)
                    Matrix.scaleM(modelMat, 0, puffRad, puffRad * 1.35f, puffRad)
                    drawFxMesh(sphereMesh, modelMat, 0.92f, 0.14f, 0.12f, puffAlpha, mode = 0)
                }
            }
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
                // Contoured tactical Kevlar plate carrier resting on ground
                part(soldierMeshes.plateCarrier, 0f, 0.16f, 0f, 0.44f, 0.34f, 0.36f, 0.22f, 0.25f, 0.21f, MaterialIds.MAT_CLOTH)
            }
            LootKind.BACKPACK -> {
                // Sculpted tactical field rucksack
                part(soldierMeshes.backpack, 0f, 0.18f, 0f, 0.44f, 0.34f, 0.46f, 0.34f, 0.30f, 0.22f, MaterialIds.MAT_CLOTH)
            }
            LootKind.GRENADE -> {
                part(oilDrumMesh, 0f, 0.14f, 0f, 0.18f, 0.26f, 0.18f, 0.24f, 0.32f, 0.20f, MaterialIds.MAT_GUNMETAL)
            }
            LootKind.ATTACHMENT -> {
                part(limbMesh, 0f, 0.10f, 0f, 0.14f, 0.42f, 0.14f, 0.16f, 0.17f, 0.20f, MaterialIds.MAT_GUNMETAL)
            }
        }
    }

    /** Renders high-detail architectural & coastal world props (HVAC fans, penthouses, aviation masts, chimneys, wooden piers). */
    private fun drawWorldDetailProps(maxBuildSq: Float) {
        val props = engine.world.detailProps
        for (i in 0 until props.size) {
            val p = props[i]
            if (!isInFrustumAndRange(p.x, p.z, maxBuildSq, 18f)) continue
            val yawDeg = Math.toDegrees(p.rotY.toDouble()).toFloat()
            when (p.kind) {
                0 -> {
                    // Rooftop HVAC unit: galvanized fan shroud + recessed dark exhaust impeller cylinder
                    if (p.sy > 0.6f) {
                        Matrix.setIdentityM(modelMat, 0)
                        Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                        Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
                        drawLitMesh(soldierMeshes.beveledBox, modelMat, 0.42f, 0.45f, 0.48f, 1f, materialId = MaterialIds.MAT_GUNMETAL)
                    }
                    val fanTopY = if (p.sy > 0.6f) p.y + p.sy * 0.5f + 0.12f else p.y + 0.12f
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x - p.sx * 0.20f, fanTopY, p.z)
                    Matrix.scaleM(modelMat, 0, p.sz * 0.48f, 0.24f, p.sz * 0.48f)
                    drawLitMesh(limbMesh, modelMat, 0.16f, 0.18f, 0.20f, 1f, materialId = MaterialIds.MAT_GUNMETAL)
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x + p.sx * 0.22f, fanTopY, p.z)
                    Matrix.scaleM(modelMat, 0, p.sz * 0.44f, 0.24f, p.sz * 0.44f)
                    drawLitMesh(limbMesh, modelMat, 0.16f, 0.18f, 0.20f, 1f, materialId = MaterialIds.MAT_GUNMETAL)
                }
                1 -> {
                    // Rooftop concrete elevator penthouse + dark steel roof access door
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                    Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
                    drawLitMesh(cubeMesh, modelMat, 0.54f, 0.53f, 0.50f, 1f, materialId = MaterialIds.MAT_CONCRETE, texId = worldTextures.concreteTex, worldTexScale = 0.16f)
                    // Overhanging cornice roof cap
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y + p.sy * 0.5f + 0.12f, p.z)
                    Matrix.scaleM(modelMat, 0, p.sx + 0.35f, 0.24f, p.sz + 0.35f)
                    drawLitMesh(soldierMeshes.beveledBox, modelMat, 0.38f, 0.39f, 0.40f, 1f, materialId = MaterialIds.MAT_CONCRETE)
                    // Dark steel roof maintenance door
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y - p.sy * 0.5f + 1.15f, p.z - p.sz * 0.5f - 0.04f)
                    Matrix.scaleM(modelMat, 0, 1.15f, 2.25f, 0.10f)
                    drawLitMesh(soldierMeshes.beveledBox, modelMat, 0.20f, 0.22f, 0.24f, 1f, materialId = MaterialIds.MAT_GUNMETAL)
                }
                2 -> {
                    // Tall steel aviation radio mast + cross-arms + pulsing HDR crimson aviation beacon
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y + p.sy * 0.5f, p.z)
                    Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
                    drawLitMesh(limbMesh, modelMat, 0.26f, 0.28f, 0.31f, 1f, materialId = MaterialIds.MAT_GUNMETAL)
                    // Twin microwave dish / cross-arm struts
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y + p.sy * 0.72f, p.z)
                    Matrix.rotateM(modelMat, 0, 90f, 0f, 0f, 1f)
                    Matrix.scaleM(modelMat, 0, 0.14f, 2.4f, 0.14f)
                    drawLitMesh(limbMesh, modelMat, 0.30f, 0.32f, 0.34f, 1f, materialId = MaterialIds.MAT_GUNMETAL)
                    // Blinking red aviation warning beacon at tip (catches HDR bloom!)
                    val blink = 0.38f + 0.62f * max(0f, sin(elapsedSec * 3.2f + i * 1.7f))
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y + p.sy + 0.18f, p.z)
                    Matrix.scaleM(modelMat, 0, 0.42f, 0.42f, 0.42f)
                    drawLitMesh(sphereMesh, modelMat, 1.0f * blink, 0.10f * blink, 0.08f * blink, 1f, materialId = MaterialIds.MAT_VISOR_GLASS)
                }
                3 -> {
                    // Outskirts brick house chimney shaft + stone coping cap + dark ceramic flue
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                    Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
                    drawLitMesh(cubeMesh, modelMat, 0.54f, 0.28f, 0.22f, 1f, materialId = MaterialIds.MAT_BRICK_WALL, texId = worldTextures.brickTex, worldTexScale = 0.32f)
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y + p.sy * 0.5f + 0.10f, p.z)
                    Matrix.scaleM(modelMat, 0, p.sx + 0.22f, 0.20f, p.sz + 0.22f)
                    drawLitMesh(soldierMeshes.beveledBox, modelMat, 0.56f, 0.54f, 0.50f, 1f, materialId = MaterialIds.MAT_CONCRETE)
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y + p.sy * 0.5f + 0.34f, p.z)
                    Matrix.scaleM(modelMat, 0, 0.34f, 0.32f, 0.34f)
                    drawLitMesh(limbMesh, modelMat, 0.22f, 0.20f, 0.19f, 1f, materialId = MaterialIds.MAT_CONCRETE)
                }
                4 -> {
                    // Coastal weathered timber dock pier deck
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                    Matrix.rotateM(modelMat, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
                    drawLitMesh(soldierMeshes.beveledBox, modelMat, 0.44f, 0.33f, 0.22f, 1f, materialId = MaterialIds.MAT_WOOD_CRATE, texId = worldTextures.woodCrateTex, worldTexScale = 0.55f)
                }
                5 -> {
                    // Barnacle-stained cylindrical timber dock piling + rope mooring cap
                    Matrix.setIdentityM(modelMat, 0)
                    Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                    Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
                    drawLitMesh(limbMesh, modelMat, 0.28f, 0.22f, 0.16f, 1f, materialId = MaterialIds.MAT_BARK)
                }
            }
        }
    }

    /** Dispatches 3D PBR vehicle rendering across Tactical Buggy, Assault Speedboat, and Tactical SUV. */
    private fun drawVehicle(v: VehicleEntity) {
        when (v.type) {
            VehicleType.BUGGY -> drawTacticalBuggy(v)
            VehicleType.SPEEDBOAT -> drawSpeedboat(v)
            VehicleType.SUV -> drawTacticalSuv(v)
        }
    }

    /** Shared helper: renders a vehicle sub-part in full yaw/pitch/roll vehicle space with optional local steer/spin rotation. */
    private fun drawVehiclePart(
        v: VehicleEntity,
        mesh: GpuMesh,
        ox: Float, oy: Float, oz: Float,
        sx: Float, sy: Float, sz: Float,
        rotX: Float = 0f, rotY: Float = 0f, rotZ: Float = 0f,
        r: Float, g: Float, b: Float,
        matId: Int
    ) {
        val yawDeg = Math.toDegrees(v.yaw.toDouble()).toFloat()
        val pitchDeg = Math.toDegrees(v.pitch.toDouble()).toFloat()
        val rollDeg = Math.toDegrees(v.roll.toDouble()).toFloat()
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, v.x, v.y, v.z)
        Matrix.rotateM(modelMat, 0, yawDeg, 0f, 1f, 0f)
        if (pitchDeg != 0f) Matrix.rotateM(modelMat, 0, -pitchDeg, 1f, 0f, 0f)
        if (rollDeg != 0f) Matrix.rotateM(modelMat, 0, rollDeg, 0f, 0f, 1f)
        Matrix.translateM(modelMat, 0, ox, oy, oz)
        if (rotY != 0f) Matrix.rotateM(modelMat, 0, rotY, 0f, 1f, 0f)
        if (rotX != 0f) Matrix.rotateM(modelMat, 0, rotX, 1f, 0f, 0f)
        if (rotZ != 0f) Matrix.rotateM(modelMat, 0, rotZ, 0f, 0f, 1f)
        Matrix.scaleM(modelMat, 0, sx, sy, sz)
        drawLitMesh(mesh, modelMat, r, g, b, 1f, materialId = matId)
    }

    /** Renders a sculpted seated helmeted operative wearing contoured plate armor inside open-cockpit buggies and speedboats. */
    private fun drawSeatedDriver(v: VehicleEntity, seatX: Float, seatY: Float, seatZ: Float) {
        if (v.driverId < 0) return
        val steerLean = v.steerAngle * 14f
        // Sculpted athletic torso + contoured plate carrier vest
        drawVehiclePart(v, soldierMeshes.torso, seatX, seatY + 0.32f, seatZ, 0.44f, 0.56f, 0.28f, rotX = -6f, rotZ = -steerLean * 0.4f, r = 0.25f, g = 0.27f, b = 0.23f, matId = MaterialIds.MAT_CLOTH)
        drawVehiclePart(v, soldierMeshes.plateCarrier, seatX, seatY + 0.34f, seatZ + 0.01f, 0.46f, 0.44f, 0.31f, rotX = -6f, rotZ = -steerLean * 0.4f, r = 0.20f, g = 0.23f, b = 0.19f, matId = MaterialIds.MAT_CLOTH)
        // Tactical helmet + tinted visor
        drawVehiclePart(v, soldierMeshes.head, seatX, seatY + 0.72f, seatZ + 0.02f, 0.23f, 0.25f, 0.24f, r = 0.74f, g = 0.58f, b = 0.47f, matId = MaterialIds.MAT_SKIN)
        drawVehiclePart(v, soldierMeshes.altynHelmet, seatX, seatY + 0.75f, seatZ + 0.01f, 0.28f, 0.28f, 0.29f, r = 0.20f, g = 0.22f, b = 0.19f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.altynVisor, seatX, seatY + 0.72f, seatZ + 0.13f, 0.24f, 0.14f, 0.12f, r = 0.08f, g = 0.14f, b = 0.20f, matId = MaterialIds.MAT_VISOR_GLASS)
        // Muscular arms + gloved hands reaching forward to steering wheel / helm
        drawVehiclePart(v, soldierMeshes.upperArm, seatX - 0.24f, seatY + 0.42f, seatZ + 0.22f, 0.12f, 0.42f, 0.12f, rotX = 66f, rotY = 14f, r = 0.25f, g = 0.27f, b = 0.23f, matId = MaterialIds.MAT_CLOTH)
        drawVehiclePart(v, soldierMeshes.upperArm, seatX + 0.24f, seatY + 0.42f, seatZ + 0.22f, 0.12f, 0.42f, 0.12f, rotX = 66f, rotY = -14f, r = 0.25f, g = 0.27f, b = 0.23f, matId = MaterialIds.MAT_CLOTH)
    }

    /** High-Detail Off-Road Tactical Buggy: tubular roll cage, exposed suspension, oversized knobby steerable tires, rear turbo engine & open cockpit! */
    private fun drawTacticalBuggy(v: VehicleEntity) {
        val rgb = v.colorRgb
        val steerDeg = Math.toDegrees(v.steerAngle.toDouble()).toFloat() * 34f
        val spinDeg = Math.toDegrees(v.wheelSpin.toDouble()).toFloat()

        // Armored skid-plate belly pan & low tubular chassis frame
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.48f, -0.05f, 1.48f, 0.24f, 3.35f, r = 0.13f, g = 0.14f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL)
        // Tapered clear-coat front rally nose cowling + side body panels
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.76f, 1.18f, 1.24f, 0.34f, 1.32f, rotX = 10f, r = rgb[0], g = rgb[1], b = rgb[2], matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.64f, 1.88f, 0.94f, 0.20f, 0.48f, rotX = 16f, r = rgb[0] * 0.94f, g = rgb[1] * 0.94f, b = rgb[2] * 0.94f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.76f, 0.72f, -0.05f, 0.18f, 0.34f, 1.85f, r = rgb[0] * 0.90f, g = rgb[1] * 0.90f, b = rgb[2] * 0.90f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.76f, 0.72f, -0.05f, 0.18f, 0.34f, 1.85f, r = rgb[0] * 0.90f, g = rgb[1] * 0.90f, b = rgb[2] * 0.90f, matId = MaterialIds.MAT_CAR_PAINT)
        // Front steel tubular brush-guard bumper + twin round rally LED headlights
        drawVehiclePart(v, limbMesh, 0f, 0.56f, 2.08f, 0.10f, 1.38f, 0.10f, rotZ = 90f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, -0.44f, 0.78f, 1.94f, 0.24f, 0.14f, 0.24f, rotX = 90f, r = 1.0f, g = 0.96f, b = 0.78f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, limbMesh, 0.44f, 0.78f, 1.94f, 0.24f, 0.14f, 0.24f, rotX = 90f, r = 1.0f, g = 0.96f, b = 0.78f, matId = MaterialIds.MAT_VISOR_GLASS)

        // Full Matte-Steel Tubular Roll Cage (A-pillars, roof rails, rear B/C diagonal struts, roof crossbars & LED lightbar)
        for (side in floatArrayOf(-0.62f, 0.62f)) {
            // Sloped A-pillar
            drawVehiclePart(v, limbMesh, side, 1.18f, 0.58f, 0.08f, 1.12f, 0.08f, rotX = -34f, r = 0.17f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
            // Horizontal roof rail
            drawVehiclePart(v, limbMesh, side, 1.62f, -0.34f, 0.08f, 1.38f, 0.08f, rotX = 90f, r = 0.17f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
            // Vertical B-pillar behind seats
            drawVehiclePart(v, limbMesh, side, 1.12f, -0.68f, 0.08f, 1.04f, 0.08f, rotX = 8f, r = 0.17f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
            // Rear sloping C-pillar brace over engine bay
            drawVehiclePart(v, limbMesh, side, 1.14f, -1.36f, 0.08f, 1.24f, 0.08f, rotX = 40f, r = 0.17f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
        }
        // Roof crossbars + tactical roof LED bar + low mesh wind-deflector visor
        drawVehiclePart(v, limbMesh, 0f, 1.62f, 0.26f, 0.08f, 1.32f, 0.08f, rotZ = 90f, r = 0.17f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, 0f, 1.62f, -0.96f, 0.08f, 1.32f, 0.08f, rotZ = 90f, r = 0.17f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.70f, 0.28f, 0.96f, 0.10f, 0.12f, r = 0.96f, g = 0.97f, b = 1.0f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.06f, 0.72f, 1.12f, 0.28f, 0.06f, rotX = -32f, r = 0.09f, g = 0.15f, b = 0.22f, matId = MaterialIds.MAT_VISOR_GLASS)

        // Open Cockpit Interior: dashboard, steering column/wheel, twin bucket seats & seated driver
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.92f, 0.56f, 1.16f, 0.24f, 0.34f, r = 0.12f, g = 0.13f, b = 0.15f, matId = MaterialIds.MAT_CAST_IRON)
        drawVehiclePart(v, limbMesh, -0.26f, 0.98f, 0.34f, 0.32f, 0.06f, 0.32f, rotX = 68f, r = 0.10f, g = 0.11f, b = 0.12f, matId = MaterialIds.MAT_DEFAULT)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.28f, 0.76f, -0.24f, 0.44f, 0.58f, 0.36f, rotX = -12f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_CLOTH)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.28f, 0.76f, -0.24f, 0.44f, 0.58f, 0.36f, rotX = -12f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_CLOTH)
        drawSeatedDriver(v, seatX = -0.28f, seatY = 0.64f, seatZ = -0.18f)

        // Exposed Rear Turbo Engine Block, Twin Exhaust Pipes, Brake Lights & Angled Spare Wheel
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.80f, -1.28f, 1.04f, 0.54f, 0.88f, r = 0.22f, g = 0.24f, b = 0.27f, matId = MaterialIds.MAT_CAST_IRON)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.08f, -1.24f, 0.72f, 0.16f, 0.62f, r = 0.72f, g = 0.75f, b = 0.78f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, 0f, 1.18f, -1.78f, 0.78f, 0.28f, 0.78f, rotX = 56f, r = 0.10f, g = 0.10f, b = 0.11f, matId = MaterialIds.MAT_DEFAULT)
        val exhaustR = if (v.isBoosting) 1.0f else 0.54f
        val exhaustG = if (v.isBoosting) 0.58f else 0.56f
        val exhaustB = if (v.isBoosting) 0.18f else 0.60f
        drawVehiclePart(v, limbMesh, -0.36f, 0.64f, -1.86f, 0.13f, 0.44f, 0.13f, rotX = 84f, r = exhaustR, g = exhaustG, b = exhaustB, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, 0.36f, 0.64f, -1.86f, 0.13f, 0.44f, 0.13f, rotX = 84f, r = exhaustR, g = exhaustG, b = exhaustB, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.58f, 0.84f, -1.74f, 0.24f, 0.12f, 0.08f, r = 0.95f, g = 0.16f, b = 0.12f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.58f, 0.84f, -1.74f, 0.24f, 0.12f, 0.08f, r = 0.95f, g = 0.16f, b = 0.12f, matId = MaterialIds.MAT_VISOR_GLASS)

        // Exposed Double-Wishbone Suspension Arms, Amber Coilover Shocks & 4 Oversized Knobby Off-Road Wheels
        val wheelCoords = listOf(
            Triple(-1.08f, 1.34f, true),
            Triple(1.08f, 1.34f, true),
            Triple(-1.14f, -1.32f, false),
            Triple(1.14f, -1.32f, false)
        )
        for ((wx, wz, isFront) in wheelCoords) {
            val sideSign = if (wx < 0f) -1f else 1f
            // Wishbone arm + bright coilover shock absorber
            drawVehiclePart(v, cubeMesh, sideSign * 0.72f, 0.48f, wz, 0.66f, 0.07f, 0.14f, r = 0.18f, g = 0.19f, b = 0.21f, matId = MaterialIds.MAT_GUNMETAL)
            drawVehiclePart(v, limbMesh, sideSign * 0.76f, 0.74f, wz, 0.09f, 0.48f, 0.09f, rotZ = sideSign * 22f, r = 0.92f, g = 0.62f, b = 0.12f, matId = MaterialIds.MAT_CAR_PAINT)

            val tireDia = if (isFront) 0.88f else 0.98f
            val tireW = if (isFront) 0.40f else 0.48f
            val tireY = tireDia * 0.5f
            val wyRot = if (isFront) steerDeg else 0f
            // Knobby rubber tire + deep-dish alloy rim + cross spoke bar (shows wheel rotation!)
            drawVehiclePart(v, limbMesh, wx, tireY, wz, tireDia, tireW, tireDia, rotX = spinDeg, rotY = wyRot, rotZ = 90f, r = 0.09f, g = 0.09f, b = 0.10f, matId = MaterialIds.MAT_DEFAULT)
            drawVehiclePart(v, limbMesh, wx + sideSign * 0.05f, tireY, wz, tireDia * 0.54f, tireW * 0.92f, tireDia * 0.54f, rotX = spinDeg, rotY = wyRot, rotZ = 90f, r = 0.66f, g = 0.69f, b = 0.74f, matId = MaterialIds.MAT_GUNMETAL)
            drawVehiclePart(v, cubeMesh, wx + sideSign * (tireW * 0.51f), tireY, wz, 0.04f, tireDia * 0.44f, 0.10f, rotX = spinDeg, rotY = wyRot, r = 0.18f, g = 0.20f, b = 0.23f, matId = MaterialIds.MAT_GUNMETAL)
        }
    }

    /** High-Detail Offshore Assault Speedboat: sleek pointed fiberglass V-hull, SSR marine windscreen, helm console, nav lights & pivoting twin outboards! */
    private fun drawSpeedboat(v: VehicleEntity) {
        val rgb = v.colorRgb
        val rudderDeg = -Math.toDegrees(v.steerAngle.toDouble()).toFloat() * 32f

        // Deep-V Lower Chine Hull (dark marine navy/charcoal bottom + tapered pointed bow sections)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.20f, -0.35f, 2.04f, 0.46f, 3.85f, r = 0.10f, g = 0.14f, b = 0.20f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.24f, 1.75f, 1.48f, 0.42f, 1.35f, rotX = -5f, r = 0.10f, g = 0.14f, b = 0.20f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.30f, 2.58f, 0.84f, 0.36f, 0.96f, rotX = -8f, r = 0.10f, g = 0.14f, b = 0.20f, matId = MaterialIds.MAT_CAR_PAINT)

        // Glossy Clear-Coat Upper Fiberglass Hull + Racing Accent Stripe + Pointed Foredeck
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.56f, -0.30f, 2.26f, 0.44f, 4.10f, r = rgb[0], g = rgb[1], b = rgb[2], matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.62f, 1.90f, 1.66f, 0.40f, 1.45f, rotX = -3f, r = rgb[0], g = rgb[1], b = rgb[2], matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.66f, 2.82f, 0.92f, 0.30f, 0.92f, rotX = -6f, r = rgb[0], g = rgb[1], b = rgb[2], matId = MaterialIds.MAT_CAR_PAINT)
        // High-contrast tactical sheer stripe + black rub-rail along gunwales
        drawVehiclePart(v, cubeMesh, 0f, 0.64f, -0.10f, 2.30f, 0.10f, 4.00f, r = 0.92f, g = 0.26f, b = 0.16f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, cubeMesh, 0f, 0.78f, -0.25f, 2.32f, 0.08f, 4.12f, r = 0.10f, g = 0.11f, b = 0.12f, matId = MaterialIds.MAT_DEFAULT)

        // Recessed Non-Slip Marine Cockpit Deck + Raised Gunwale Coamings
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.74f, -0.58f, 1.76f, 0.12f, 2.88f, r = 0.24f, g = 0.27f, b = 0.30f, matId = MaterialIds.MAT_ASPHALT)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.96f, 0.88f, -0.52f, 0.22f, 0.24f, 3.05f, r = rgb[0] * 0.95f, g = rgb[1] * 0.95f, b = rgb[2] * 0.95f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.96f, 0.88f, -0.52f, 0.22f, 0.24f, 3.05f, r = rgb[0] * 0.95f, g = rgb[1] * 0.95f, b = rgb[2] * 0.95f, matId = MaterialIds.MAT_CAR_PAINT)

        // Swept Wrap-Around Tinted SSR Marine Windscreen + Brushed Aluminum Frame
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.12f, 0.90f, 1.88f, 0.56f, 0.12f, rotX = -38f, r = 0.05f, g = 0.12f, b = 0.20f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.92f, 1.10f, 0.42f, 0.10f, 0.42f, 0.96f, rotX = -10f, r = 0.05f, g = 0.12f, b = 0.20f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.92f, 1.10f, 0.42f, 0.10f, 0.42f, 0.96f, rotX = -10f, r = 0.05f, g = 0.12f, b = 0.20f, matId = MaterialIds.MAT_VISOR_GLASS)

        // Center Helm Console, Marine Wheel, Radar/GPS Glow Screen, Seats & Seated Pilot
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.98f, 0.48f, 1.44f, 0.44f, 0.54f, r = 0.16f, g = 0.18f, b = 0.21f, matId = MaterialIds.MAT_CAST_IRON)
        drawVehiclePart(v, cubeMesh, -0.26f, 1.10f, 0.22f, 0.36f, 0.20f, 0.06f, rotX = -20f, r = 0.12f, g = 0.82f, b = 0.95f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, limbMesh, 0.26f, 1.06f, 0.14f, 0.36f, 0.06f, 0.36f, rotX = 64f, r = 0.62f, g = 0.66f, b = 0.72f, matId = MaterialIds.MAT_GUNMETAL)
        // Padded Helm Bolster Bench + Stern Passenger Bench
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.96f, -0.54f, 1.48f, 0.44f, 0.50f, r = 0.18f, g = 0.20f, b = 0.24f, matId = MaterialIds.MAT_CLOTH)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.94f, -1.62f, 1.56f, 0.38f, 0.56f, r = 0.18f, g = 0.20f, b = 0.24f, matId = MaterialIds.MAT_CLOTH)
        drawSeatedDriver(v, seatX = 0.26f, seatY = 0.76f, seatZ = -0.44f)

        // Stainless Bow Rails, Tactical Searchlight, Port (Red) / Starboard (Green) Nav Lights & Stern Radar Arch
        drawVehiclePart(v, limbMesh, -0.62f, 0.92f, 2.02f, 0.05f, 1.24f, 0.05f, rotX = 86f, rotY = 18f, r = 0.74f, g = 0.78f, b = 0.82f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, 0.62f, 0.92f, 2.02f, 0.05f, 1.24f, 0.05f, rotX = 86f, rotY = -18f, r = 0.74f, g = 0.78f, b = 0.82f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.90f, 2.74f, 0.26f, 0.18f, 0.22f, r = 1.0f, g = 0.97f, b = 0.84f, matId = MaterialIds.MAT_VISOR_GLASS)
        // Port (red) and Starboard (green) marine navigation lamps
        drawVehiclePart(v, sphereMesh, -0.98f, 0.96f, 1.12f, 0.13f, 0.13f, 0.16f, r = 1.0f, g = 0.16f, b = 0.14f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, sphereMesh, 0.98f, 0.96f, 1.12f, 0.13f, 0.13f, 0.16f, r = 0.12f, g = 0.96f, b = 0.34f, matId = MaterialIds.MAT_VISOR_GLASS)
        // Rear Tactical Radar Arch
        drawVehiclePart(v, limbMesh, -0.94f, 1.44f, -1.35f, 0.09f, 1.12f, 0.09f, rotX = -16f, r = 0.22f, g = 0.24f, b = 0.28f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, 0.94f, 1.44f, -1.35f, 0.09f, 1.12f, 0.09f, rotX = -16f, r = 0.22f, g = 0.24f, b = 0.28f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.96f, -1.52f, 1.98f, 0.12f, 0.22f, r = 0.22f, g = 0.24f, b = 0.28f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, limbMesh, 0f, 2.12f, -1.52f, 0.42f, 0.16f, 0.42f, r = 0.90f, g = 0.92f, b = 0.95f, matId = MaterialIds.MAT_CAR_PAINT)

        // Twin Stern Pivoting Outboard Motors (turn with steering & show wake thrust glow when boosting)
        for (ox in floatArrayOf(-0.46f, 0.46f)) {
            drawVehiclePart(v, soldierMeshes.beveledBox, ox, 0.92f, -2.52f, 0.36f, 0.56f, 0.62f, rotY = rudderDeg, r = 0.11f, g = 0.12f, b = 0.14f, matId = MaterialIds.MAT_CAR_PAINT)
            drawVehiclePart(v, soldierMeshes.beveledBox, ox, 0.46f, -2.54f, 0.18f, 0.68f, 0.34f, rotY = rudderDeg, r = 0.16f, g = 0.18f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
            if (v.isBoosting) {
                drawVehiclePart(v, sphereMesh, ox, 0.22f, -2.92f, 0.34f, 0.26f, 0.72f, rotY = rudderDeg, r = 0.86f, g = 0.96f, b = 1.0f, matId = MaterialIds.MAT_VISOR_GLASS)
            }
        }
    }

    /** Detailed GTA/PUBG UAZ / Tactical SUV with dynamic suspension pitch/roll, steerable front wheels, roof rack & alloy rims! */
    private fun drawTacticalSuv(v: VehicleEntity) {
        val rgb = v.colorRgb
        val steerDeg = Math.toDegrees(v.steerAngle.toDouble()).toFloat() * 30f
        val spinDeg = Math.toDegrees(v.wheelSpin.toDouble()).toFloat()

        // Lower dark steel underbody skirt
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.58f, 0f, 2.12f, 0.34f, 4.38f, r = 0.12f, g = 0.13f, b = 0.14f, matId = MaterialIds.MAT_GUNMETAL)
        // Main clear-coat SUV chassis + sculpted front hood + cabin body
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.94f, 0f, 2.24f, 0.72f, 4.62f, r = rgb[0], g = rgb[1], b = rgb[2], matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.30f, 1.48f, 1.98f, 0.18f, 1.42f, rotX = 4f, r = rgb[0] * 1.03f, g = rgb[1] * 1.03f, b = rgb[2] * 1.03f, matId = MaterialIds.MAT_CAR_PAINT)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.66f, -0.38f, 1.96f, 0.78f, 2.48f, r = rgb[0] * 0.94f, g = rgb[1] * 0.94f, b = rgb[2] * 0.94f, matId = MaterialIds.MAT_CAR_PAINT)
        // Sloped front windshield glass + side cabin windows
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.60f, 0.88f, 1.82f, 0.62f, 0.14f, rotX = -24f, r = 0.07f, g = 0.12f, b = 0.18f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 1.64f, -0.44f, 2.01f, 0.48f, 2.16f, r = 0.08f, g = 0.13f, b = 0.18f, matId = MaterialIds.MAT_VISOR_GLASS)
        // Tactical steel roof cargo rack rails
        drawVehiclePart(v, cubeMesh, -0.84f, 2.08f, -0.44f, 0.08f, 0.12f, 2.08f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, cubeMesh, 0.84f, 2.08f, -0.44f, 0.08f, 0.12f, 2.08f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL)
        // Side mirrors
        drawVehiclePart(v, soldierMeshes.beveledBox, -1.20f, 1.38f, 0.72f, 0.22f, 0.16f, 0.14f, r = 0.12f, g = 0.13f, b = 0.14f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.beveledBox, 1.20f, 1.38f, 0.72f, 0.22f, 0.16f, 0.14f, r = 0.12f, g = 0.13f, b = 0.14f, matId = MaterialIds.MAT_GUNMETAL)
        // Front steel bullbar bumper, slatted radiator grille, headlights & rear taillights
        drawVehiclePart(v, soldierMeshes.beveledBox, 0f, 0.72f, 2.40f, 2.18f, 0.26f, 0.24f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, cubeMesh, 0f, 0.98f, 2.34f, 1.72f, 0.30f, 0.10f, r = 0.10f, g = 0.11f, b = 0.12f, matId = MaterialIds.MAT_GUNMETAL)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.78f, 0.98f, 2.36f, 0.34f, 0.20f, 0.08f, r = 1.0f, g = 0.96f, b = 0.78f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.78f, 0.98f, 2.36f, 0.34f, 0.20f, 0.08f, r = 1.0f, g = 0.96f, b = 0.78f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, -0.78f, 0.98f, -2.34f, 0.34f, 0.18f, 0.08f, r = 0.88f, g = 0.14f, b = 0.12f, matId = MaterialIds.MAT_VISOR_GLASS)
        drawVehiclePart(v, soldierMeshes.beveledBox, 0.78f, 0.98f, -2.34f, 0.34f, 0.18f, 0.08f, r = 0.88f, g = 0.14f, b = 0.12f, matId = MaterialIds.MAT_VISOR_GLASS)
        // Rear tailgate mounted spare wheel & chrome exhaust tailpipe
        drawVehiclePart(v, limbMesh, 0f, 1.12f, -2.40f, 0.80f, 0.28f, 0.80f, rotX = 90f, r = 0.11f, g = 0.11f, b = 0.12f, matId = MaterialIds.MAT_DEFAULT)
        drawVehiclePart(v, limbMesh, -0.68f, 0.46f, -2.38f, 0.12f, 0.38f, 0.12f, rotX = 90f, r = if (v.isBoosting) 1.0f else 0.56f, g = if (v.isBoosting) 0.56f else 0.58f, b = if (v.isBoosting) 0.18f else 0.62f, matId = MaterialIds.MAT_GUNMETAL)
        // 4 Deep-Tread Off-Road Tires + Brushed Alloy Hubcap Rims (front wheels steer!)
        for ((wx, wz, isFront) in listOf(Triple(-1.14f, 1.40f, true), Triple(1.14f, 1.40f, true), Triple(-1.14f, -1.40f, false), Triple(1.14f, -1.40f, false))) {
            val wyRot = if (isFront) steerDeg else 0f
            drawVehiclePart(v, limbMesh, wx, 0.46f, wz, 0.90f, 0.44f, 0.90f, rotX = spinDeg, rotY = wyRot, rotZ = 90f, r = 0.10f, g = 0.10f, b = 0.11f, matId = MaterialIds.MAT_DEFAULT)
            val rimX = wx + if (wx < 0f) -0.05f else 0.05f
            drawVehiclePart(v, limbMesh, rimX, 0.46f, wz, 0.50f, 0.40f, 0.50f, rotX = spinDeg, rotY = wyRot, rotZ = 90f, r = 0.64f, g = 0.67f, b = 0.72f, matId = MaterialIds.MAT_GUNMETAL)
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

        // Rooftop penthouses, chimneys & timber pier decks cast directional shadows
        for (i in 0 until engine.world.detailProps.size) {
            val p = engine.world.detailProps[i]
            if (p.kind != 1 && p.kind != 3 && p.kind != 4) continue
            val dx = p.x - snapX; val dz = p.z - snapZ
            if (dx * dx + dz * dz > maxShadowSq) continue
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
            if (p.rotY != 0f) Matrix.rotateM(modelMat, 0, Math.toDegrees(p.rotY.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(modelMat, 0, p.sx, p.sy, p.sz)
            drawShadowMesh(cubeMesh, modelMat)
        }

        // Vehicles cast accurate directional body shadows (Buggy, Speedboat, SUV)
        for (v in engine.world.vehicles) {
            if (v.exploded) continue
            val dx = v.x - snapX; val dz = v.z - snapZ
            if (dx * dx + dz * dz > maxShadowSq) continue
            Matrix.setIdentityM(modelMat, 0)
            when (v.type) {
                VehicleType.BUGGY -> {
                    Matrix.translateM(modelMat, 0, v.x, v.y + 0.86f, v.z)
                    Matrix.rotateM(modelMat, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
                    Matrix.scaleM(modelMat, 0, 1.95f, 1.32f, 3.85f)
                }
                VehicleType.SPEEDBOAT -> {
                    Matrix.translateM(modelMat, 0, v.x, v.y + 0.68f, v.z)
                    Matrix.rotateM(modelMat, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
                    Matrix.scaleM(modelMat, 0, 2.24f, 1.16f, 5.75f)
                }
                VehicleType.SUV -> {
                    Matrix.translateM(modelMat, 0, v.x, v.y + 1.05f, v.z)
                    Matrix.rotateM(modelMat, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
                    Matrix.scaleM(modelMat, 0, 2.24f, 1.58f, 4.62f)
                }
            }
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
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uTime"), elapsedSec)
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
        val step = if (density < 0.6f) 2.55f else 1.85f
        val radius = minOf(drawDist * 0.28f, 52f)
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
