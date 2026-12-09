package com.example.game.render

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.config.WorldConfig
import com.example.game.engine.MatchEngine
import com.example.game.engine.ScopeMode
import com.example.game.engine.ScreenDamageNumber
import com.example.game.entities.DropPhase
import com.example.game.entities.LootKind
import com.example.game.entities.WorldLootItem
import com.example.game.world.ColliderKind
import com.example.game.world.InstancedProp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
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
    private var skyProgram = 0
    private var fxProgram = 0

    private lateinit var terrainMesh: GpuMesh
    private lateinit var roadMesh: GpuMesh
    private lateinit var soldierMeshes: SoldierMeshes
    private lateinit var soldierTextures: SoldierTextures
    private lateinit var soldierRenderer: SoldierRenderer
    private lateinit var cubeMesh: GpuMesh
    private lateinit var sphereMesh: GpuMesh
    private lateinit var limbMesh: GpuMesh
    private lateinit var treeTrunkMesh: GpuMesh
    private lateinit var treeCanopyMesh: GpuMesh
    private lateinit var rockMesh: GpuMesh
    private lateinit var bushMesh: GpuMesh
    private lateinit var oilDrumMesh: GpuMesh
    private lateinit var groundQuadMesh: GpuMesh
    private lateinit var cylinderMesh: GpuMesh
    private lateinit var waterMesh: GpuMesh

    private var treeTrunkInstVbo = 0
    private var treeCanopyInstVbo = 0
    private var rockInstVbo = 0
    private val maxInstances = 720
    private val instanceFloatArray = FloatArray(maxInstances * 10)
    private val instanceBuf: FloatBuffer =
        ByteBuffer.allocateDirect(maxInstances * 10 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private val projMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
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

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glCullFace(GLES30.GL_BACK)

            litProgram = GlShaders.compileProgram(GlShaders.LIT_VERT, GlShaders.LIT_FRAG)
            instProgram = GlShaders.compileProgram(GlShaders.INSTANCED_VERT, GlShaders.LIT_FRAG)
            skyProgram = GlShaders.compileProgram(GlShaders.SKY_VERT, GlShaders.SKY_FRAG)
            fxProgram = GlShaders.compileProgram(GlShaders.FX_VERT, GlShaders.FX_FRAG)

            // High-resolution terrain + sculpted realistic world meshes
            terrainMesh = MeshFactory.createTerrainMesh(engine.world.terrain, 152)
            roadMesh = MeshFactory.createRoadNetworkMesh(engine.world.terrain, engine.world.roadNetwork)
            soldierMeshes = SoldierMeshes()
            soldierTextures = SoldierTextures()
            soldierRenderer = SoldierRenderer(soldierMeshes, soldierTextures)
            cubeMesh = soldierMeshes.cube
            sphereMesh = soldierMeshes.sphere
            limbMesh = soldierMeshes.cylinder
            treeTrunkMesh = MeshFactory.createTreeTrunkMesh(10, 6)
            treeCanopyMesh = MeshFactory.createRealisticCanopyMesh(12)
            rockMesh = MeshFactory.createCraggyRockMesh(8, 11)
            bushMesh = MeshFactory.createFoliageBushMesh()
            oilDrumMesh = MeshFactory.createOilDrumMesh(18)
            groundQuadMesh = MeshFactory.createGroundQuadMesh()
            cylinderMesh = MeshFactory.createOpenCylinder(48)
            waterMesh = MeshFactory.createWaterPlane()

            val vbos = IntArray(3)
            GLES30.glGenBuffers(3, vbos, 0)
            treeTrunkInstVbo = vbos[0]
            treeCanopyInstVbo = vbos[1]
            rockInstVbo = vbos[2]
            lastFrameNs = System.nanoTime()
        } catch (t: Throwable) {
            onRenderError(t)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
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
            val fov = when (scopeMode) {
                ScopeMode.SNIPER -> 20f
                ScopeMode.RED_DOT -> 44f
                ScopeMode.NONE -> if (obs.isAiming) 50f else if (obs.dropPhase == DropPhase.IN_PLANE) 68f else 60f
            }
            Matrix.perspectiveM(projMat, 0, fov, viewportW.toFloat() / viewportH.toFloat(), 0.25f, quality.drawDistance + 260f)

            val yaw = obs.yaw
            val pitch = (obs.pitch + if (obs.isHuman) engine.recoilPitchOffset else 0f).coerceIn(-1.2f, 1.2f)
            val lookDx = sin(yaw) * cos(pitch)
            val lookDy = sin(pitch)
            val lookDz = cos(yaw) * cos(pitch)
            val rightX = cos(yaw)
            val rightZ = -sin(yaw)

            val shakeX = if (engine.cameraShake > 0.01f) (sin(elapsedSec * 73f) * engine.cameraShake * 0.22f) else 0f
            val shakeY = if (engine.cameraShake > 0.01f) (cos(elapsedSec * 91f) * engine.cameraShake * 0.18f) else 0f

            val eyeHeight = if (obs.isCrouching) 1.08f else 1.62f
            val anchorX = obs.x
            val anchorY = obs.y + eyeHeight
            val anchorZ = obs.z

            if (obs.dropPhase == DropPhase.IN_PLANE) {
                camX = engine.planeX - sin(engine.planeYaw) * 28f
                camY = WorldConfig.PLANE_ALTITUDE + 10f
                camZ = engine.planeZ - cos(engine.planeYaw) * 28f
                Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, engine.planeX, WorldConfig.PLANE_ALTITUDE - 10f, engine.planeZ, 0f, 1f, 0f)
                camFwdX = sin(engine.planeYaw); camFwdY = -0.35f; camFwdZ = cos(engine.planeYaw)
            } else if (scopeMode != ScopeMode.NONE) {
                camX = anchorX + lookDx * 0.35f
                camY = anchorY + 0.05f
                camZ = anchorZ + lookDz * 0.35f
                Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, camX + lookDx * 40f, camY + lookDy * 40f, camZ + lookDz * 40f, 0f, 1f, 0f)
                camFwdX = lookDx; camFwdY = lookDy; camFwdZ = lookDz
            } else {
                val desiredBack = when {
                    obs.dropPhase == DropPhase.FREEFALL || obs.dropPhase == DropPhase.PARACHUTE -> 8.2f
                    obs.vehicleId >= 0 -> 8.8f
                    obs.isAiming -> 2.05f
                    else -> 3.65f
                }
                val shoulderOffset = if (obs.vehicleId >= 0 || obs.dropPhase != DropPhase.LANDED) 0f else 0.72f
                val targetCamX = anchorX - lookDx * desiredBack + rightX * shoulderOffset
                val targetCamY = anchorY - lookDy * desiredBack + (if (obs.vehicleId >= 0) 2.2f else 0.40f)
                val targetCamZ = anchorZ - lookDz * desiredBack + rightZ * shoulderOffset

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
                val ratio = safeDist / rayLen
                camX = anchorX + rayDx * ratio + shakeX
                camY = (anchorY + rayDy * ratio + shakeY).coerceAtLeast(engine.world.terrain.getHeight(anchorX, anchorZ) + 0.45f)
                camZ = anchorZ + rayDz * ratio

                val targetX = anchorX + lookDx * 50f + rightX * shoulderOffset * 0.25f
                val targetY = anchorY + lookDy * 50f
                val targetZ = anchorZ + lookDz * 50f + rightZ * shoulderOffset * 0.25f
                Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, targetX, targetY, targetZ, 0f, 1f, 0f)
                camFwdX = lookDx; camFwdY = lookDy; camFwdZ = lookDz
            }

            Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)
            GLES30.glClearColor(tod.fogColor[0], tod.fogColor[1], tod.fogColor[2], 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

            val sunDir = when {
                tod.isNight -> floatArrayOf(-0.35f, 0.68f, -0.58f)
                tod.label.contains("Golden") -> floatArrayOf(0.84f, 0.28f, 0.46f)
                else -> floatArrayOf(0.56f, 0.72f, 0.40f)
            }
            val flashlightFlag = if (obs.flashlightOn && tod.isNight) 1f else 0f
            val shadowFlag = if (quality.shadowsEnabled) 1f else 0f

            // 1. Photorealistic Sky Dome with Drifting Volumetric-Style Cumulus Clouds & Solar Halo
            drawSkyDome(sunDir)

            // 2. PBR-Lit Pass: High-Res Terrain, Asphalt Highways, Downtown Skyscrapers, Vehicles & Soldiers
            GLES30.glUseProgram(litProgram)
            bindLightingUniforms(litProgram, sunDir, flashlightFlag, shadowFlag, quality.drawDistance)

            // 2a. Multi-Octave Bump-Mapped Island Terrain & Cracked Paved Asphalt Highways
            Matrix.setIdentityM(modelMat, 0)
            drawLitMesh(terrainMesh, modelMat, 1f, 1f, 1f, useOverride = 0f, materialId = MaterialIds.MAT_TERRAIN)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            drawLitMesh(roadMesh, modelMat, 1f, 1f, 1f, useOverride = 0f, materialId = MaterialIds.MAT_ASPHALT)
            GLES30.glEnable(GLES30.GL_CULL_FACE)

            // 2b. Downtown Skyscrapers, Brick Houses, Concrete Bridges, Timber Crates & Ribbed Steel Drums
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
                } else if (b.rampAxis != 0) {
                    val angleDeg = if (b.rampAxis == -1) -34f else 34f
                    Matrix.rotateM(modelMat, 0, angleDeg, 0f, 0f, 1f)
                    Matrix.scaleM(modelMat, 0, b.sizeX * 1.15f, 0.35f, b.sizeZ)
                    drawLitMesh(cubeMesh, modelMat, b.colorRgb[0], b.colorRgb[1], b.colorRgb[2], 1f, materialId = b.materialId)
                } else {
                    Matrix.scaleM(modelMat, 0, b.sizeX, b.sizeY, b.sizeZ)
                    drawLitMesh(cubeMesh, modelMat, b.colorRgb[0], b.colorRgb[1], b.colorRgb[2], 1f, materialId = b.materialId)
                }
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

            // 2d. Multi-Clump Organic Concealment Bushes (replaces smooth spheres!)
            for (i in 0 until engine.world.bushes.size) {
                val b = engine.world.bushes[i]
                if (!isInFrustumAndRange(b.x, b.z, maxLampSq, 4f)) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, b.x, b.y + 0.72f, b.z)
                Matrix.rotateM(modelMat, 0, (i * 47f) % 360f, 0f, 1f, 0f)
                Matrix.scaleM(modelMat, 0, b.radius * 1.9f, 2.05f, b.radius * 1.9f)
                drawLitMesh(bushMesh, modelMat, 0.18f, 0.30f, 0.14f, 1f, materialId = MaterialIds.MAT_FOLIAGE)
            }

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

            // 3. Instanced Realistic Multi-Tier Pine Trees, Flared Trunks & Craggy Granite Rocks
            GLES30.glUseProgram(instProgram)
            bindLightingUniforms(instProgram, sunDir, flashlightFlag, shadowFlag, quality.drawDistance)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(instProgram, "uViewProj"), 1, false, viewProjMat, 0)

            GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_BARK)
            drawInstancedProps(treeTrunkMesh, treeTrunkInstVbo, engine.world.treeTrunks, quality.drawDistance * 0.85f, quality.treeDensity)

            GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_FOLIAGE)
            drawInstancedProps(treeCanopyMesh, treeCanopyInstVbo, engine.world.treeCanopies, quality.drawDistance * 0.94f, quality.treeDensity)

            GLES30.glUniform1i(GLES30.glGetUniformLocation(instProgram, "uMaterialId"), MaterialIds.MAT_ROCK)
            drawInstancedProps(rockMesh, rockInstVbo, engine.world.rocks, quality.drawDistance * 0.78f, quality.treeDensity)

            // 4. Translucent Realistic Pass: Reflective Ocean, Ground Contact Shadows, Tracers, Smoke & Storm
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

            // 4a. Reflective Fresnel Ocean & Inland Lakes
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

            // 4e. Projectiles
            for (p in engine.pools.projectiles) {
                if (!p.active) continue
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, p.x, p.y, p.z)
                Matrix.scaleM(modelMat, 0, 0.24f, 0.24f, 0.62f)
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

            // 4g. Visible Translucent Blue-Zone Storm Curtain
            if (engine.stormRadius > 2f) {
                Matrix.setIdentityM(modelMat, 0)
                Matrix.translateM(modelMat, 0, engine.stormCenterX, -10f, engine.stormCenterZ)
                Matrix.scaleM(modelMat, 0, engine.stormRadius, 260f, engine.stormRadius)
                drawFxMesh(cylinderMesh, modelMat, 0.18f, 0.48f, 0.96f, 0.36f, mode = 1)
            }

            GLES30.glDepthMask(true)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glDisable(GLES30.GL_BLEND)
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

    private fun drawSkyDome(sunDir: FloatArray) {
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
        GLES30.glBindVertexArray(cubeMesh.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, cubeMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    private fun bindLightingUniforms(program: Int, sunDir: FloatArray, flashlightFlag: Float, shadowFlag: Float, drawDist: Float) {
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
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uUseTex"), 0f)
    }

    private fun drawLitMesh(
        mesh: GpuMesh,
        model: FloatArray,
        r: Float, g: Float, b: Float,
        useOverride: Float,
        materialId: Int = MaterialIds.MAT_DEFAULT
    ) {
        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, model, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uMVP"), 1, false, mvpMat, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(litProgram, "uModel"), 1, false, model, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(litProgram, "uColorOverride"), r, g, b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(litProgram, "uUseOverride"), useOverride)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(litProgram, "uMaterialId"), materialId)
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
