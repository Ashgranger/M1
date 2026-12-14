package com.example.game.render

import android.opengl.GLES30
import android.opengl.Matrix
import com.example.game.config.WeaponClass
import com.example.game.entities.Actor
import com.example.game.entities.DropPhase
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// SECTION: HIGH-DETAIL SKELETAL 2-BONE IK PUBG-MIRROR 3D SOLDIER RENDERER
// ============================================================================

enum class LobbyWeaponPose(val label: String) {
    VX47("VX-47"),
    K98("K-98"),
    SHIELD("SHIELD")
}

class SoldierMeshes {
    val cube: GpuMesh = MeshFactory.createUnitCube()
    val beveledBox: GpuMesh = MeshFactory.createBeveledBoxMesh(10, 18)
    val sphere: GpuMesh = MeshFactory.createSphereMesh(16, 22)
    val head: GpuMesh = MeshFactory.createHumanHeadMesh(32, 40)
    val hair: GpuMesh = MeshFactory.createTacticalHairMesh(14, 28)
    val torso: GpuMesh = MeshFactory.createHumanTorsoMesh(32)
    val pelvis: GpuMesh = MeshFactory.createAnatomicalPelvisMesh(24)
    val plateCarrier: GpuMesh = MeshFactory.createContouredPlateCarrierMesh(28)
    val backpack: GpuMesh = MeshFactory.createSculptedBackpackMesh(14, 24)
    val boot: GpuMesh = MeshFactory.createAnatomicalBootMesh(20)
    val hand: GpuMesh = MeshFactory.createSculptedHandMesh(10, 16)
    val armorPad: GpuMesh = MeshFactory.createCurvedArmorPadMesh(8, 14)
    val thigh: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.56f, midBulgeRad = 0.58f, botRad = 0.38f, slices = 20,
        musclePeakV = 0.36f, posteriorBulge = 0.05f, clothFolds = true
    )
    val calf: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.43f, midBulgeRad = 0.49f, botRad = 0.31f, slices = 20,
        musclePeakV = 0.30f, posteriorBulge = 0.085f, clothFolds = true
    )
    val upperArm: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.52f, midBulgeRad = 0.52f, botRad = 0.38f, slices = 18,
        musclePeakV = 0.38f, posteriorBulge = 0.035f, clothFolds = true
    )
    val forearm: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.43f, midBulgeRad = 0.41f, botRad = 0.29f, slices = 18,
        musclePeakV = 0.26f, posteriorBulge = 0.025f, clothFolds = false
    )
    val altynHelmet: GpuMesh = MeshFactory.createAltynHelmetMesh(14, 30)
    val altynVisor: GpuMesh = MeshFactory.createAltynVisorMesh(10, 22)
    val fryingPan: GpuMesh = MeshFactory.createFryingPanMesh(22)
    val cylinder: GpuMesh = MeshFactory.createLimbCylinderMesh(18, 0.92f)
}

data class SoldierRenderSpec(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val yawDeg: Float = 0f,
    val aimPitchDeg: Float = 0f,
    val animTime: Float = 0f,
    val idleTime: Float = 0f,
    val isMoving: Boolean = false,
    val isSprinting: Boolean = false,
    val isCrouching: Boolean = false,
    val isAiming: Boolean = false,
    val isShooting: Boolean = false,
    val isLobbyHeroPose: Boolean = false,
    val lobbyWeaponPose: LobbyWeaponPose = LobbyWeaponPose.VX47,
    val alive: Boolean = true,
    val deathTimer: Float = 0f,
    val dropPhase: DropPhase = DropPhase.LANDED,
    val shirtRgb: FloatArray = floatArrayOf(0.28f, 0.32f, 0.29f),
    val tieAccentRgb: FloatArray = floatArrayOf(0.14f, 0.68f, 0.78f),
    val parachuteRgb: FloatArray = floatArrayOf(0.22f, 0.30f, 0.42f),
    val armorLevel: Int = 3,
    val helmetLevel: Int = 3,
    val backpackLevel: Int = 2,
    val weaponClass: WeaponClass? = WeaponClass.ASSAULT_RIFLE,
    val weaponAccentRgb: FloatArray = floatArrayOf(0.24f, 0.26f, 0.29f),
    val hasScope: Boolean = true,
    val isSilenced: Boolean = false,
    val hasSecondaryWeapon: Boolean = true,
    val hasFryingPan: Boolean = true,
    val ultraDetail: Boolean = true
)

class SoldierRenderer(
    private val meshes: SoldierMeshes,
    private val textures: SoldierTextures
) {
    private val rootMat = FloatArray(16)
    private val torsoMat = FloatArray(16)
    private val headMat = FloatArray(16)
    private val weaponMat = FloatArray(16)
    private val localMat = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val tmpVec = FloatArray(4)
    private val outVec = FloatArray(4)

    fun drawActor(
        a: Actor,
        idleTime: Float,
        ultraDetail: Boolean,
        litProgram: Int,
        viewProjMat: FloatArray
    ) {
        val speedSq = a.vx * a.vx + a.vz * a.vz
        val w = a.activeWeapon()
        val spec = SoldierRenderSpec(
            x = a.x,
            y = a.y,
            z = a.z,
            yawDeg = Math.toDegrees(a.yaw.toDouble()).toFloat(),
            aimPitchDeg = Math.toDegrees(a.pitch.toDouble()).toFloat().coerceIn(-38f, 38f),
            animTime = a.animTime,
            idleTime = idleTime,
            isMoving = speedSq > 0.36f,
            isSprinting = a.isSprinting,
            isCrouching = a.isCrouching,
            isAiming = a.isAiming,
            isShooting = a.shootAnimTimer > 0f,
            isLobbyHeroPose = false,
            alive = a.alive,
            deathTimer = a.deathTimer,
            dropPhase = a.dropPhase,
            shirtRgb = a.skinPrimaryRgb,
            tieAccentRgb = a.skinAccentRgb,
            parachuteRgb = a.parachuteRgb,
            armorLevel = a.armorLevel,
            helmetLevel = a.helmetLevel,
            backpackLevel = a.backpackLevel,
            weaponClass = w?.weaponClass,
            weaponAccentRgb = w?.rarity?.rgb ?: floatArrayOf(0.24f, 0.26f, 0.29f),
            hasScope = w?.hasScope ?: false,
            isSilenced = w?.isSilenced ?: false,
            hasSecondaryWeapon = a.weaponSlots.count { it != null } >= 2,
            hasFryingPan = true,
            ultraDetail = ultraDetail
        )
        draw(spec, litProgram, viewProjMat)
    }

    fun draw(spec: SoldierRenderSpec, litProgram: Int, viewProjMat: FloatArray) {
        val uMvp = GLES30.glGetUniformLocation(litProgram, "uMVP")
        val uModel = GLES30.glGetUniformLocation(litProgram, "uModel")
        val uColor = GLES30.glGetUniformLocation(litProgram, "uColorOverride")
        val uUseOverride = GLES30.glGetUniformLocation(litProgram, "uUseOverride")
        val uMatId = GLES30.glGetUniformLocation(litProgram, "uMaterialId")
        val uUseTex = GLES30.glGetUniformLocation(litProgram, "uUseTex")
        val uAlbedoTex = GLES30.glGetUniformLocation(litProgram, "uAlbedoTex")
        val uWorldTexScale = GLES30.glGetUniformLocation(litProgram, "uWorldTexScale")

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(uAlbedoTex, 0)
        if (uWorldTexScale >= 0) GLES30.glUniform1f(uWorldTexScale, 0f)

        fun bindAndDraw(
            mesh: GpuMesh,
            worldMatrix: FloatArray,
            r: Float, g: Float, b: Float,
            matId: Int,
            texId: Int = 0
        ) {
            Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, worldMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMat, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, worldMatrix, 0)
            GLES30.glUniform3f(uColor, r, g, b)
            GLES30.glUniform1f(uUseOverride, 1f)
            GLES30.glUniform1i(uMatId, matId)
            if (texId != 0) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
                GLES30.glUniform1f(uUseTex, 1f)
            } else {
                GLES30.glUniform1f(uUseTex, 0f)
            }
            GLES30.glBindVertexArray(mesh.vao)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            GLES30.glBindVertexArray(0)
        }

        fun drawChild(
            parentMat: FloatArray,
            mesh: GpuMesh,
            ox: Float, oy: Float, oz: Float,
            sx: Float, sy: Float, sz: Float,
            rotX: Float = 0f, rotY: Float = 0f, rotZ: Float = 0f,
            r: Float, g: Float, b: Float,
            matId: Int = MaterialIds.MAT_CLOTH,
            texId: Int = 0
        ) {
            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, ox, oy, oz)
            if (rotY != 0f) Matrix.rotateM(localMat, 0, rotY, 0f, 1f, 0f)
            if (rotX != 0f) Matrix.rotateM(localMat, 0, rotX, 1f, 0f, 0f)
            if (rotZ != 0f) Matrix.rotateM(localMat, 0, rotZ, 0f, 0f, 1f)
            Matrix.scaleM(localMat, 0, sx, sy, sz)
            Matrix.multiplyMM(modelMat, 0, parentMat, 0, localMat, 0)
            bindAndDraw(mesh, modelMat, r, g, b, matId, texId)
        }

        /** Draws a pivot-aligned limb mesh (y=0..y=-1) seamlessly connecting p0 -> p1 in parentMat space! */
        fun drawBone(
            parentMat: FloatArray,
            mesh: GpuMesh,
            p0x: Float, p0y: Float, p0z: Float,
            p1x: Float, p1y: Float, p1z: Float,
            radX: Float, radZ: Float,
            r: Float, g: Float, b: Float,
            matId: Int,
            texId: Int = 0
        ) {
            val dx = p1x - p0x; val dy = p1y - p0y; val dz = p1z - p0z
            val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f)
            // Local +Y = -dir (so local y=-1 maps exactly to p1!)
            val uyx = -dx / len; val uyy = -dy / len; val uyz = -dz / len
            // Helper ref not parallel to +Y
            val refX: Float; val refY: Float; val refZ: Float
            if (abs(uyz) < 0.90f) {
                refX = 0f; refY = 0f; refZ = 1f
            } else {
                refX = 1f; refY = 0f; refZ = 0f
            }
            // X = normalize(Y x ref)
            var xx = uyy * refZ - uyz * refY
            var xy = uyz * refX - uyx * refZ
            var xz = uyx * refY - uyy * refX
            val xLen = sqrt(xx * xx + xy * xy + xz * xz).coerceAtLeast(1e-5f)
            xx /= xLen; xy /= xLen; xz /= xLen
            // Z = X x Y (guarantees right-handed det = +1!)
            val zx = xy * uyz - xz * uyy
            val zy = xz * uyx - xx * uyz
            val zz = xx * uyy - xy * uyx

            localMat[0] = xx * radX; localMat[1] = xy * radX; localMat[2] = xz * radX; localMat[3] = 0f
            localMat[4] = uyx * len; localMat[5] = uyy * len; localMat[6] = uyz * len; localMat[7] = 0f
            localMat[8] = zx * radZ; localMat[9] = zy * radZ; localMat[10] = zz * radZ; localMat[11] = 0f
            localMat[12] = p0x; localMat[13] = p0y; localMat[14] = p0z; localMat[15] = 1f

            Matrix.multiplyMM(modelMat, 0, parentMat, 0, localMat, 0)
            bindAndDraw(mesh, modelMat, r, g, b, matId, texId)
        }

        /** Analytical 2-Bone IK solver returning the exact 3D mid-joint (knee or elbow) position. */
        fun solveTwoBoneIK(
            sx: Float, sy: Float, sz: Float,
            tx: Float, ty: Float, tz: Float,
            px: Float, py: Float, pz: Float,
            len1: Float, len2: Float,
            outMid: FloatArray
        ) {
            val dx = tx - sx; val dy = ty - sy; val dz = tz - sz
            val rawDist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f)
            val ux = dx / rawDist; val uy = dy / rawDist; val uz = dz / rawDist
            val dist = rawDist.coerceIn(abs(len1 - len2) + 0.01f, len1 + len2 - 0.004f)
            val a = (len1 * len1 - len2 * len2 + dist * dist) / (2f * dist)
            val h = sqrt(max(0f, len1 * len1 - a * a))

            val tpx = px - sx; val tpy = py - sy; val tpz = pz - sz
            val dot = tpx * ux + tpy * uy + tpz * uz
            var bx = tpx - ux * dot; var by = tpy - uy * dot; var bz = tpz - uz * dot
            val bLen = sqrt(bx * bx + by * by + bz * bz)
            if (bLen > 1e-4f) {
                bx /= bLen; by /= bLen; bz /= bLen
            } else {
                bx = 0f; by = 0f; bz = 1f
            }
            outMid[0] = sx + ux * a + bx * h
            outMid[1] = sy + uy * a + by * h
            outMid[2] = sz + uz * a + bz * h
        }

        // ====================================================================
        // POSE & ANIMATION PARAMETERS (True 7.8-Head Athletic PUBG Proportions!)
        // Total height ~ 1.82m (Pelvis 0.96m, Shoulders 1.48m, Crown 1.82m)
        // ====================================================================
        val crouchDrop = if (spec.isCrouching) -0.32f else 0f
        val breathe = if (spec.alive) sin(spec.idleTime * 2.0f) * 0.009f else 0f
        val deathAngle = if (!spec.alive) (spec.deathTimer * 260f).coerceAtMost(88f) else 0f
        val recoilKick = if (spec.isShooting) -0.04f else 0f

        // Root matrix anchored on the ground at (spec.x, spec.y, spec.z)
        Matrix.setIdentityM(rootMat, 0)
        Matrix.translateM(rootMat, 0, spec.x, spec.y, spec.z)
        Matrix.rotateM(rootMat, 0, spec.yawDeg, 0f, 1f, 0f)
        if (deathAngle > 0f) Matrix.rotateM(rootMat, 0, deathAngle, 1f, 0f, 0f)

        val shirt = spec.shirtRgb
        val tie = spec.tieAccentRgb
        val isClassicLightShirt = (shirt[0] + shirt[1] + shirt[2]) > 2.15f
        val pantsR = if (isClassicLightShirt) 0.17f else (shirt[0] * 0.44f + 0.08f).coerceIn(0.11f, 0.44f)
        val pantsG = if (isClassicLightShirt) 0.18f else (shirt[1] * 0.44f + 0.08f).coerceIn(0.11f, 0.44f)
        val pantsB = if (isClassicLightShirt) 0.20f else (shirt[2] * 0.42f + 0.09f).coerceIn(0.12f, 0.46f)

        val skinR = 0.88f; val skinG = 0.70f; val skinB = 0.56f
        val bootR = 0.14f; val bootG = 0.12f; val bootB = 0.11f
        val leatherR = 0.24f; val leatherG = 0.17f; val leatherB = 0.11f
        val gloveR = 0.14f; val gloveG = 0.14f; val gloveB = 0.16f

        // ====================================================================
        // 1. FLUID LIFELIKE CONTRAPPOSTO / ATHLETIC LOCOMOTION WITH 2-BONE IK
        // ====================================================================
        val strideSin = if (spec.alive && spec.isMoving) sin(spec.animTime) else 0f
        val strideCos = if (spec.alive && spec.isMoving) cos(spec.animTime) else 0f
        val strideBounce = if (spec.isMoving && spec.alive) {
            abs(strideSin) * (if (spec.isSprinting) 0.044f else 0.028f)
        } else 0f
        val pelvisY = 0.96f + crouchDrop + strideBounce
        val pelvisShiftX = when {
            spec.isLobbyHeroPose -> 0.018f + sin(spec.idleTime * 0.85f) * 0.008f
            spec.isMoving && spec.alive -> strideSin * (if (spec.isSprinting) 0.026f else 0.018f)
            else -> sin(spec.idleTime * 0.9f) * 0.005f
        }
        val pelvisYawDeg = if (spec.isMoving && spec.alive) {
            strideSin * (if (spec.isSprinting) 9.5f else 6.0f)
        } else 0f
        val thighLen = 0.465f
        val calfLen = 0.455f

        val hipLX = pelvisShiftX - 0.106f; val hipLY = pelvisY - 0.02f; val hipLZ = strideSin * 0.018f
        val hipRX = pelvisShiftX + 0.106f; val hipRY = pelvisY - 0.02f; val hipRZ = -strideSin * 0.018f

        // Compute grounded ankle positions + dynamic heel-strike / toe-off boot pitch!
        val ankleLX: Float; val ankleLY: Float; val ankleLZ: Float; val bootYawL: Float; val bootPitchL: Float
        val ankleRX: Float; val ankleRY: Float; val ankleRZ: Float; val bootYawR: Float; val bootPitchR: Float
        if (spec.isLobbyHeroPose) {
            // Iconic Heroic Contrapposto Stance: left foot forward angled out, right foot back bearing weight
            ankleLX = -0.155f; ankleLY = 0.095f; ankleLZ = 0.115f; bootYawL = -16f; bootPitchL = 0f
            ankleRX = 0.165f; ankleRY = 0.095f; ankleRZ = -0.075f; bootYawR = 26f; bootPitchR = 0f
        } else if (spec.alive && spec.isMoving) {
            val amp = if (spec.isSprinting) 0.36f else 0.23f
            val liftAmp = if (spec.isSprinting) 0.155f else 0.115f
            ankleLX = -0.115f; ankleLY = 0.095f + max(0f, strideCos) * liftAmp; ankleLZ = strideSin * amp; bootYawL = -5f
            ankleRX = 0.115f; ankleRY = 0.095f + max(0f, -strideCos) * liftAmp; ankleRZ = -strideSin * amp; bootYawR = 5f
            // Natural foot roll: toe pitches slightly up on forward heel-strike, pitches down on rear push-off
            bootPitchL = (-strideSin * 18f + max(0f, strideCos) * 12f).coerceIn(-22f, 26f)
            bootPitchR = (strideSin * 18f + max(0f, -strideCos) * 12f).coerceIn(-22f, 26f)
        } else {
            ankleLX = -0.135f; ankleLY = 0.095f; ankleLZ = 0.06f; bootYawL = -10f; bootPitchL = 0f
            ankleRX = 0.135f; ankleRY = 0.095f; ankleRZ = -0.05f; bootYawR = 14f; bootPitchR = 0f
        }

        val kneeL = FloatArray(3)
        val kneeR = FloatArray(3)
        solveTwoBoneIK(hipLX, hipLY, hipLZ, ankleLX, ankleLY, ankleLZ, ankleLX - 0.05f, pelvisY * 0.55f, 0.56f, thighLen, calfLen, kneeL)
        solveTwoBoneIK(hipRX, hipRY, hipRZ, ankleRX, ankleRY, ankleRZ, ankleRX + 0.06f, pelvisY * 0.55f, 0.52f, thighLen, calfLen, kneeR)

        // Sculpted Anatomical Pelvis & Tactical Cargo Hips (NO boxy hip brick!)
        drawChild(rootMat, meshes.pelvis, pelvisShiftX, pelvisY - 0.018f, 0f, 0.375f, 0.225f, 0.265f, rotY = pelvisYawDeg, r = pantsR, g = pantsG, b = pantsB, matId = MaterialIds.MAT_CLOTH, texId = textures.pantsTex)

        // Left Leg (Muscular Quadricep Thigh -> Curved Hardshell Kneepad -> Gastrocnemius Calf -> Sculpted Combat Boot)
        drawBone(rootMat, meshes.thigh, hipLX, hipLY, hipLZ, kneeL[0], kneeL[1], kneeL[2], 0.186f, 0.196f, pantsR, pantsG, pantsB, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawBone(rootMat, meshes.calf, kneeL[0], kneeL[1], kneeL[2], ankleLX, ankleLY, ankleLZ, 0.146f, 0.156f, pantsR * 0.94f, pantsG * 0.94f, pantsB * 0.94f, MaterialIds.MAT_CLOTH, textures.pantsTex)
        // Curved Ergonomic Crye-Style Kneepad + Elastic Retention Straps
        drawChild(rootMat, meshes.armorPad, kneeL[0], kneeL[1], kneeL[2] + 0.056f, 0.138f, 0.132f, 0.072f, rotX = 6f, rotY = bootYawL * 0.5f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
        if (spec.ultraDetail) {
            drawChild(rootMat, meshes.cylinder, kneeL[0], kneeL[1] + 0.025f, kneeL[2], 0.156f, 0.018f, 0.162f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, kneeL[0], kneeL[1] - 0.032f, kneeL[2], 0.148f, 0.018f, 0.154f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            // Contoured Side Cargo Pocket on Outer Left Thigh
            val pocketX = (hipLX + kneeL[0]) * 0.5f - 0.084f
            val pocketY = (hipLY + kneeL[1]) * 0.5f - 0.02f
            val pocketZ = (hipLZ + kneeL[2]) * 0.5f
            drawChild(rootMat, meshes.armorPad, pocketX, pocketY, pocketZ, 0.118f, 0.155f, 0.055f, rotY = -90f, r = pantsR * 0.88f, g = pantsG * 0.88f, b = pantsB * 0.88f, matId = MaterialIds.MAT_CLOTH, texId = textures.pantsTex)
        }

        // Right Leg (Muscular Thigh -> Drop-Leg Holster + Sidearm -> Curved Kneepad -> Calf -> Sculpted Combat Boot)
        drawBone(rootMat, meshes.thigh, hipRX, hipRY, hipRZ, kneeR[0], kneeR[1], kneeR[2], 0.186f, 0.196f, pantsR, pantsG, pantsB, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawBone(rootMat, meshes.calf, kneeR[0], kneeR[1], kneeR[2], ankleRX, ankleRY, ankleRZ, 0.146f, 0.156f, pantsR * 0.94f, pantsG * 0.94f, pantsB * 0.94f, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawChild(rootMat, meshes.armorPad, kneeR[0], kneeR[1], kneeR[2] + 0.056f, 0.138f, 0.132f, 0.072f, rotX = 6f, rotY = bootYawR * 0.5f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
        if (spec.ultraDetail) {
            drawChild(rootMat, meshes.cylinder, kneeR[0], kneeR[1] + 0.025f, kneeR[2], 0.156f, 0.018f, 0.162f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, kneeR[0], kneeR[1] - 0.032f, kneeR[2], 0.148f, 0.018f, 0.154f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            val hMidX = (hipRX + kneeR[0]) * 0.5f
            val hMidY = (hipRY + kneeR[1]) * 0.5f
            val hMidZ = (hipRZ + kneeR[2]) * 0.5f
            // Drop-Leg Tactical Straps + Kydex Holster + Holstered Pistol Grip
            drawChild(rootMat, meshes.cylinder, hMidX, hMidY + 0.045f, hMidZ, 0.190f, 0.024f, 0.198f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, hMidX, hMidY - 0.045f, hMidZ, 0.178f, 0.022f, 0.186f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.beveledBox, hMidX + 0.094f, hMidY, hMidZ + 0.01f, 0.052f, 0.155f, 0.092f, rotX = 8f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(rootMat, meshes.beveledBox, hMidX + 0.100f, hMidY + 0.080f, hMidZ - 0.02f, 0.036f, 0.078f, 0.068f, rotX = -24f, r = 0.22f, g = 0.18f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL)
        }

        // Seamless Sculpted Anatomical Combat Boots with Heel-Strike / Toe-Off Gait Pitch!
        fun drawBoot(ax: Float, ay: Float, az: Float, yaw: Float, pitch: Float) {
            val bootMat = FloatArray(16)
            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, ax, ay - 0.095f, az)
            Matrix.rotateM(localMat, 0, yaw, 0f, 1f, 0f)
            if (pitch != 0f) Matrix.rotateM(localMat, 0, pitch, 1f, 0f, 0f)
            Matrix.multiplyMM(bootMat, 0, rootMat, 0, localMat, 0)
            // Single sculpted anatomical boot mesh (ankle cuff, sloped laced vamp, rounded toe box, heel & tread!)
            drawChild(bootMat, meshes.boot, 0f, 0f, 0.036f, 0.148f, 0.225f, 0.152f, r = bootR * 1.18f, g = bootG * 1.18f, b = bootB * 1.18f, matId = MaterialIds.MAT_CLOTH, texId = textures.metalWearTex)
            // Dark vulcanized rubber outsole welt highlight
            drawChild(bootMat, meshes.boot, 0f, -0.002f, 0.036f, 0.154f, 0.042f, 0.158f, r = 0.065f, g = 0.065f, b = 0.070f, matId = MaterialIds.MAT_DEFAULT)
        }
        drawBoot(ankleLX, ankleLY, ankleLZ, bootYawL, bootPitchL)
        drawBoot(ankleRX, ankleRY, ankleRZ, bootYawR, bootPitchR)

        // ====================================================================
        // 2. HIERARCHICAL COUNTER-ROTATING SPINE & ATHLETIC TORSO
        // ====================================================================
        val torsoTwistDeg = when {
            spec.isLobbyHeroPose -> -16f + sin(spec.idleTime * 0.9f) * 1.6f
            spec.isAiming -> -18f
            spec.isMoving && spec.alive -> -8f - strideSin * (if (spec.isSprinting) 11.5f else 6.5f)
            else -> -8f + sin(spec.idleTime * 0.7f) * 0.9f
        }
        val torsoPitchDeg = when {
            spec.isSprinting && spec.isMoving -> 13.5f
            spec.isMoving -> 5.0f
            spec.isCrouching -> 8.5f
            else -> 0f
        }
        val torsoRollDeg = if (spec.isMoving && spec.alive) strideSin * (if (spec.isSprinting) 2.8f else 1.5f) else 0f
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, pelvisShiftX, pelvisY + 0.04f, 0f)
        Matrix.rotateM(localMat, 0, torsoTwistDeg, 0f, 1f, 0f)
        if (torsoPitchDeg != 0f) Matrix.rotateM(localMat, 0, torsoPitchDeg, 1f, 0f, 0f)
        if (torsoRollDeg != 0f) Matrix.rotateM(localMat, 0, torsoRollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(torsoMat, 0, rootMat, 0, localMat, 0)

        // Contoured Tactical Belt Ring + Brushed Brass Cobra Quick-Release Buckle
        drawChild(torsoMat, meshes.cylinder, 0f, 0.008f, 0f, 0.378f, 0.058f, 0.254f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
        drawChild(torsoMat, meshes.beveledBox, 0f, 0.008f, 0.130f, 0.072f, 0.048f, 0.022f, r = 0.66f, g = 0.56f, b = 0.32f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)

        // Sculpted High-Res Athletic Torso with Tactical Ripstop Combat Jacket!
        drawChild(torsoMat, meshes.torso, 0f, 0.295f + breathe, 0f, 0.458f, 0.568f, 0.448f, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)

        // Stand-Up Combat Collar + Draped Woven Tactical Shemagh Neck Scarf (Organic cylinder drape!)
        drawChild(torsoMat, meshes.cylinder, 0f, 0.556f + breathe, 0.006f, 0.168f, 0.068f, 0.168f, rotX = 8f, r = shirt[0] * 0.78f, g = shirt[1] * 0.78f, b = shirt[2] * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        drawChild(torsoMat, meshes.cylinder, 0f, 0.520f + breathe, 0.016f, 0.205f, 0.064f, 0.205f, rotX = 14f, r = tie[0] * 0.65f + 0.12f, g = tie[1] * 0.65f + 0.12f, b = tie[2] * 0.65f + 0.12f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
        if (spec.ultraDetail) {
            // Dual Tactical Glowstick / Chem-Lights clipped on upper chest MOLLE
            drawChild(torsoMat, meshes.cylinder, -0.044f, 0.428f + breathe, 0.172f, 0.013f, 0.090f, 0.013f, rotZ = 14f, r = tie[0], g = tie[1], b = tie[2], matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(torsoMat, meshes.cylinder, -0.024f, 0.424f + breathe, 0.172f, 0.013f, 0.084f, 0.013f, rotZ = 10f, r = 0.85f, g = 0.64f, b = 0.16f, matId = MaterialIds.MAT_VISOR_GLASS)
        }

        // ====================================================================
        // 3. CONTOURED CRYE-STYLE BALLISTIC PLATE CARRIER VEST (Lv1 / Lv2 / Lv3)
        // ====================================================================
        val vestLvl = spec.armorLevel
        if (vestLvl > 0) {
            val (vr, vg, vb) = when (vestLvl) {
                1 -> Triple(0.32f, 0.37f, 0.28f) // Lv1 Olive Patrol Kevlar
                2 -> Triple(0.46f, 0.42f, 0.31f) // Lv2 Coyote Tan Crye JPC
                else -> Triple(0.20f, 0.22f, 0.25f) // Lv3 Heavy Dark-Steel Spetsnaz Plate Carrier
            }
            val vestScaleX = 0.465f + vestLvl * 0.015f
            val vestScaleZ = 0.430f + vestLvl * 0.018f
            val vestMat = if (vestLvl == 3) MaterialIds.MAT_GUNMETAL else MaterialIds.MAT_CLOTH
            // Seamless Ergonomic Wraparound Ballistic Plate Carrier (NO blocky front/back bricks!)
            drawChild(torsoMat, meshes.plateCarrier, 0f, 0.285f + breathe, 0.008f, vestScaleX, 0.425f, vestScaleZ, r = vr, g = vg, b = vb, matId = vestMat, texId = textures.vestTex)

            // Contoured Padded Shoulder Harness Straps hugging trapezius slope
            drawChild(torsoMat, meshes.armorPad, -0.132f, 0.492f + breathe, 0.006f, 0.082f, 0.145f, 0.125f, rotX = -78f, rotZ = 10f, r = vr * 0.86f, g = vg * 0.86f, b = vb * 0.86f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.armorPad, 0.132f, 0.492f + breathe, 0.006f, 0.082f, 0.145f, 0.125f, rotX = -78f, rotZ = -10f, r = vr * 0.86f, g = vg * 0.86f, b = vb * 0.86f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)

            // 3 Contoured 5.56 STANAG Magazine Pouches seated tight against curved chest plate
            val pouchZ = 0.176f + vestLvl * 0.009f
            for (px in floatArrayOf(-0.098f, 0.0f, 0.098f)) {
                val angleY = px * 85f
                val zCurve = pouchZ - abs(px) * 0.14f
                drawChild(torsoMat, meshes.beveledBox, px, 0.192f + breathe, zCurve, 0.078f, 0.128f, 0.048f, rotY = angleY, r = vr * 0.78f, g = vg * 0.78f, b = vb * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                if (spec.ultraDetail) {
                    drawChild(torsoMat, meshes.beveledBox, px, 0.258f + breathe, zCurve, 0.044f, 0.032f, 0.026f, rotY = angleY, r = 0.20f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL)
                }
            }
            if (spec.ultraDetail) {
                // Tactical PRC-152 Radio + Whip Antenna on Left Upper Chest
                drawChild(torsoMat, meshes.beveledBox, -0.142f, 0.398f + breathe, pouchZ - 0.022f, 0.054f, 0.104f, 0.038f, rotY = -16f, rotZ = 5f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.cylinder, -0.158f, 0.535f + breathe, pouchZ - 0.022f, 0.010f, 0.22f, 0.010f, rotX = -6f, rotZ = 8f, r = 0.10f, g = 0.10f, b = 0.12f, matId = MaterialIds.MAT_GUNMETAL)
                // Clipped Olive M67 Frag Grenade on Right Pectoral
                drawChild(torsoMat, meshes.sphere, 0.132f, 0.366f + breathe, pouchZ - 0.014f, 0.064f, 0.076f, 0.064f, r = 0.24f, g = 0.31f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
                drawChild(torsoMat, meshes.beveledBox, 0.132f, 0.414f + breathe, pouchZ - 0.014f, 0.022f, 0.028f, 0.022f, r = 0.65f, g = 0.56f, b = 0.28f, matId = MaterialIds.MAT_GUNMETAL)
            }
            if (vestLvl == 3) {
                // Curved Lv3 Ballistic Throat Guard Collar + Curved Ergonomic Deltoid Pauldrons!
                drawChild(torsoMat, meshes.cylinder, 0f, 0.522f + breathe, -0.008f, 0.236f, 0.066f, 0.215f, r = 0.20f, g = 0.22f, b = 0.25f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.armorPad, -0.248f, 0.464f + breathe, 0.005f, 0.185f, 0.165f, 0.095f, rotY = -90f, rotX = -14f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.armorPad, 0.248f, 0.464f + breathe, 0.005f, 0.185f, 0.165f, 0.095f, rotY = 90f, rotX = -14f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            }
        }

        // ====================================================================
        // 4. ZONE ZERO HIP GEAR + SCULPTED ORGANIC ASSAULT RUCKSACK + SLUNG K-98
        // ====================================================================
        val holdingShieldInHand = spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.SHIELD
        if (spec.ultraDetail) {
            // Kydex Tactical Breach Knife Sheath + Knurled Handle angled on left utility hip
            drawChild(torsoMat, meshes.beveledBox, -0.195f, 0.015f, -0.055f, 0.032f, 0.188f, 0.048f, rotX = 22f, rotZ = 14f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.cylinder, -0.188f, 0.132f, -0.020f, 0.030f, 0.102f, 0.034f, rotX = 22f, rotZ = 14f, r = 0.24f, g = 0.22f, b = 0.18f, matId = MaterialIds.MAT_CLOTH)
            // Contoured Rear Tactical Dump Pouch on Belt
            drawChild(torsoMat, meshes.backpack, -0.088f, 0.008f, -0.148f, 0.145f, 0.155f, 0.092f, r = 0.22f, g = 0.24f, b = 0.20f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
        }

        // Sculpted Organic Military Assault Rucksack (NO boxy Minecraft cube on player's back!)
        val packLvl = spec.backpackLevel
        val packScale = 0.78f + packLvl * 0.14f
        val (pr, pg, pb) = when (packLvl) {
            0 -> Triple(0.28f, 0.30f, 0.26f)
            1 -> Triple(0.49f, 0.43f, 0.31f)
            2 -> Triple(0.27f, 0.34f, 0.22f)
            else -> Triple(0.19f, 0.21f, 0.24f)
        }
        val packZ = -0.195f - packLvl * 0.015f
        drawChild(torsoMat, meshes.backpack, 0f, 0.315f + breathe, packZ, 0.35f * packScale, 0.46f * packScale, 0.22f * packScale, r = pr, g = pg, b = pb, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
        if (spec.ultraDetail) {
            // Contoured Lower Cargo Pocket & Rolled Tactical Sleeping Mat strapped beneath rucksack
            drawChild(torsoMat, meshes.backpack, 0f, 0.205f + breathe, packZ - 0.072f * packScale, 0.24f * packScale, 0.17f * packScale, 0.11f * packScale, r = pr * 0.80f, g = pg * 0.80f, b = pb * 0.80f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.cylinder, 0f, 0.105f + breathe, packZ - 0.025f * packScale, 0.086f * packScale, 0.30f * packScale, 0.086f * packScale, rotZ = 90f, r = pr * 0.72f, g = pg * 0.74f, b = pb * 0.68f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
            // Side Cylindrical Canteen / Utility Pouches
            drawChild(torsoMat, meshes.cylinder, -0.155f * packScale, 0.255f + breathe, packZ - 0.018f, 0.076f * packScale, 0.165f * packScale, 0.076f * packScale, r = pr * 0.82f, g = pg * 0.82f, b = pb * 0.82f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.cylinder, 0.155f * packScale, 0.255f + breathe, packZ - 0.018f, 0.076f * packScale, 0.165f * packScale, 0.076f * packScale, r = pr * 0.82f, g = pg * 0.82f, b = pb * 0.82f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            // Routed Hydration Pack Tube arching smoothly over right shoulder strap
            drawChild(torsoMat, meshes.cylinder, 0.142f, 0.518f + breathe, -0.02f, 0.017f, 0.22f, 0.017f, rotX = 82f, r = 0.18f, g = 0.20f, b = 0.17f, matId = MaterialIds.MAT_CLOTH)
            drawChild(torsoMat, meshes.cylinder, 0.142f, 0.435f + breathe, 0.125f, 0.016f, 0.16f, 0.016f, rotX = 12f, r = 0.18f, g = 0.20f, b = 0.17f, matId = MaterialIds.MAT_CLOTH)
        }

        // Slung Secondary Kar98k Sniper Rifle angled diagonally across the backpack!
        if (spec.hasSecondaryWeapon) {
            val slingZ = packZ - 0.105f * packScale - 0.025f
            drawChild(torsoMat, meshes.cylinder, 0.05f, 0.38f + breathe, slingZ, 0.036f, 0.98f, 0.036f, rotZ = -34f, r = 0.20f, g = 0.22f, b = 0.25f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.beveledBox, -0.02f, 0.27f + breathe, slingZ - 0.01f, 0.058f, 0.36f, 0.068f, rotZ = -34f, r = 0.38f, g = 0.24f, b = 0.14f, matId = MaterialIds.MAT_WOOD_CRATE)
            if (spec.ultraDetail) {
                drawChild(torsoMat, meshes.cylinder, 0.04f, 0.42f + breathe, slingZ - 0.050f, 0.042f, 0.24f, 0.042f, rotZ = -34f, r = 0.13f, g = 0.14f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            }
        }

        // ====================================================================
        // 5. SCULPTED REALISTIC HUMAN HEAD, PAINTED FACE, SWEPT HAIR & HELMET
        // ====================================================================
        val headYawOffset = -torsoTwistDeg * 0.88f + sin(spec.idleTime * 0.7f) * 2.4f
        val headPitchOffset = (if (spec.isLobbyHeroPose) -2f else -torsoPitchDeg * 0.55f) + sin(spec.idleTime * 1.1f) * 0.8f
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, 0f, 0.595f + breathe, 0.008f)
        Matrix.rotateM(localMat, 0, headYawOffset, 0f, 1f, 0f)
        Matrix.rotateM(localMat, 0, headPitchOffset, 1f, 0f, 0f)
        Matrix.multiplyMM(headMat, 0, torsoMat, 0, localMat, 0)

        // Muscular Sternocleidomastoid Neck Cylinder
        drawChild(headMat, meshes.cylinder, 0f, -0.025f, 0f, 0.116f, 0.136f, 0.116f, r = skinR * 0.92f, g = skinG * 0.92f, b = skinB * 0.92f, matId = MaterialIds.MAT_SKIN)

        // Sculpted High-Res Realistic Human Head with 1024x1024 Painted Survivor Face Texture!
        drawChild(headMat, meshes.head, 0f, 0.118f, 0.008f, 0.218f, 0.254f, 0.232f, r = 1.0f, g = 1.0f, b = 1.0f, matId = MaterialIds.MAT_SKIN, texId = textures.faceTex)
        if (spec.ultraDetail) {
            // Subtle Sculpted Ears
            drawChild(headMat, meshes.sphere, -0.092f, 0.105f, 0.0f, 0.032f, 0.058f, 0.036f, r = skinR * 0.90f, g = skinG * 0.90f, b = skinB * 0.90f, matId = MaterialIds.MAT_SKIN)
            drawChild(headMat, meshes.sphere, 0.092f, 0.105f, 0.0f, 0.032f, 0.058f, 0.036f, r = skinR * 0.90f, g = skinG * 0.90f, b = skinB * 0.90f, matId = MaterialIds.MAT_SKIN)
        }

        // ComTac Tactical Ear-Pro Headset + Boom Mic (Visible on Face, Recon & Spec-Ops!)
        if (spec.ultraDetail && spec.helmetLevel < 3) {
            drawChild(headMat, meshes.sphere, -0.108f, 0.108f, 0.002f, 0.044f, 0.086f, 0.072f, r = 0.19f, g = 0.21f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(headMat, meshes.sphere, 0.108f, 0.108f, 0.002f, 0.044f, 0.086f, 0.072f, r = 0.19f, g = 0.21f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            // Boom mic curving around left cheek
            drawChild(headMat, meshes.cylinder, -0.088f, 0.068f, 0.068f, 0.010f, 0.095f, 0.010f, rotX = 76f, rotZ = -34f, r = 0.12f, g = 0.13f, b = 0.14f, matId = MaterialIds.MAT_GUNMETAL)
            drawChild(headMat, meshes.sphere, -0.048f, 0.056f, 0.112f, 0.022f, 0.018f, 0.024f, r = 0.10f, g = 0.10f, b = 0.11f, matId = MaterialIds.MAT_CLOTH)
        }

        // Original Zone Zero Modular Ballistic Headgear: FACE / LV.1 RECON / LV.2 FAST SPEC-OPS / LV.3 VANGUARD NVG!
        when (spec.helmetLevel) {
            0 -> {
                // Sculpted Layered Hair Cap + Curved ComTac Headband Strap
                drawChild(headMat, meshes.hair, 0f, 0.128f, 0.004f, 0.226f, 0.254f, 0.238f, r = 0.20f, g = 0.15f, b = 0.11f, matId = MaterialIds.MAT_CLOTH, texId = textures.hairTex)
                if (spec.ultraDetail) {
                    drawChild(headMat, meshes.armorPad, 0f, 0.250f, 0.002f, 0.228f, 0.036f, 0.060f, rotX = -90f, r = 0.14f, g = 0.15f, b = 0.16f, matId = MaterialIds.MAT_CLOTH)
                }
            }
            1 -> {
                // Lv1 RECON: Matte Tactical Patrol Helmet + Low-Profile Ballistic Goggles
                drawChild(headMat, meshes.altynHelmet, 0f, 0.138f, 0.004f, 0.272f, 0.255f, 0.282f, r = 0.34f, g = 0.38f, b = 0.31f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.156f, 0.016f, 0.268f, 0.068f, 0.278f, rotX = -10f, r = 0.08f, g = 0.12f, b = 0.16f, matId = MaterialIds.MAT_VISOR_GLASS)
            }
            2 -> {
                // Lv2 SPEC-OPS: High-Cut FAST Ops-Core Ballistic Helmet + ARC Side Rails + NVG Shroud + Goggles
                drawChild(headMat, meshes.altynHelmet, 0f, 0.140f, 0.004f, 0.286f, 0.265f, 0.294f, r = 0.25f, g = 0.28f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.beveledBox, 0f, 0.188f, 0.144f, 0.056f, 0.062f, 0.030f, rotX = -14f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.beveledBox, -0.138f, 0.148f, 0.018f, 0.022f, 0.036f, 0.125f, r = 0.16f, g = 0.17f, b = 0.19f, matId = MaterialIds.MAT_GUNMETAL)
                drawChild(headMat, meshes.beveledBox, 0.138f, 0.148f, 0.018f, 0.022f, 0.036f, 0.125f, r = 0.16f, g = 0.17f, b = 0.19f, matId = MaterialIds.MAT_GUNMETAL)
                drawChild(headMat, meshes.altynVisor, 0f, 0.162f, 0.018f, 0.284f, 0.062f, 0.292f, rotX = -8f, r = 0.06f, g = 0.13f, b = 0.20f, matId = MaterialIds.MAT_VISOR_GLASS)
            }
            else -> {
                // Lv3 ZONE ZERO VANGUARD HELMET:
                drawChild(headMat, meshes.altynHelmet, 0f, 0.138f, 0.002f, 0.302f, 0.288f, 0.312f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.062f, 0.016f, 0.292f, 0.098f, 0.304f, rotX = 8f, r = 0.22f, g = 0.24f, b = 0.27f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.122f, 0.024f, 0.288f, 0.072f, 0.310f, rotX = 2f, r = 0.06f, g = 0.26f, b = 0.36f, matId = MaterialIds.MAT_VISOR_GLASS)
                if (spec.ultraDetail) {
                    drawChild(headMat, meshes.beveledBox, 0f, 0.204f, 0.136f, 0.068f, 0.056f, 0.044f, rotX = -18f, r = 0.14f, g = 0.15f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    for (nx in floatArrayOf(-0.044f, 0.044f)) {
                        drawChild(headMat, meshes.cylinder, nx, 0.236f, 0.152f, 0.046f, 0.105f, 0.046f, rotX = 52f, r = 0.12f, g = 0.13f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                        drawChild(headMat, meshes.cylinder, nx, 0.266f, 0.194f, 0.038f, 0.016f, 0.038f, rotX = 52f, r = 0.06f, g = 0.56f, b = 0.68f, matId = MaterialIds.MAT_VISOR_GLASS)
                    }
                    drawChild(headMat, meshes.beveledBox, -0.150f, 0.130f, 0.022f, 0.024f, 0.042f, 0.118f, r = 0.28f, g = 0.30f, b = 0.34f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    drawChild(headMat, meshes.beveledBox, 0.150f, 0.130f, 0.022f, 0.024f, 0.042f, 0.118f, r = 0.28f, g = 0.30f, b = 0.34f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    drawChild(headMat, meshes.backpack, 0f, 0.115f, -0.154f, 0.098f, 0.066f, 0.048f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                }
            }
        }

        // ====================================================================
        // 6. WEAPON RIG & 2-BONE ANALYTICAL IK ARMS WITH SCULPTED HANDS!
        // ====================================================================
        val effectiveWeapon = when {
            holdingShieldInHand -> null
            spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.K98 -> WeaponClass.SNIPER
            spec.isLobbyHeroPose -> WeaponClass.ASSAULT_RIFLE
            else -> spec.weaponClass
        }

        // Exact Shoulder Sockets in Torso Local Space
        val shRX = 0.228f; val shRY = 0.485f + breathe; val shRZ = 0.005f
        val shLX = -0.228f; val shLY = 0.485f + breathe; val shLZ = 0.005f
        val upperArmLen = 0.285f
        val forearmLen = 0.275f

        val handRX: Float; val handRY: Float; val handRZ: Float
        val handLX: Float; val handLY: Float; val handLZ: Float

        if (holdingShieldInHand) {
            handLX = -0.205f; handLY = 0.285f + breathe; handLZ = 0.295f
            handRX = 0.235f; handRY = 0.195f + breathe; handRZ = 0.225f

            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, handLX - 0.02f, handLY + 0.03f, handLZ + 0.08f)
            Matrix.rotateM(localMat, 0, 26f, 0f, 1f, 0f)
            Matrix.rotateM(localMat, 0, -6f, 1f, 0f, 0f)
            Matrix.multiplyMM(weaponMat, 0, torsoMat, 0, localMat, 0)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0f, 0f, 0.44f, 0.72f, 0.042f, r = 0.16f, g = 0.18f, b = 0.21f, matId = MaterialIds.MAT_CAST_IRON, texId = textures.metalWearTex)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.18f, 0.018f, 0.26f, 0.095f, 0.024f, r = 0.07f, g = 0.26f, b = 0.36f, matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(weaponMat, meshes.beveledBox, 0f, -0.14f, 0.020f, 0.30f, 0.045f, 0.014f, r = tie[0], g = tie[1], b = tie[2], matId = MaterialIds.MAT_GUNMETAL)
        } else if (effectiveWeapon != null) {
            val weaponSwayY = if (spec.isMoving && spec.alive) -abs(strideSin) * 0.014f else sin(spec.idleTime * 1.4f) * 0.005f
            val weaponSwayX = if (spec.isMoving && spec.alive) strideSin * 0.018f else cos(spec.idleTime * 0.9f) * 0.004f
            Matrix.setIdentityM(localMat, 0)
            if (spec.isLobbyHeroPose) {
                Matrix.translateM(localMat, 0, 0.035f + weaponSwayX, 0.255f + breathe + weaponSwayY, 0.265f)
                Matrix.rotateM(localMat, 0, -52f + sin(spec.idleTime * 0.8f) * 1.2f, 0f, 1f, 0f)
                Matrix.rotateM(localMat, 0, 14f, 1f, 0f, 0f)
                Matrix.rotateM(localMat, 0, 6f, 0f, 0f, 1f)
            } else {
                val aimLift = if (spec.isAiming || spec.isShooting) 0.055f else 0f
                val sprintCant = if (spec.isSprinting && !spec.isAiming && !spec.isShooting) -24f else 0f
                Matrix.translateM(localMat, 0, 0.135f + weaponSwayX, 0.305f + breathe + aimLift + weaponSwayY, 0.315f + recoilKick)
                Matrix.rotateM(localMat, 0, (if (spec.isAiming) 6f else -14f) + sprintCant, 0f, 1f, 0f)
                Matrix.rotateM(localMat, 0, (if (spec.isAiming) -2f else 6f) - spec.aimPitchDeg * 0.65f, 1f, 0f, 0f)
            }
            tmpVec[0] = 0f; tmpVec[1] = -0.075f; tmpVec[2] = -0.095f; tmpVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, localMat, 0, tmpVec, 0)
            handRX = outVec[0]; handRY = outVec[1]; handRZ = outVec[2]

            tmpVec[0] = 0f; tmpVec[1] = -0.030f; tmpVec[2] = 0.235f; tmpVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, localMat, 0, tmpVec, 0)
            handLX = outVec[0]; handLY = outVec[1]; handLZ = outVec[2]

            Matrix.multiplyMM(weaponMat, 0, torsoMat, 0, localMat, 0)
            drawDetailedWeapon(weaponMat, effectiveWeapon, spec.hasScope, spec.isSilenced, spec.ultraDetail, ::drawChild)
        } else {
            val swing = if (spec.alive && spec.isMoving) strideSin * (if (spec.isSprinting) 0.32f else 0.22f) else 0f
            handRX = 0.255f; handRY = 0.02f + breathe + max(0f, -swing) * 0.18f; handRZ = -swing
            handLX = -0.255f; handLY = 0.02f + breathe + max(0f, swing) * 0.18f; handLZ = swing
        }

        // Solve Exact 2-Bone IK for Right & Left Elbows in Torso Local Space!
        val elbowR = FloatArray(3)
        val elbowL = FloatArray(3)
        solveTwoBoneIK(shRX, shRY, shRZ, handRX, handRY, handRZ, 0.46f, 0.16f, -0.18f, upperArmLen, forearmLen, elbowR)
        solveTwoBoneIK(shLX, shLY, shLZ, handLX, handLY, handLZ, -0.44f, 0.12f, 0.04f, upperArmLen, forearmLen, elbowL)

        // Rounded Anatomical Deltoid Caps + Contoured Sleeve Insignia Patch
        drawChild(torsoMat, meshes.sphere, shRX, shRY, shRZ, 0.146f, 0.146f, 0.146f, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        drawChild(torsoMat, meshes.sphere, shLX, shLY, shLZ, 0.146f, 0.146f, 0.146f, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.armorPad, shLX - 0.070f, shLY - 0.028f, shLZ, 0.072f, 0.056f, 0.020f, rotY = -90f, rotZ = 10f, r = tie[0] * 0.85f, g = tie[1] * 0.85f, b = tie[2] * 0.85f, matId = MaterialIds.MAT_CLOTH)
        }

        // Right Arm: Rolled Sleeve -> Muscular Tanned Forearm -> Sculpted Tactical Gloved Hand
        drawBone(torsoMat, meshes.upperArm, shRX, shRY, shRZ, elbowR[0], elbowR[1], elbowR[2], 0.122f, 0.122f, shirt[0], shirt[1], shirt[2], MaterialIds.MAT_CLOTH, textures.shirtTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.sphere, elbowR[0], elbowR[1], elbowR[2], 0.105f, 0.105f, 0.105f, r = shirt[0] * 0.90f, g = shirt[1] * 0.90f, b = shirt[2] * 0.90f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        }
        drawBone(torsoMat, meshes.forearm, elbowR[0], elbowR[1], elbowR[2], handRX, handRY, handRZ, 0.096f, 0.096f, skinR, skinG, skinB, MaterialIds.MAT_SKIN)
        drawChild(torsoMat, meshes.hand, handRX, handRY, handRZ, 0.088f, 0.108f, 0.095f, rotX = 72f, rotY = -12f, r = gloveR, g = gloveG, b = gloveB, matId = MaterialIds.MAT_CLOTH)

        // Left Arm: Rolled Sleeve -> Muscular Forearm + Tactical Wrist GPS -> Sculpted Gloved Hand
        drawBone(torsoMat, meshes.upperArm, shLX, shLY, shLZ, elbowL[0], elbowL[1], elbowL[2], 0.122f, 0.122f, shirt[0], shirt[1], shirt[2], MaterialIds.MAT_CLOTH, textures.shirtTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.sphere, elbowL[0], elbowL[1], elbowL[2], 0.105f, 0.105f, 0.105f, r = shirt[0] * 0.90f, g = shirt[1] * 0.90f, b = shirt[2] * 0.90f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
            val wx = elbowL[0] * 0.24f + handLX * 0.76f
            val wy = elbowL[1] * 0.24f + handLY * 0.76f
            val wz = elbowL[2] * 0.24f + handLZ * 0.76f
            drawChild(torsoMat, meshes.cylinder, wx, wy, wz, 0.088f, 0.056f, 0.088f, r = 0.12f, g = 0.13f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.beveledBox, wx - 0.008f, wy + 0.032f, wz + 0.005f, 0.052f, 0.014f, 0.060f, r = 0.08f, g = 0.72f, b = 0.88f, matId = MaterialIds.MAT_VISOR_GLASS)
        }
        drawBone(torsoMat, meshes.forearm, elbowL[0], elbowL[1], elbowL[2], handLX, handLY, handLZ, 0.096f, 0.096f, skinR, skinG, skinB, MaterialIds.MAT_SKIN)
        drawChild(torsoMat, meshes.hand, handLX, handLY, handLZ, 0.088f, 0.108f, 0.095f, rotX = 72f, rotY = 12f, r = gloveR, g = gloveG, b = gloveB, matId = MaterialIds.MAT_CLOTH)

        // ====================================================================
        // 7. MULTI-CELL RECTANGULAR RAM-AIR MILITARY PARACHUTE & 4 SUSPENSION RISERS
        // ====================================================================
        if (spec.dropPhase == DropPhase.PARACHUTE) {
            val prC = spec.parachuteRgb
            // 5 Arched Airfoil Canopy Cells
            val cellX = floatArrayOf(-1.82f, -0.92f, 0f, 0.92f, 1.82f)
            val cellY = floatArrayOf(3.52f, 3.74f, 3.84f, 3.74f, 3.52f)
            val cellRotZ = floatArrayOf(18f, 8f, 0f, -8f, -18f)
            for (ci in cellX.indices) {
                val shade = if (ci % 2 == 0) 1.0f else 0.78f
                drawChild(rootMat, meshes.beveledBox, cellX[ci], cellY[ci], 0f, 0.92f, 0.34f, 2.15f, rotZ = cellRotZ[ci], r = prC[0] * shade, g = prC[1] * shade, b = prC[2] * shade, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            }
            // 4 Taut Kevlar Suspension Riser Cords to Shoulder Harness
            drawBone(rootMat, meshes.upperArm, -0.22f, 1.48f, 0.05f, -1.65f, 3.45f, 0.42f, 0.024f, 0.024f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
            drawBone(rootMat, meshes.upperArm, -0.22f, 1.48f, -0.05f, -1.65f, 3.45f, -0.42f, 0.024f, 0.024f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
            drawBone(rootMat, meshes.upperArm, 0.22f, 1.48f, 0.05f, 1.65f, 3.45f, 0.42f, 0.024f, 0.024f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
            drawBone(rootMat, meshes.upperArm, 0.22f, 1.48f, -0.05f, 1.65f, 3.45f, -0.42f, 0.024f, 0.024f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
        }

        // Dynamic 3D Muzzle Flash Star when firing!
        if (spec.isShooting && effectiveWeapon != null && !spec.isLobbyHeroPose) {
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.02f, 0.78f, 0.26f, 0.07f, 0.22f, rotZ = 35f, r = 1.0f, g = 0.82f, b = 0.34f, matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.02f, 0.78f, 0.07f, 0.26f, 0.22f, rotZ = -35f, r = 1.0f, g = 0.72f, b = 0.22f, matId = MaterialIds.MAT_VISOR_GLASS)
        }

        // Reset texture unit flag cleanly for non-soldier world passes
        GLES30.glUniform1f(uUseTex, 0f)
    }

    private fun drawDetailedWeapon(
        parentMat: FloatArray,
        wc: WeaponClass,
        hasScope: Boolean,
        isSilenced: Boolean,
        ultraDetail: Boolean,
        drawChild: (
            FloatArray, GpuMesh,
            Float, Float, Float,
            Float, Float, Float,
            Float, Float, Float,
            Float, Float, Float,
            Int, Int
        ) -> Unit
    ) {
        val isKar98k = wc == WeaponClass.SNIPER || wc == WeaponClass.MARKSMAN
        val isHeavy = wc == WeaponClass.ROCKET_LAUNCHER || wc == WeaponClass.LMG
        val barrelLen = when (wc) {
            WeaponClass.SNIPER, WeaponClass.MARKSMAN -> 0.86f
            WeaponClass.ROCKET_LAUNCHER -> 1.02f
            WeaponClass.ASSAULT_RIFLE, WeaponClass.LMG, WeaponClass.SHOTGUN -> 0.56f
            else -> 0.30f
        }
        val gunMetal = floatArrayOf(0.20f, 0.22f, 0.24f)
        val darkSteel = floatArrayOf(0.13f, 0.14f, 0.16f)
        val woodRgb = floatArrayOf(0.42f, 0.26f, 0.15f)

        if (isKar98k) {
            // Iconic PUBG Wooden-Stock Kar98k Bolt-Action Sniper Rifle!
            drawChild(parentMat, meshes.beveledBox, 0f, -0.01f, 0.05f, 0.058f, 0.088f, 0.56f, 0f, 0f, 0f, woodRgb[0], woodRgb[1], woodRgb[2], MaterialIds.MAT_WOOD_CRATE, 0)
            drawChild(parentMat, meshes.beveledBox, 0f, -0.04f, -0.28f, 0.052f, 0.115f, 0.28f, -10f, 0f, 0f, woodRgb[0] * 0.92f, woodRgb[1] * 0.92f, woodRgb[2] * 0.92f, MaterialIds.MAT_WOOD_CRATE, 0)
            drawChild(parentMat, meshes.cylinder, 0f, 0.025f, 0.34f, 0.032f, barrelLen, 0.032f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            // Bolt Handle
            drawChild(parentMat, meshes.cylinder, 0.045f, 0.020f, -0.04f, 0.018f, 0.065f, 0.018f, 0f, 0f, 65f, 0.58f, 0.60f, 0.64f, MaterialIds.MAT_GUNMETAL, 0)
        } else {
            // Iconic PUBG M416 Tactical Assault Rifle (Receiver, Picatinny Rail, Quad Handguard, Mag, Foregrip, Stock!)
            drawChild(parentMat, meshes.beveledBox, 0f, 0f, 0.0f, 0.068f, 0.098f, 0.34f, 0f, 0f, 0f, gunMetal[0], gunMetal[1], gunMetal[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, 0.054f, 0.06f, 0.040f, 0.020f, 0.44f, 0f, 0f, 0f, 0.28f, 0.30f, 0.33f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, 0.010f, 0.26f, 0.062f, 0.078f, 0.25f, 0f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            // Steel Barrel + Flash Hider
            val barrelZ = 0.22f + barrelLen * 0.44f
            drawChild(parentMat, meshes.cylinder, 0f, 0.020f, barrelZ, if (isHeavy) 0.062f else 0.032f, barrelLen, if (isHeavy) 0.062f else 0.032f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            // Curved STANAG 5.56 Magazine + Pistol Grip
            drawChild(parentMat, meshes.beveledBox, 0f, -0.108f, 0.082f, 0.044f, 0.172f, 0.068f, 16f, 0f, 0f, 0.22f, 0.23f, 0.25f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, -0.088f, -0.092f, 0.042f, 0.122f, 0.054f, -20f, 0f, 0f, 0.14f, 0.15f, 0.16f, MaterialIds.MAT_CLOTH, 0)
            if (ultraDetail && barrelLen > 0.4f) {
                // Vertical Tactical Foregrip (where left IK hand grips!)
                drawChild(parentMat, meshes.beveledBox, 0f, -0.052f, 0.235f, 0.038f, 0.086f, 0.042f, 10f, 0f, 0f, 0.16f, 0.17f, 0.19f, MaterialIds.MAT_CLOTH, 0)
                // Buffer Tube + Collapsible M416 Tactical Stock
                drawChild(parentMat, meshes.cylinder, 0f, 0.015f, -0.235f, 0.038f, 0.22f, 0.038f, 90f, 0f, 0f, gunMetal[0], gunMetal[1], gunMetal[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
                drawChild(parentMat, meshes.beveledBox, 0f, -0.012f, -0.335f, 0.054f, 0.128f, 0.112f, 0f, 0f, 0f, 0.16f, 0.17f, 0.19f, MaterialIds.MAT_CLOTH, 0)
            }
        }

        // Top Rail Optic: Variable 2x/4x/8x Tactical Scope with Cantilever Rings, Elevation/Windage Turrets & Coated Glass
        if (hasScope || isKar98k) {
            val scopeLen = if (isKar98k) 0.36f else 0.24f
            // Main optical tube + widened front objective bell
            drawChild(parentMat, meshes.cylinder, 0f, 0.098f, 0.01f, 0.052f, scopeLen, 0.052f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.cylinder, 0f, 0.098f, 0.01f + scopeLen * 0.36f, 0.068f, scopeLen * 0.30f, 0.068f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            // Coated Sapphire-Cyan Objective Lens
            drawChild(parentMat, meshes.cylinder, 0f, 0.098f, 0.01f + scopeLen * 0.51f, 0.060f, 0.016f, 0.060f, 90f, 0f, 0f, 0.08f, 0.42f, 0.58f, MaterialIds.MAT_VISOR_GLASS, 0)
            if (ultraDetail) {
                // Dual Picatinny Cantilever Mount Rings + Elevation & Windage Zeroing Turrets
                drawChild(parentMat, meshes.beveledBox, 0f, 0.072f, -0.04f, 0.058f, 0.036f, 0.028f, 0f, 0f, 0f, 0.16f, 0.18f, 0.20f, MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.beveledBox, 0f, 0.072f, 0.06f, 0.058f, 0.036f, 0.028f, 0f, 0f, 0f, 0.16f, 0.18f, 0.20f, MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.cylinder, 0f, 0.132f, 0.01f, 0.024f, 0.026f, 0.024f, 0f, 0f, 0f, 0.22f, 0.24f, 0.26f, MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.cylinder, 0.034f, 0.098f, 0.01f, 0.022f, 0.022f, 0.022f, 0f, 0f, 90f, 0.22f, 0.24f, 0.26f, MaterialIds.MAT_GUNMETAL, 0)
            }
        } else if (ultraDetail) {
            drawChild(parentMat, meshes.beveledBox, 0f, 0.086f, 0.02f, 0.048f, 0.048f, 0.082f, 0f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, 0)
        }

        // Rail-Mounted PEQ-15 Tactical Laser Module & Folded Bipod on Long Rifles
        if (ultraDetail && barrelLen > 0.45f) {
            drawChild(parentMat, meshes.beveledBox, 0.036f, 0.048f, 0.28f, 0.032f, 0.026f, 0.088f, 0f, 0f, 0f, 0.34f, 0.31f, 0.24f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.sphere, 0.036f, 0.048f, 0.326f, 0.012f, 0.012f, 0.012f, 0f, 0f, 0f, 0.92f, 0.16f, 0.20f, MaterialIds.MAT_VISOR_GLASS, 0)
            if (isKar98k || wc == WeaponClass.LMG) {
                drawChild(parentMat, meshes.cylinder, -0.028f, -0.036f, 0.40f, 0.014f, 0.16f, 0.014f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.cylinder, 0.028f, -0.036f, 0.40f, 0.014f, 0.16f, 0.014f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, 0)
            }
        }

        // Cylindrical Tactical Suppressor
        if (isSilenced) {
            val muzZ = 0.22f + barrelLen * 0.94f
            drawChild(parentMat, meshes.cylinder, 0f, 0.022f, muzZ, 0.056f, 0.23f, 0.056f, 90f, 0f, 0f, 0.12f, 0.12f, 0.14f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
        }
    }
}
