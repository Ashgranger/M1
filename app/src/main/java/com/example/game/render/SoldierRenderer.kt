package com.example.game.render

import android.opengl.GLES30
import android.opengl.Matrix
import com.example.game.config.AvatarBodyType
import com.example.game.config.AvatarFacewear
import com.example.game.config.AvatarHairStyle
import com.example.game.config.AvatarOutfitStyle
import com.example.game.config.AvatarProfile
import com.example.game.config.WeaponClass
import com.example.game.entities.Actor
import com.example.game.entities.DropPhase
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// SECTION: HIGH-DETAIL SKELETAL 2-BONE IK PUBG / FREE FIRE HERO AVATAR RENDERER
// ============================================================================

enum class LobbyWeaponPose(val label: String) {
    VX47("VX-47"),
    K98("K-98"),
    COOL("COOL"),
    SALUTE("SALUTE"),
    SHIELD("SHIELD")
}

class SoldierMeshes {
    val cube: GpuMesh = MeshFactory.createUnitCube()
    val beveledBox: GpuMesh = MeshFactory.createBeveledBoxMesh(10, 18)
    val sphere: GpuMesh = MeshFactory.createSphereMesh(16, 22)

    // Sculpted Male & Female Hero Heads + 5 3D Hairstyles + Facewear
    val headMale: GpuMesh = AvatarMeshFactory.createHeroHeadMesh(isFemale = false)
    val headFemale: GpuMesh = AvatarMeshFactory.createHeroHeadMesh(isFemale = true)
    val hairUndercut: GpuMesh = AvatarMeshFactory.createLayeredUndercutHairMesh()
    val hairRonin: GpuMesh = AvatarMeshFactory.createSpikyRoninHairMesh()
    val hairPonytail: GpuMesh = AvatarMeshFactory.createHighPonytailHairMesh()
    val hairBob: GpuMesh = AvatarMeshFactory.createValkyrieBobHairMesh()
    val hairBeanie: GpuMesh = AvatarMeshFactory.createReconBeanieMesh()
    val shades: GpuMesh = AvatarMeshFactory.createTacticalShadesMesh()
    val skullMask: GpuMesh = AvatarMeshFactory.createSkullMaskMesh()
    val cyberVisor: GpuMesh = AvatarMeshFactory.createCyberVisorMesh()

    // Sleek 8-Head Athletic Male & Female Body Meshes + Outfit Pieces
    val torsoMale: GpuMesh = AvatarMeshFactory.createHeroTorsoMesh(isFemale = false)
    val torsoFemale: GpuMesh = AvatarMeshFactory.createHeroTorsoMesh(isFemale = true)
    val pelvisMale: GpuMesh = AvatarMeshFactory.createHeroPelvisMesh(isFemale = false)
    val pelvisFemale: GpuMesh = AvatarMeshFactory.createHeroPelvisMesh(isFemale = true)
    val plateCarrierMale: GpuMesh = AvatarMeshFactory.createSleekPlateCarrierMesh(isFemale = false)
    val plateCarrierFemale: GpuMesh = AvatarMeshFactory.createSleekPlateCarrierMesh(isFemale = true)
    val head: GpuMesh get() = headMale
    val torso: GpuMesh get() = torsoMale
    val plateCarrier: GpuMesh get() = plateCarrierMale
    val stormCollar: GpuMesh = AvatarMeshFactory.createHighStormCollarMesh()
    val trenchSkirt: GpuMesh = AvatarMeshFactory.createTrenchCoatSkirtMesh()
    val armorPad: GpuMesh = AvatarMeshFactory.createSolidArmorPadMesh(6, 10)

    val backpack: GpuMesh = MeshFactory.createSculptedBackpackMesh(14, 24)
    val boot: GpuMesh = MeshFactory.createAnatomicalBootMesh(20)
    val hand: GpuMesh = MeshFactory.createSculptedHandMesh(10, 16)

    // Sleek athletic tapered limbs (zero chunky sausage overlap!)
    val thigh: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.50f, midBulgeRad = 0.52f, botRad = 0.35f, slices = 20,
        musclePeakV = 0.34f, posteriorBulge = 0.042f, clothFolds = true
    )
    val calf: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.39f, midBulgeRad = 0.44f, botRad = 0.28f, slices = 20,
        musclePeakV = 0.28f, posteriorBulge = 0.072f, clothFolds = true
    )
    val upperArm: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.48f, midBulgeRad = 0.46f, botRad = 0.35f, slices = 18,
        musclePeakV = 0.36f, posteriorBulge = 0.028f, clothFolds = false
    )
    val forearm: GpuMesh = MeshFactory.createTaperedLimbMesh(
        topRad = 0.39f, midBulgeRad = 0.37f, botRad = 0.26f, slices = 18,
        musclePeakV = 0.24f, posteriorBulge = 0.020f, clothFolds = false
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
    val shirtRgb: FloatArray = floatArrayOf(0.24f, 0.28f, 0.25f),
    val tieAccentRgb: FloatArray = floatArrayOf(0.14f, 0.78f, 0.92f),
    val parachuteRgb: FloatArray = floatArrayOf(0.22f, 0.30f, 0.42f),
    val armorLevel: Int = 0,
    val helmetLevel: Int = 0,
    val backpackLevel: Int = 1,
    val weaponClass: WeaponClass? = WeaponClass.ASSAULT_RIFLE,
    val weaponAccentRgb: FloatArray = floatArrayOf(0.24f, 0.26f, 0.29f),
    val hasScope: Boolean = true,
    val isSilenced: Boolean = false,
    val hasSecondaryWeapon: Boolean = true,
    val hasFryingPan: Boolean = true,
    val ultraDetail: Boolean = true,
    val avatar: AvatarProfile = AvatarProfile()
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
            ultraDetail = ultraDetail,
            avatar = a.avatar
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
            val uyx = -dx / len; val uyy = -dy / len; val uyz = -dz / len
            val refX: Float; val refY: Float; val refZ: Float
            if (abs(uyz) < 0.90f) {
                refX = 0f; refY = 0f; refZ = 1f
            } else {
                refX = 1f; refY = 0f; refZ = 0f
            }
            var xx = uyy * refZ - uyz * refY
            var xy = uyz * refX - uyx * refZ
            var xz = uyx * refY - uyy * refX
            val xLen = sqrt(xx * xx + xy * xy + xz * xz).coerceAtLeast(1e-5f)
            xx /= xLen; xy /= xLen; xz /= xLen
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
        // AVATAR PROFILE & TRUE 8-HEAD ATHLETIC MALE / FEMALE PROPORTIONS
        // ====================================================================
        val avatar = spec.avatar
        val isFemale = avatar.bodyEnum() == AvatarBodyType.FEMALE
        val skinTone = avatar.skinToneEnum().rgb
        val hairStyle = avatar.hairStyleEnum()
        val hairCol = avatar.hairColorEnum().rgb
        val facewear = avatar.facewearEnum()
        val outfitStyle = avatar.outfitStyleEnum()

        val skinR = skinTone[0]; val skinG = skinTone[1]; val skinB = skinTone[2]
        val shirt = spec.shirtRgb
        val accent = spec.tieAccentRgb
        val isBrightJacket = (shirt[0] + shirt[1] + shirt[2]) > 2.05f
        val pantsR = if (isBrightJacket) 0.14f else (shirt[0] * 0.36f + 0.07f).coerceIn(0.09f, 0.34f)
        val pantsG = if (isBrightJacket) 0.15f else (shirt[1] * 0.36f + 0.07f).coerceIn(0.09f, 0.34f)
        val pantsB = if (isBrightJacket) 0.18f else (shirt[2] * 0.38f + 0.08f).coerceIn(0.10f, 0.38f)

        val bootR = 0.15f; val bootG = 0.14f; val bootB = 0.14f
        val leatherR = 0.18f; val leatherG = 0.15f; val leatherB = 0.13f
        val gloveR = 0.12f; val gloveG = 0.13f; val gloveB = 0.15f

        val crouchDrop = if (spec.isCrouching) -0.32f else 0f
        val breathe = if (spec.alive) sin(spec.idleTime * 2.0f) * 0.007f else 0f
        val deathAngle = if (!spec.alive) (spec.deathTimer * 260f).coerceAtMost(88f) else 0f
        val recoilKick = if (spec.isShooting) -0.04f else 0f

        Matrix.setIdentityM(rootMat, 0)
        Matrix.translateM(rootMat, 0, spec.x, spec.y, spec.z)
        Matrix.rotateM(rootMat, 0, spec.yawDeg, 0f, 1f, 0f)
        if (deathAngle > 0f) Matrix.rotateM(rootMat, 0, deathAngle, 1f, 0f, 0f)

        // ====================================================================
        // 1. SLEEK ATHLETIC LOWER BODY & 2-BONE IK LEGS
        // ====================================================================
        val strideSin = if (spec.alive && spec.isMoving) sin(spec.animTime) else 0f
        val strideCos = if (spec.alive && spec.isMoving) cos(spec.animTime) else 0f
        val strideBounce = if (spec.isMoving && spec.alive) {
            abs(strideSin) * (if (spec.isSprinting) 0.042f else 0.026f)
        } else 0f
        val pelvisY = (if (isFemale) 0.945f else 0.965f) + crouchDrop + strideBounce
        val isCoolPose = spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.COOL
        val isSalutePose = spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.SALUTE

        val pelvisShiftX = when {
            isCoolPose -> (if (isFemale) 0.036f else 0.024f) + sin(spec.idleTime * 0.85f) * 0.006f
            spec.isLobbyHeroPose -> (if (isFemale) 0.024f else 0.016f) + sin(spec.idleTime * 0.85f) * 0.006f
            spec.isMoving && spec.alive -> strideSin * (if (spec.isSprinting) 0.024f else 0.016f)
            else -> sin(spec.idleTime * 0.9f) * 0.004f
        }
        val pelvisYawDeg = when {
            spec.isMoving && spec.alive -> strideSin * (if (spec.isSprinting) 9.0f else 5.5f)
            isCoolPose -> -10f
            else -> 0f
        }
        val thighLen = if (isFemale) 0.455f else 0.468f
        val calfLen = if (isFemale) 0.450f else 0.458f
        val hipHalfX = if (isFemale) 0.097f else 0.102f

        val hipLX = pelvisShiftX - hipHalfX; val hipLY = pelvisY - 0.022f; val hipLZ = strideSin * 0.018f
        val hipRX = pelvisShiftX + hipHalfX; val hipRY = pelvisY - 0.022f; val hipRZ = -strideSin * 0.018f

        val ankleLX: Float; val ankleLY: Float; val ankleLZ: Float; val bootYawL: Float; val bootPitchL: Float
        val ankleRX: Float; val ankleRY: Float; val ankleRZ: Float; val bootYawR: Float; val bootPitchR: Float
        if (spec.isLobbyHeroPose) {
            if (isCoolPose || isSalutePose) {
                // Heroic Free Fire / PUBG runway contrapposto stance!
                ankleLX = -0.145f; ankleLY = 0.092f; ankleLZ = 0.125f; bootYawL = -18f; bootPitchL = 0f
                ankleRX = 0.145f; ankleRY = 0.092f; ankleRZ = -0.065f; bootYawR = 22f; bootPitchR = 0f
            } else {
                ankleLX = -0.155f; ankleLY = 0.092f; ankleLZ = 0.110f; bootYawL = -16f; bootPitchL = 0f
                ankleRX = 0.160f; ankleRY = 0.092f; ankleRZ = -0.075f; bootYawR = 25f; bootPitchR = 0f
            }
        } else if (spec.alive && spec.isMoving) {
            val amp = if (spec.isSprinting) 0.36f else 0.23f
            val liftAmp = if (spec.isSprinting) 0.155f else 0.115f
            ankleLX = -0.112f; ankleLY = 0.092f + max(0f, strideCos) * liftAmp; ankleLZ = strideSin * amp; bootYawL = -4f
            ankleRX = 0.112f; ankleRY = 0.092f + max(0f, -strideCos) * liftAmp; ankleRZ = -strideSin * amp; bootYawR = 4f
            bootPitchL = (-strideSin * 18f + max(0f, strideCos) * 12f).coerceIn(-22f, 26f)
            bootPitchR = (strideSin * 18f + max(0f, -strideCos) * 12f).coerceIn(-22f, 26f)
        } else {
            ankleLX = -0.128f; ankleLY = 0.092f; ankleLZ = 0.055f; bootYawL = -9f; bootPitchL = 0f
            ankleRX = 0.128f; ankleRY = 0.092f; ankleRZ = -0.048f; bootYawR = 12f; bootPitchR = 0f
        }

        val kneeL = FloatArray(3)
        val kneeR = FloatArray(3)
        solveTwoBoneIK(hipLX, hipLY, hipLZ, ankleLX, ankleLY, ankleLZ, ankleLX - 0.04f, pelvisY * 0.55f, 0.56f, thighLen, calfLen, kneeL)
        solveTwoBoneIK(hipRX, hipRY, hipRZ, ankleRX, ankleRY, ankleRZ, ankleRX + 0.05f, pelvisY * 0.55f, 0.52f, thighLen, calfLen, kneeR)

        // Tailored Male / Female Pelvis
        val pelvisMesh = if (isFemale) meshes.pelvisFemale else meshes.pelvisMale
        val pelSx = if (isFemale) 0.348f else 0.352f
        val pelSz = if (isFemale) 0.244f else 0.252f
        drawChild(rootMat, pelvisMesh, pelvisShiftX, pelvisY - 0.016f, 0f, pelSx, 0.212f, pelSz, rotY = pelvisYawDeg, r = pantsR, g = pantsG, b = pantsB, matId = MaterialIds.MAT_CLOTH, texId = textures.pantsTex)

        // Sleek Athletic Legs (Slimmer thigh & calf radii for clean PUBG / Free Fire silhouette!)
        val thighRx = if (isFemale) 0.142f else 0.154f
        val thighRz = if (isFemale) 0.150f else 0.162f
        val calfRx = if (isFemale) 0.114f else 0.126f
        val calfRz = if (isFemale) 0.122f else 0.136f

        // Left Leg
        drawBone(rootMat, meshes.thigh, hipLX, hipLY, hipLZ, kneeL[0], kneeL[1], kneeL[2], thighRx, thighRz, pantsR, pantsG, pantsB, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawBone(rootMat, meshes.calf, kneeL[0], kneeL[1], kneeL[2], ankleLX, ankleLY, ankleLZ, calfRx, calfRz, pantsR * 0.94f, pantsG * 0.94f, pantsB * 0.94f, MaterialIds.MAT_CLOTH, textures.pantsTex)
        // Double-sided solid Crye Kneepad + side accent stripe
        drawChild(rootMat, meshes.armorPad, kneeL[0], kneeL[1], kneeL[2] + 0.046f, 0.112f, 0.116f, 0.056f, rotX = 6f, rotY = bootYawL * 0.5f, r = 0.14f, g = 0.15f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
        if (spec.ultraDetail) {
            drawChild(rootMat, meshes.cylinder, kneeL[0], kneeL[1] + 0.022f, kneeL[2], calfRx * 1.12f, 0.016f, calfRz * 1.12f, r = 0.11f, g = 0.12f, b = 0.14f, matId = MaterialIds.MAT_CLOTH)
            val pocketX = (hipLX + kneeL[0]) * 0.5f - (if (isFemale) 0.068f else 0.074f)
            val pocketY = (hipLY + kneeL[1]) * 0.5f - 0.01f
            val pocketZ = (hipLZ + kneeL[2]) * 0.5f
            drawChild(rootMat, meshes.armorPad, pocketX, pocketY, pocketZ, 0.098f, 0.138f, 0.042f, rotY = -90f, r = pantsR * 0.85f, g = pantsG * 0.85f, b = pantsB * 0.85f, matId = MaterialIds.MAT_CLOTH, texId = textures.pantsTex)
        }

        // Right Leg + Sleek Tactical Drop-Leg Holster
        drawBone(rootMat, meshes.thigh, hipRX, hipRY, hipRZ, kneeR[0], kneeR[1], kneeR[2], thighRx, thighRz, pantsR, pantsG, pantsB, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawBone(rootMat, meshes.calf, kneeR[0], kneeR[1], kneeR[2], ankleRX, ankleRY, ankleRZ, calfRx, calfRz, pantsR * 0.94f, pantsG * 0.94f, pantsB * 0.94f, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawChild(rootMat, meshes.armorPad, kneeR[0], kneeR[1], kneeR[2] + 0.046f, 0.112f, 0.116f, 0.056f, rotX = 6f, rotY = bootYawR * 0.5f, r = 0.14f, g = 0.15f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
        if (spec.ultraDetail) {
            drawChild(rootMat, meshes.cylinder, kneeR[0], kneeR[1] + 0.022f, kneeR[2], calfRx * 1.12f, 0.016f, calfRz * 1.12f, r = 0.11f, g = 0.12f, b = 0.14f, matId = MaterialIds.MAT_CLOTH)
            val hMidX = (hipRX + kneeR[0]) * 0.5f
            val hMidY = (hipRY + kneeR[1]) * 0.5f
            val hMidZ = (hipRZ + kneeR[2]) * 0.5f
            drawChild(rootMat, meshes.cylinder, hMidX, hMidY + 0.042f, hMidZ, thighRx * 1.06f, 0.020f, thighRz * 1.06f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, hMidX, hMidY - 0.040f, hMidZ, thighRx * 0.98f, 0.018f, thighRz * 0.98f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.beveledBox, hMidX + thighRx * 0.52f, hMidY, hMidZ + 0.01f, 0.044f, 0.142f, 0.082f, rotX = 8f, r = 0.13f, g = 0.14f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(rootMat, meshes.beveledBox, hMidX + thighRx * 0.55f, hMidY + 0.072f, hMidZ - 0.018f, 0.030f, 0.070f, 0.060f, rotX = -24f, r = 0.22f, g = 0.19f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL)
        }

        // Lace-Up Tactical Combat Boots (with crisp bootTex laces & eyelets!)
        fun drawBoot(ax: Float, ay: Float, az: Float, yaw: Float, pitch: Float) {
            val bootMat = FloatArray(16)
            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, ax, ay - 0.092f, az)
            Matrix.rotateM(localMat, 0, yaw, 0f, 1f, 0f)
            if (pitch != 0f) Matrix.rotateM(localMat, 0, pitch, 1f, 0f, 0f)
            Matrix.multiplyMM(bootMat, 0, rootMat, 0, localMat, 0)
            val bs = if (isFemale) 0.90f else 1.0f
            drawChild(bootMat, meshes.boot, 0f, 0f, 0.032f, 0.130f * bs, 0.215f, 0.138f * bs, r = bootR * 1.45f, g = bootG * 1.45f, b = bootB * 1.45f, matId = MaterialIds.MAT_CLOTH, texId = textures.bootTex)
            drawChild(bootMat, meshes.boot, 0f, -0.002f, 0.032f, 0.136f * bs, 0.038f, 0.144f * bs, r = 0.06f, g = 0.06f, b = 0.07f, matId = MaterialIds.MAT_DEFAULT)
        }
        drawBoot(ankleLX, ankleLY, ankleLZ, bootYawL, bootPitchL)
        drawBoot(ankleRX, ankleRY, ankleRZ, bootYawR, bootPitchR)

        // ====================================================================
        // 2. ATHLETIC SPINE, MALE/FEMALE TORSO & 4 DISTINCT OUTFIT STYLES
        // ====================================================================
        val torsoTwistDeg = when {
            isCoolPose -> -20f + sin(spec.idleTime * 0.85f) * 1.4f
            isSalutePose -> -8f + sin(spec.idleTime * 0.85f) * 1.0f
            spec.isLobbyHeroPose -> -16f + sin(spec.idleTime * 0.9f) * 1.5f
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
        val torsoRollDeg = if (spec.isMoving && spec.alive) strideSin * (if (spec.isSprinting) 2.6f else 1.4f) else 0f
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, pelvisShiftX, pelvisY + 0.036f, 0f)
        Matrix.rotateM(localMat, 0, torsoTwistDeg, 0f, 1f, 0f)
        if (torsoPitchDeg != 0f) Matrix.rotateM(localMat, 0, torsoPitchDeg, 1f, 0f, 0f)
        if (torsoRollDeg != 0f) Matrix.rotateM(localMat, 0, torsoRollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(torsoMat, 0, rootMat, 0, localMat, 0)

        // Sleek Utility Belt + Metallic Cobra Buckle
        val beltSx = if (isFemale) 0.305f else 0.342f
        val beltSz = if (isFemale) 0.218f else 0.238f
        drawChild(torsoMat, meshes.cylinder, 0f, 0.008f, 0f, beltSx, 0.052f, beltSz, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
        drawChild(torsoMat, meshes.beveledBox, 0f, 0.008f, beltSz * 0.51f, 0.064f, 0.044f, 0.018f, r = 0.72f, g = 0.62f, b = 0.36f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)

        // Sculpted Sleek Male / Female Hero Torso
        val torsoMesh = if (isFemale) meshes.torsoFemale else meshes.torsoMale
        val torsoSx = if (isFemale) 0.392f else 0.438f
        val torsoSy = if (isFemale) 0.532f else 0.556f
        val torsoSz = if (isFemale) 0.382f else 0.414f
        drawChild(torsoMat, torsoMesh, 0f, torsoSy * 0.515f + breathe, 0f, torsoSx, torsoSy, torsoSz, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)

        // Outfit-Style Signature Hero Silhouettes!
        when (outfitStyle) {
            AvatarOutfitStyle.COMBAT_JACKET -> {
                // Crisp folded spec-ops collar + draped tactical accent scarf
                drawChild(torsoMat, meshes.cylinder, 0f, torsoSy * 0.96f + breathe, 0.004f, if (isFemale) 0.132f else 0.148f, 0.058f, if (isFemale) 0.132f else 0.148f, rotX = 7f, r = shirt[0] * 0.78f, g = shirt[1] * 0.78f, b = shirt[2] * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
                drawChild(torsoMat, meshes.cylinder, 0f, torsoSy * 0.90f + breathe, 0.014f, if (isFemale) 0.168f else 0.186f, 0.054f, if (isFemale) 0.168f else 0.186f, rotX = 14f, r = accent[0] * 0.72f + 0.10f, g = accent[1] * 0.72f + 0.10f, b = accent[2] * 0.72f + 0.10f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            }
            AvatarOutfitStyle.STREET_BOMBER -> {
                // Popped high street-bomber storm collar + vibrant neon/gold chest stripe trim + waist rib band
                drawChild(torsoMat, meshes.stormCollar, 0f, torsoSy * 0.97f + breathe, -0.004f, if (isFemale) 0.195f else 0.215f, 0.115f, if (isFemale) 0.195f else 0.215f, r = shirt[0] * 0.85f, g = shirt[1] * 0.85f, b = shirt[2] * 0.85f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
                drawChild(torsoMat, meshes.cylinder, 0f, 0.055f + breathe, 0f, beltSx * 1.05f, 0.054f, beltSz * 1.04f, r = 0.10f, g = 0.11f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
                // Signature racing accent piping across chest shoulders
                drawChild(torsoMat, meshes.armorPad, -torsoSx * 0.26f, torsoSy * 0.80f + breathe, torsoSz * 0.26f, 0.095f, 0.024f, 0.032f, rotZ = -18f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
                drawChild(torsoMat, meshes.armorPad, torsoSx * 0.26f, torsoSy * 0.80f + breathe, torsoSz * 0.26f, 0.095f, 0.024f, 0.032f, rotZ = 18f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
            }
            AvatarOutfitStyle.TECH_TRENCH -> {
                // Iconic Free Fire Hayato / Chrono popped cyber-trench storm collar + split flowing coat tails + glowing trim + asymmetric shoulder guard!
                drawChild(torsoMat, meshes.stormCollar, 0f, torsoSy * 0.99f + breathe, -0.006f, if (isFemale) 0.205f else 0.228f, 0.145f, if (isFemale) 0.205f else 0.228f, r = shirt[0] * 0.72f, g = shirt[1] * 0.72f, b = shirt[2] * 0.72f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
                // Glowing accent trim along collar crest
                drawChild(torsoMat, meshes.stormCollar, 0f, torsoSy * 1.06f + breathe, -0.008f, if (isFemale) 0.214f else 0.236f, 0.024f, if (isFemale) 0.214f else 0.236f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
                // Flowing split-front Ronin trench coat skirt draping from waist over thighs!
                drawChild(torsoMat, meshes.trenchSkirt, 0f, 0.028f + breathe, -0.004f, if (isFemale) 0.36f else 0.39f, 0.44f, if (isFemale) 0.31f else 0.34f, r = shirt[0] * 0.86f, g = shirt[1] * 0.86f, b = shirt[2] * 0.86f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
                // Asymmetric Cyber-Ronin Left Shoulder Blade Guard
                drawChild(torsoMat, meshes.armorPad, -(if (isFemale) 0.195f else 0.225f), torsoSy * 0.85f + breathe, 0.004f, 0.165f, 0.155f, 0.088f, rotY = -90f, rotX = -16f, r = 0.15f, g = 0.17f, b = 0.22f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.beveledBox, -(if (isFemale) 0.202f else 0.232f), torsoSy * 0.87f + breathe, 0.004f, 0.016f, 0.115f, 0.024f, rotZ = 16f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
            }
            AvatarOutfitStyle.SLEEVELESS_TAC -> {
                // Sleek Mercenary Tank / Sleeveless Combat Harness + Diagonal Cross-Chest Strap + Metallic Dog Tags!
                drawChild(torsoMat, meshes.beveledBox, 0f, torsoSy * 0.56f + breathe, torsoSz * 0.30f, 0.036f, 0.44f, 0.018f, rotZ = 34f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_CLOTH)
                // Silver Dog Tag Pendant resting on sternum
                drawChild(torsoMat, meshes.beveledBox, 0.012f, torsoSy * 0.78f + breathe, torsoSz * 0.31f, 0.026f, 0.042f, 0.007f, rotZ = -8f, r = 0.78f, g = 0.82f, b = 0.88f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                // Subtle clavicle skin collar reveal
                drawChild(torsoMat, meshes.cylinder, 0f, torsoSy * 0.94f + breathe, 0.006f, if (isFemale) 0.132f else 0.148f, 0.042f, if (isFemale) 0.132f else 0.148f, r = skinR * 0.94f, g = skinG * 0.94f, b = skinB * 0.94f, matId = MaterialIds.MAT_SKIN)
            }
        }

        // ====================================================================
        // 3. SLEEK LOW-PROFILE BALLISTIC PLATE CARRIER VEST (Lv1 / Lv2 / Lv3)
        // ====================================================================
        val vestLvl = spec.armorLevel
        if (vestLvl > 0) {
            val (vr, vg, vb) = when (vestLvl) {
                1 -> Triple(0.28f, 0.33f, 0.25f) // Lv1 Olive Patrol Kevlar
                2 -> Triple(0.42f, 0.38f, 0.28f) // Lv2 Coyote Tan Crye JPC
                else -> Triple(0.17f, 0.19f, 0.23f) // Lv3 Vanguard Titanium Plate Carrier
            }
            val vestMesh = if (isFemale) meshes.plateCarrierFemale else meshes.plateCarrierMale
            val vestSx = torsoSx * (0.98f + vestLvl * 0.025f)
            val vestSz = torsoSz * (0.94f + vestLvl * 0.025f)
            val vestMat = if (vestLvl == 3) MaterialIds.MAT_GUNMETAL else MaterialIds.MAT_CLOTH
            drawChild(torsoMat, vestMesh, 0f, torsoSy * 0.50f + breathe, 0.006f, vestSx, torsoSy * 0.72f, vestSz, r = vr, g = vg, b = vb, matId = vestMat, texId = textures.vestTex)

            // Contoured Shoulder Straps hugging traps cleanly
            val strapX = if (isFemale) 0.106f else 0.122f
            drawChild(torsoMat, meshes.armorPad, -strapX, torsoSy * 0.86f + breathe, 0.004f, 0.068f, 0.128f, 0.095f, rotX = -78f, rotZ = 10f, r = vr * 0.85f, g = vg * 0.85f, b = vb * 0.85f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.armorPad, strapX, torsoSy * 0.86f + breathe, 0.004f, 0.068f, 0.128f, 0.095f, rotX = -78f, rotZ = -10f, r = vr * 0.85f, g = vg * 0.85f, b = vb * 0.85f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)

            // 3 Slim STANAG 5.56 Mag Pouches
            val pouchZ = torsoSz * 0.36f + vestLvl * 0.008f
            val pouchSpread = if (isFemale) 0.082f else 0.092f
            for (px in floatArrayOf(-pouchSpread, 0f, pouchSpread)) {
                val angleY = px * 85f
                val zCurve = pouchZ - abs(px) * 0.12f
                drawChild(torsoMat, meshes.beveledBox, px, torsoSy * 0.34f + breathe, zCurve, 0.068f, 0.118f, 0.040f, rotY = angleY, r = vr * 0.78f, g = vg * 0.78f, b = vb * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            }
            if (spec.ultraDetail) {
                // Slim Tactical Radio + Antenna on Left Upper Chest
                drawChild(torsoMat, meshes.beveledBox, -strapX - 0.006f, torsoSy * 0.70f + breathe, pouchZ - 0.018f, 0.046f, 0.092f, 0.032f, rotY = -16f, rotZ = 5f, r = 0.14f, g = 0.15f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.cylinder, -strapX - 0.020f, torsoSy * 0.94f + breathe, pouchZ - 0.018f, 0.008f, 0.19f, 0.008f, rotX = -6f, rotZ = 8f, r = 0.10f, g = 0.10f, b = 0.12f, matId = MaterialIds.MAT_GUNMETAL)
            }
            if (vestLvl == 3) {
                // Sleek Lv3 Titanium Shoulder Pauldrons (Solid double-sided!)
                val pauldX = if (isFemale) 0.205f else 0.232f
                drawChild(torsoMat, meshes.armorPad, -pauldX, torsoSy * 0.83f + breathe, 0.004f, 0.155f, 0.142f, 0.082f, rotY = -90f, rotX = -14f, r = 0.18f, g = 0.20f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.armorPad, pauldX, torsoSy * 0.83f + breathe, 0.004f, 0.155f, 0.142f, 0.082f, rotY = 90f, rotX = -14f, r = 0.18f, g = 0.20f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            }
        }

        // ====================================================================
        // 4. HIP GEAR, SLEEK TACTICAL PACK & SLUNG SECONDARY RIFLE
        // ====================================================================
        val holdingShieldInHand = spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.SHIELD
        if (spec.ultraDetail) {
            val knifeX = if (isFemale) -0.165f else -0.182f
            drawChild(torsoMat, meshes.beveledBox, knifeX, 0.014f, -0.048f, 0.028f, 0.172f, 0.042f, rotX = 22f, rotZ = 14f, r = 0.13f, g = 0.14f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.cylinder, knifeX + 0.006f, 0.122f, -0.016f, 0.026f, 0.092f, 0.030f, rotX = 22f, rotZ = 14f, r = 0.22f, g = 0.20f, b = 0.17f, matId = MaterialIds.MAT_CLOTH)
        }

        val packLvl = spec.backpackLevel
        val packScale = (0.72f + packLvl * 0.13f) * (if (isFemale) 0.90f else 1.0f)
        val packZ = -torsoSz * 0.42f - packLvl * 0.012f
        if (packLvl > 0) {
            val (pr, pg, pb) = when (packLvl) {
                1 -> Triple(0.38f, 0.34f, 0.26f)
                2 -> Triple(0.24f, 0.30f, 0.21f)
                else -> Triple(0.16f, 0.18f, 0.22f)
            }
            drawChild(torsoMat, meshes.backpack, 0f, torsoSy * 0.56f + breathe, packZ, 0.31f * packScale, 0.42f * packScale, 0.19f * packScale, r = pr, g = pg, b = pb, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            if (spec.ultraDetail) {
                drawChild(torsoMat, meshes.backpack, 0f, torsoSy * 0.36f + breathe, packZ - 0.062f * packScale, 0.22f * packScale, 0.15f * packScale, 0.10f * packScale, r = pr * 0.80f, g = pg * 0.80f, b = pb * 0.80f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                drawChild(torsoMat, meshes.cylinder, 0f, torsoSy * 0.19f + breathe, packZ - 0.022f * packScale, 0.072f * packScale, 0.26f * packScale, 0.072f * packScale, rotZ = 90f, r = pr * 0.72f, g = pg * 0.74f, b = pb * 0.68f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
            }
        }

        // Slung Rifle on Back (shown when carrying secondary weapon OR in COOL / SALUTE lobby stance!)
        val showSlungRifle = spec.hasSecondaryWeapon || isCoolPose || isSalutePose
        if (showSlungRifle) {
            val slingZ = if (packLvl > 0) (packZ - 0.095f * packScale - 0.022f) else (-torsoSz * 0.36f - 0.032f)
            drawChild(torsoMat, meshes.cylinder, 0.045f, torsoSy * 0.68f + breathe, slingZ, 0.032f, 0.94f, 0.032f, rotZ = -34f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.beveledBox, -0.018f, torsoSy * 0.48f + breathe, slingZ - 0.01f, 0.052f, 0.34f, 0.062f, rotZ = -34f, r = 0.36f, g = 0.23f, b = 0.14f, matId = MaterialIds.MAT_WOOD_CRATE)
            if (spec.ultraDetail) {
                drawChild(torsoMat, meshes.cylinder, 0.035f, torsoSy * 0.74f + breathe, slingZ - 0.046f, 0.038f, 0.22f, 0.038f, rotZ = -34f, r = 0.12f, g = 0.13f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            }
        }

        // ====================================================================
        // 5. SCULPTED MALE/FEMALE HERO HEAD, SKIN TONE, 3D HAIR, FACEWEAR & SNUG HELMET
        // ====================================================================
        val headYawOffset = -torsoTwistDeg * 0.88f + sin(spec.idleTime * 0.7f) * 2.2f
        val headPitchOffset = (if (spec.isLobbyHeroPose) -2.5f else -torsoPitchDeg * 0.55f) + sin(spec.idleTime * 1.1f) * 0.7f
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, 0f, torsoSy * 1.045f + breathe, 0.006f)
        Matrix.rotateM(localMat, 0, headYawOffset, 0f, 1f, 0f)
        Matrix.rotateM(localMat, 0, headPitchOffset, 1f, 0f, 0f)
        Matrix.multiplyMM(headMat, 0, torsoMat, 0, localMat, 0)

        val headSx = if (isFemale) 0.198f else 0.210f
        val headSy = if (isFemale) 0.232f else 0.244f
        val headSz = if (isFemale) 0.210f else 0.222f
        val neckRad = if (isFemale) 0.088f else 0.104f

        // Anatomical Neck matching Hero Skin Tone
        drawChild(headMat, meshes.cylinder, 0f, -0.022f, 0f, neckRad, 0.130f, neckRad, r = skinR * 0.92f, g = skinG * 0.92f, b = skinB * 0.92f, matId = MaterialIds.MAT_SKIN)

        // Sculpted Male / Female Hero Head with Neutral-Tintable 1024x1024 Portrait Face!
        val headMesh = if (isFemale) meshes.headFemale else meshes.headMale
        val faceTexture = if (isFemale) textures.faceFemaleTex else textures.faceTex
        drawChild(headMat, headMesh, 0f, 0.114f, 0.008f, headSx, headSy, headSz, r = skinR, g = skinG, b = skinB, matId = MaterialIds.MAT_SKIN, texId = faceTexture)

        // Subtle Sculpted Ears
        if (spec.ultraDetail) {
            val earX = headSx * 0.425f
            drawChild(headMat, meshes.sphere, -earX, 0.102f, -0.002f, 0.024f, 0.048f, 0.028f, r = skinR * 0.90f, g = skinG * 0.90f, b = skinB * 0.90f, matId = MaterialIds.MAT_SKIN)
            drawChild(headMat, meshes.sphere, earX, 0.102f, -0.002f, 0.024f, 0.048f, 0.028f, r = skinR * 0.90f, g = skinG * 0.90f, b = skinB * 0.90f, matId = MaterialIds.MAT_SKIN)
        }

        // 3D Facewear (Visible cleanly in STYLE, Lv.1 & Lv.2; tucked under Lv.3 full faceplate!)
        if (spec.helmetLevel < 3) {
            when (facewear) {
                AvatarFacewear.NONE -> Unit
                AvatarFacewear.AVIATOR_SHADES -> {
                    // Sleek Wraparound Dark-Mirror Aviator Sunglasses
                    drawChild(headMat, meshes.shades, 0f, 0.120f, 0.010f, headSx * 1.03f, headSy * 1.02f, headSz * 1.04f, r = 0.06f, g = 0.09f, b = 0.13f, matId = MaterialIds.MAT_VISOR_GLASS)
                }
                AvatarFacewear.SKULL_MASK -> {
                    // Iconic Ghost Matte Neoprene Skull Balaclava Half-Mask!
                    drawChild(headMat, meshes.skullMask, 0f, 0.114f, 0.010f, headSx * 1.02f, headSy * 1.01f, headSz * 1.03f, r = 1.0f, g = 1.0f, b = 1.0f, matId = MaterialIds.MAT_CLOTH, texId = textures.skullMaskTex)
                }
                AvatarFacewear.CYBER_VISOR -> {
                    // Glowing Free Fire / Sci-Fi Tactical Neon Visor Blade!
                    drawChild(headMat, meshes.cyberVisor, 0f, 0.122f, 0.010f, headSx * 1.05f, headSy * 1.02f, headSz * 1.05f, r = accent[0] * 0.85f + 0.12f, g = accent[1] * 0.85f + 0.12f, b = accent[2] * 0.85f + 0.12f, matId = MaterialIds.MAT_VISOR_GLASS)
                }
                AvatarFacewear.RESPIRATOR -> {
                    // Heavy Spec-Ops Half-Face Gas Respirator + Twin Angled Filter Canisters
                    drawChild(headMat, meshes.skullMask, 0f, 0.114f, 0.010f, headSx * 1.01f, headSy * 0.98f, headSz * 1.02f, r = 0.15f, g = 0.17f, b = 0.19f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    drawChild(headMat, meshes.beveledBox, 0f, 0.068f, headSz * 0.54f, 0.056f, 0.052f, 0.048f, rotX = 14f, r = 0.12f, g = 0.13f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    for (side in floatArrayOf(-1f, 1f)) {
                        drawChild(headMat, meshes.cylinder, side * 0.056f, 0.058f, headSz * 0.44f, 0.042f, 0.036f, 0.042f, rotX = 76f, rotY = side * 38f, r = 0.18f, g = 0.20f, b = 0.23f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                        drawChild(headMat, meshes.cylinder, side * 0.062f, 0.056f, headSz * 0.46f, 0.030f, 0.012f, 0.030f, rotX = 76f, rotY = side * 38f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
                    }
                }
            }
        }

        // 3D Anisotropic Hairstyles & Snug Realistically-Proportioned Tactical Helmets!
        when (spec.helmetLevel) {
            0 -> {
                when (hairStyle) {
                    AvatarHairStyle.UNDERCUT -> {
                        drawChild(headMat, meshes.hairUndercut, 0f, 0.118f, 0.007f, headSx * 1.02f, headSy * 1.02f, headSz * 1.02f, r = hairCol[0], g = hairCol[1], b = hairCol[2], matId = MaterialIds.MAT_HAIR, texId = textures.hairTex)
                    }
                    AvatarHairStyle.SPIKY_RONIN -> {
                        drawChild(headMat, meshes.hairRonin, 0f, 0.118f, 0.007f, headSx * 1.03f, headSy * 1.03f, headSz * 1.03f, r = hairCol[0], g = hairCol[1], b = hairCol[2], matId = MaterialIds.MAT_HAIR, texId = textures.hairTex)
                    }
                    AvatarHairStyle.HIGH_PONYTAIL -> {
                        drawChild(headMat, meshes.hairPonytail, 0f, 0.116f, 0.006f, headSx * 1.02f, headSy * 1.02f, headSz * 1.02f, r = hairCol[0], g = hairCol[1], b = hairCol[2], matId = MaterialIds.MAT_HAIR, texId = textures.hairTex)
                        // Accent ponytail hair-tie cuff!
                        drawChild(headMat, meshes.cylinder, 0f, 0.116f + headSy * 0.34f, -headSz * 0.48f, 0.042f, 0.022f, 0.042f, rotX = 68f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
                    }
                    AvatarHairStyle.STREET_BOB -> {
                        drawChild(headMat, meshes.hairBob, 0f, 0.116f, 0.006f, headSx * 1.03f, headSy * 1.03f, headSz * 1.03f, r = hairCol[0], g = hairCol[1], b = hairCol[2], matId = MaterialIds.MAT_HAIR, texId = textures.hairTex)
                    }
                    AvatarHairStyle.BUZZ_FADE -> {
                        // Ultra-clean tight tactical buzz fade cap (subtle crown texture)
                        drawChild(headMat, meshes.hairBeanie, 0f, 0.116f, 0.007f, headSx * 0.96f, headSy * 0.95f, headSz * 0.96f, r = hairCol[0], g = hairCol[1], b = hairCol[2], matId = MaterialIds.MAT_HAIR, texId = textures.hairTex)
                    }
                    AvatarHairStyle.TACTICAL_BEANIE -> {
                        // Ghost-style ribbed recon knit beanie!
                        val beanieR = (shirt[0] * 0.65f + 0.06f).coerceIn(0.08f, 0.36f)
                        val beanieG = (shirt[1] * 0.65f + 0.06f).coerceIn(0.08f, 0.36f)
                        val beanieB = (shirt[2] * 0.65f + 0.07f).coerceIn(0.09f, 0.40f)
                        drawChild(headMat, meshes.hairBeanie, 0f, 0.122f, 0.006f, headSx * 1.06f, headSy * 1.06f, headSz * 1.06f, r = beanieR, g = beanieG, b = beanieB, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                    }
                }
            }
            1 -> {
                // Snug Lv.1 Recon Helmet (No giant bobblehead!)
                drawChild(headMat, meshes.altynHelmet, 0f, 0.132f, 0.004f, headSx * 1.15f, headSy * 0.98f, headSz * 1.15f, r = 0.32f, g = 0.36f, b = 0.29f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.152f, 0.014f, headSx * 1.14f, 0.056f, headSz * 1.14f, rotX = -10f, r = 0.08f, g = 0.12f, b = 0.16f, matId = MaterialIds.MAT_VISOR_GLASS)
            }
            2 -> {
                // Snug Lv.2 FAST Ops-Core Spec-Ops Helmet + Low-Profile ComTac Headset
                drawChild(headMat, meshes.altynHelmet, 0f, 0.134f, 0.004f, headSx * 1.19f, headSy * 1.01f, headSz * 1.18f, r = 0.22f, g = 0.25f, b = 0.22f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.beveledBox, 0f, 0.178f, headSz * 0.58f, 0.048f, 0.052f, 0.024f, rotX = -14f, r = 0.14f, g = 0.15f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.156f, 0.016f, headSx * 1.18f, 0.052f, headSz * 1.17f, rotX = -8f, r = 0.06f, g = 0.15f, b = 0.24f, matId = MaterialIds.MAT_VISOR_GLASS)
                if (spec.ultraDetail) {
                    val cupX = headSx * 0.49f
                    drawChild(headMat, meshes.sphere, -cupX, 0.104f, 0.002f, 0.034f, 0.070f, 0.058f, r = 0.16f, g = 0.18f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    drawChild(headMat, meshes.sphere, cupX, 0.104f, 0.002f, 0.034f, 0.070f, 0.058f, r = 0.16f, g = 0.18f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                }
            }
            else -> {
                // Snug Lv.3 Vanguard Spetsnaz / NVG Ballistic Helmet (Clean proportions: ~1.22x head width!)
                drawChild(headMat, meshes.altynHelmet, 0f, 0.132f, 0.002f, headSx * 1.23f, headSy * 1.07f, headSz * 1.22f, r = 0.17f, g = 0.19f, b = 0.22f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.064f, 0.014f, headSx * 1.19f, 0.086f, headSz * 1.20f, rotX = 8f, r = 0.20f, g = 0.22f, b = 0.26f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.altynVisor, 0f, 0.118f, 0.020f, headSx * 1.18f, 0.062f, headSz * 1.22f, rotX = 2f, r = 0.06f, g = 0.30f, b = 0.42f, matId = MaterialIds.MAT_VISOR_GLASS)
                if (spec.ultraDetail) {
                    drawChild(headMat, meshes.beveledBox, 0f, 0.194f, headSz * 0.56f, 0.056f, 0.048f, 0.038f, rotX = -18f, r = 0.13f, g = 0.14f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    for (nx in floatArrayOf(-0.038f, 0.038f)) {
                        drawChild(headMat, meshes.cylinder, nx, 0.222f, headSz * 0.62f, 0.038f, 0.088f, 0.038f, rotX = 52f, r = 0.11f, g = 0.12f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                        drawChild(headMat, meshes.cylinder, nx, 0.246f, headSz * 0.78f, 0.030f, 0.014f, 0.030f, rotX = 52f, r = 0.06f, g = 0.64f, b = 0.78f, matId = MaterialIds.MAT_VISOR_GLASS)
                    }
                }
            }
        }

        // ====================================================================
        // 6. WEAPON RIG & 2-BONE ANALYTICAL IK ARMS + EXPRESSIVE HERO STANCES!
        // ====================================================================
        val effectiveWeapon = when {
            holdingShieldInHand || isCoolPose || isSalutePose -> null
            spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.K98 -> WeaponClass.SNIPER
            spec.isLobbyHeroPose -> WeaponClass.ASSAULT_RIFLE
            else -> spec.weaponClass
        }

        val shX = if (isFemale) 0.184f else 0.212f
        val shRY = torsoSy * 0.875f + breathe; val shRZ = 0.004f
        val shLY = torsoSy * 0.875f + breathe; val shLZ = 0.004f
        val upperArmLen = if (isFemale) 0.268f else 0.282f
        val forearmLen = if (isFemale) 0.258f else 0.272f

        val handRX: Float; val handRY: Float; val handRZ: Float
        val handLX: Float; val handLY: Float; val handLZ: Float
        var poleRX = 0.44f; var poleRY = 0.16f; var poleRZ = -0.18f
        var poleLX = -0.44f; var poleLY = 0.12f; var poleLZ = 0.04f

        if (isCoolPose) {
            // Iconic PUBG / Free Fire Relaxed Confident Hero Stance:
            // Left hand rests stylishly on left hip/belt; right arm relaxed with confident slight elbow bend!
            val sway = sin(spec.idleTime * 1.1f) * 0.008f
            handLX = -(if (isFemale) 0.155f else 0.175f); handLY = 0.065f + breathe; handLZ = 0.075f
            poleLX = -0.52f; poleLY = 0.22f; poleLZ = -0.12f
            handRX = (if (isFemale) 0.225f else 0.255f) + sway; handRY = 0.025f + breathe; handRZ = 0.055f
            poleRX = 0.46f; poleRY = 0.18f; poleRZ = -0.22f
        } else if (isSalutePose) {
            // Crisp Tactical Victory Brow Salute with right hand, left hand gripping belt buckle!
            handRX = 0.095f; handRY = torsoSy * 1.24f + breathe; handRZ = 0.135f
            poleRX = 0.56f; poleRY = 0.46f; poleRZ = 0.14f
            handLX = -(if (isFemale) 0.150f else 0.168f); handLY = 0.055f + breathe; handLZ = 0.095f
            poleLX = -0.48f; poleLY = 0.18f; poleLZ = -0.14f
        } else if (holdingShieldInHand) {
            handLX = -0.195f; handLY = 0.275f + breathe; handLZ = 0.285f
            handRX = 0.215f; handRY = 0.185f + breathe; handRZ = 0.215f

            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, handLX - 0.02f, handLY + 0.03f, handLZ + 0.08f)
            Matrix.rotateM(localMat, 0, 26f, 0f, 1f, 0f)
            Matrix.rotateM(localMat, 0, -6f, 1f, 0f, 0f)
            Matrix.multiplyMM(weaponMat, 0, torsoMat, 0, localMat, 0)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0f, 0f, 0.42f, 0.70f, 0.040f, r = 0.15f, g = 0.17f, b = 0.20f, matId = MaterialIds.MAT_CAST_IRON, texId = textures.metalWearTex)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.18f, 0.018f, 0.24f, 0.092f, 0.024f, r = 0.07f, g = 0.28f, b = 0.38f, matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(weaponMat, meshes.beveledBox, 0f, -0.14f, 0.020f, 0.28f, 0.042f, 0.014f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
        } else if (effectiveWeapon != null) {
            val weaponSwayY = if (spec.isMoving && spec.alive) -abs(strideSin) * 0.014f else sin(spec.idleTime * 1.4f) * 0.005f
            val weaponSwayX = if (spec.isMoving && spec.alive) strideSin * 0.018f else cos(spec.idleTime * 0.9f) * 0.004f
            Matrix.setIdentityM(localMat, 0)
            if (spec.isLobbyHeroPose) {
                Matrix.translateM(localMat, 0, 0.030f + weaponSwayX, torsoSy * 0.46f + breathe + weaponSwayY, 0.255f)
                Matrix.rotateM(localMat, 0, -52f + sin(spec.idleTime * 0.8f) * 1.2f, 0f, 1f, 0f)
                Matrix.rotateM(localMat, 0, 14f, 1f, 0f, 0f)
                Matrix.rotateM(localMat, 0, 6f, 0f, 0f, 1f)
            } else {
                val aimLift = if (spec.isAiming || spec.isShooting) 0.055f else 0f
                val sprintCant = if (spec.isSprinting && !spec.isAiming && !spec.isShooting) -24f else 0f
                Matrix.translateM(localMat, 0, 0.125f + weaponSwayX, torsoSy * 0.55f + breathe + aimLift + weaponSwayY, 0.305f + recoilKick)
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
            handRX = shX + 0.03f; handRY = 0.02f + breathe + max(0f, -swing) * 0.18f; handRZ = -swing
            handLX = -(shX + 0.03f); handLY = 0.02f + breathe + max(0f, swing) * 0.18f; handLZ = swing
        }

        val elbowR = FloatArray(3)
        val elbowL = FloatArray(3)
        solveTwoBoneIK(shX, shRY, shRZ, handRX, handRY, handRZ, poleRX, poleRY, poleRZ, upperArmLen, forearmLen, elbowR)
        solveTwoBoneIK(-shX, shLY, shLZ, handLX, handLY, handLZ, poleLX, poleLY, poleLZ, upperArmLen, forearmLen, elbowL)

        // Sleek Seamless Arms: Sleeveless bare athletic arms for SLEEVELESS_TAC, long sleeve for TECH_TRENCH, rolled tactical sleeve otherwise!
        val isSleeveless = outfitStyle == AvatarOutfitStyle.SLEEVELESS_TAC
        val isFullSleeve = outfitStyle == AvatarOutfitStyle.TECH_TRENCH || outfitStyle == AvatarOutfitStyle.STREET_BOMBER
        val upperArmR = if (isSleeveless) skinR else shirt[0]
        val upperArmG = if (isSleeveless) skinG else shirt[1]
        val upperArmB = if (isSleeveless) skinB else shirt[2]
        val upperArmMat = if (isSleeveless) MaterialIds.MAT_SKIN else MaterialIds.MAT_CLOTH
        val upperArmTex = if (isSleeveless) 0 else textures.shirtTex

        val foreArmR = if (isFullSleeve) shirt[0] * 0.92f else skinR
        val foreArmG = if (isFullSleeve) shirt[1] * 0.92f else skinG
        val foreArmB = if (isFullSleeve) shirt[2] * 0.92f else skinB
        val foreArmMat = if (isFullSleeve) MaterialIds.MAT_CLOTH else MaterialIds.MAT_SKIN
        val foreArmTex = if (isFullSleeve) textures.shirtTex else 0

        val uRad = if (isFemale) 0.090f else 0.106f
        val fRad = if (isFemale) 0.072f else 0.084f
        val deltScale = if (isFemale) 0.092f else 0.108f

        // Smooth Tightly Blended Deltoid Caps (Zero oversized floating mannequin balls!)
        drawChild(torsoMat, meshes.sphere, shX * 0.94f, shRY - 0.005f, shRZ, deltScale, deltScale * 1.04f, deltScale * 0.98f, r = upperArmR, g = upperArmG, b = upperArmB, matId = upperArmMat, texId = upperArmTex)
        drawChild(torsoMat, meshes.sphere, -shX * 0.94f, shLY - 0.005f, shLZ, deltScale, deltScale * 1.04f, deltScale * 0.98f, r = upperArmR, g = upperArmG, b = upperArmB, matId = upperArmMat, texId = upperArmTex)

        // Right Arm
        drawBone(torsoMat, meshes.upperArm, shX, shRY, shRZ, elbowR[0], elbowR[1], elbowR[2], uRad, uRad, upperArmR, upperArmG, upperArmB, upperArmMat, upperArmTex)
        drawBone(torsoMat, meshes.forearm, elbowR[0], elbowR[1], elbowR[2], handRX, handRY, handRZ, fRad, fRad, foreArmR, foreArmG, foreArmB, foreArmMat, foreArmTex)
        val handScale = if (isFemale) 0.86f else 0.96f
        drawChild(torsoMat, meshes.hand, handRX, handRY, handRZ, 0.082f * handScale, 0.100f * handScale, 0.088f * handScale, rotX = if (isSalutePose) 24f else 70f, rotY = -12f, r = gloveR, g = gloveG, b = gloveB, matId = MaterialIds.MAT_CLOTH)

        // Left Arm + Tactical Wrist GPS Watch
        drawBone(torsoMat, meshes.upperArm, -shX, shLY, shLZ, elbowL[0], elbowL[1], elbowL[2], uRad, uRad, upperArmR, upperArmG, upperArmB, upperArmMat, upperArmTex)
        drawBone(torsoMat, meshes.forearm, elbowL[0], elbowL[1], elbowL[2], handLX, handLY, handLZ, fRad, fRad, foreArmR, foreArmG, foreArmB, foreArmMat, foreArmTex)
        if (spec.ultraDetail) {
            val wx = elbowL[0] * 0.24f + handLX * 0.76f
            val wy = elbowL[1] * 0.24f + handLY * 0.76f
            val wz = elbowL[2] * 0.24f + handLZ * 0.76f
            drawChild(torsoMat, meshes.cylinder, wx, wy, wz, fRad * 0.92f, 0.046f, fRad * 0.92f, r = 0.11f, g = 0.12f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.beveledBox, wx - 0.006f, wy + 0.026f, wz + 0.004f, 0.044f, 0.012f, 0.050f, r = accent[0], g = accent[1], b = accent[2], matId = MaterialIds.MAT_VISOR_GLASS)
        }
        drawChild(torsoMat, meshes.hand, handLX, handLY, handLZ, 0.082f * handScale, 0.100f * handScale, 0.088f * handScale, rotX = 70f, rotY = 12f, r = gloveR, g = gloveG, b = gloveB, matId = MaterialIds.MAT_CLOTH)

        // ====================================================================
        // 7. MULTI-CELL RECTANGULAR RAM-AIR PARACHUTE & MUZZLE FLASH
        // ====================================================================
        if (spec.dropPhase == DropPhase.PARACHUTE) {
            val prC = spec.parachuteRgb
            val cellX = floatArrayOf(-1.82f, -0.92f, 0f, 0.92f, 1.82f)
            val cellY = floatArrayOf(3.52f, 3.74f, 3.84f, 3.74f, 3.52f)
            val cellRotZ = floatArrayOf(18f, 8f, 0f, -8f, -18f)
            for (ci in cellX.indices) {
                val shade = if (ci % 2 == 0) 1.0f else 0.78f
                drawChild(rootMat, meshes.beveledBox, cellX[ci], cellY[ci], 0f, 0.92f, 0.34f, 2.15f, rotZ = cellRotZ[ci], r = prC[0] * shade, g = prC[1] * shade, b = prC[2] * shade, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            }
            drawBone(rootMat, meshes.upperArm, -0.20f, 1.46f, 0.05f, -1.65f, 3.45f, 0.42f, 0.022f, 0.022f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
            drawBone(rootMat, meshes.upperArm, -0.20f, 1.46f, -0.05f, -1.65f, 3.45f, -0.42f, 0.022f, 0.022f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
            drawBone(rootMat, meshes.upperArm, 0.20f, 1.46f, 0.05f, 1.65f, 3.45f, 0.42f, 0.022f, 0.022f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
            drawBone(rootMat, meshes.upperArm, 0.20f, 1.46f, -0.05f, 1.65f, 3.45f, -0.42f, 0.022f, 0.022f, 0.16f, 0.17f, 0.18f, MaterialIds.MAT_CLOTH)
        }

        if (spec.isShooting && effectiveWeapon != null && !spec.isLobbyHeroPose) {
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.02f, 0.78f, 0.26f, 0.07f, 0.22f, rotZ = 35f, r = 1.0f, g = 0.82f, b = 0.34f, matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.02f, 0.78f, 0.07f, 0.26f, 0.22f, rotZ = -35f, r = 1.0f, g = 0.72f, b = 0.22f, matId = MaterialIds.MAT_VISOR_GLASS)
        }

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
            drawChild(parentMat, meshes.beveledBox, 0f, -0.01f, 0.05f, 0.058f, 0.088f, 0.56f, 0f, 0f, 0f, woodRgb[0], woodRgb[1], woodRgb[2], MaterialIds.MAT_WOOD_CRATE, 0)
            drawChild(parentMat, meshes.beveledBox, 0f, -0.04f, -0.28f, 0.052f, 0.115f, 0.28f, -10f, 0f, 0f, woodRgb[0] * 0.92f, woodRgb[1] * 0.92f, woodRgb[2] * 0.92f, MaterialIds.MAT_WOOD_CRATE, 0)
            drawChild(parentMat, meshes.cylinder, 0f, 0.025f, 0.34f, 0.032f, barrelLen, 0.032f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.cylinder, 0.045f, 0.020f, -0.04f, 0.018f, 0.065f, 0.018f, 0f, 0f, 65f, 0.58f, 0.60f, 0.64f, MaterialIds.MAT_GUNMETAL, 0)
        } else {
            drawChild(parentMat, meshes.beveledBox, 0f, 0f, 0.0f, 0.068f, 0.098f, 0.34f, 0f, 0f, 0f, gunMetal[0], gunMetal[1], gunMetal[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, 0.054f, 0.06f, 0.040f, 0.020f, 0.44f, 0f, 0f, 0f, 0.28f, 0.30f, 0.33f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, 0.010f, 0.26f, 0.062f, 0.078f, 0.25f, 0f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            val barrelZ = 0.22f + barrelLen * 0.44f
            drawChild(parentMat, meshes.cylinder, 0f, 0.020f, barrelZ, if (isHeavy) 0.062f else 0.032f, barrelLen, if (isHeavy) 0.062f else 0.032f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, -0.108f, 0.082f, 0.044f, 0.172f, 0.068f, 16f, 0f, 0f, 0.22f, 0.23f, 0.25f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.beveledBox, 0f, -0.088f, -0.092f, 0.042f, 0.122f, 0.054f, -20f, 0f, 0f, 0.14f, 0.15f, 0.16f, MaterialIds.MAT_CLOTH, 0)
            if (ultraDetail && barrelLen > 0.4f) {
                drawChild(parentMat, meshes.beveledBox, 0f, -0.052f, 0.235f, 0.038f, 0.086f, 0.042f, 10f, 0f, 0f, 0.16f, 0.17f, 0.19f, MaterialIds.MAT_CLOTH, 0)
                drawChild(parentMat, meshes.cylinder, 0f, 0.015f, -0.235f, 0.038f, 0.22f, 0.038f, 90f, 0f, 0f, gunMetal[0], gunMetal[1], gunMetal[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
                drawChild(parentMat, meshes.beveledBox, 0f, -0.012f, -0.335f, 0.054f, 0.128f, 0.112f, 0f, 0f, 0f, 0.16f, 0.17f, 0.19f, MaterialIds.MAT_CLOTH, 0)
            }
        }

        if (hasScope || isKar98k) {
            val scopeLen = if (isKar98k) 0.36f else 0.24f
            drawChild(parentMat, meshes.cylinder, 0f, 0.098f, 0.01f, 0.052f, scopeLen, 0.052f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.cylinder, 0f, 0.098f, 0.01f + scopeLen * 0.36f, 0.068f, scopeLen * 0.30f, 0.068f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.cylinder, 0f, 0.098f, 0.01f + scopeLen * 0.51f, 0.060f, 0.016f, 0.060f, 90f, 0f, 0f, 0.08f, 0.42f, 0.58f, MaterialIds.MAT_VISOR_GLASS, 0)
            if (ultraDetail) {
                drawChild(parentMat, meshes.beveledBox, 0f, 0.072f, -0.04f, 0.058f, 0.036f, 0.028f, 0f, 0f, 0f, 0.16f, 0.18f, 0.20f, MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.beveledBox, 0f, 0.072f, 0.06f, 0.058f, 0.036f, 0.028f, 0f, 0f, 0f, 0.16f, 0.18f, 0.20f, MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.cylinder, 0f, 0.132f, 0.01f, 0.024f, 0.026f, 0.024f, 0f, 0f, 0f, 0.22f, 0.24f, 0.26f, MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.cylinder, 0.034f, 0.098f, 0.01f, 0.022f, 0.022f, 0.022f, 0f, 0f, 90f, 0.22f, 0.24f, 0.26f, MaterialIds.MAT_GUNMETAL, 0)
            }
        } else if (ultraDetail) {
            drawChild(parentMat, meshes.beveledBox, 0f, 0.086f, 0.02f, 0.048f, 0.048f, 0.082f, 0f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, 0)
        }

        if (ultraDetail && barrelLen > 0.45f) {
            drawChild(parentMat, meshes.beveledBox, 0.036f, 0.048f, 0.28f, 0.032f, 0.026f, 0.088f, 0f, 0f, 0f, 0.34f, 0.31f, 0.24f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
            drawChild(parentMat, meshes.sphere, 0.036f, 0.048f, 0.326f, 0.012f, 0.012f, 0.012f, 0f, 0f, 0f, 0.92f, 0.16f, 0.20f, MaterialIds.MAT_VISOR_GLASS, 0)
            if (isKar98k || wc == WeaponClass.LMG) {
                drawChild(parentMat, meshes.cylinder, -0.028f, -0.036f, 0.40f, 0.014f, 0.16f, 0.014f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, 0)
                drawChild(parentMat, meshes.cylinder, 0.028f, -0.036f, 0.40f, 0.014f, 0.16f, 0.014f, 90f, 0f, 0f, darkSteel[0], darkSteel[1], darkSteel[2], MaterialIds.MAT_GUNMETAL, 0)
            }
        }

        if (isSilenced) {
            val muzZ = 0.22f + barrelLen * 0.94f
            drawChild(parentMat, meshes.cylinder, 0f, 0.022f, muzZ, 0.056f, 0.23f, 0.056f, 90f, 0f, 0f, 0.12f, 0.12f, 0.14f, MaterialIds.MAT_GUNMETAL, textures.metalWearTex)
        }
    }
}
