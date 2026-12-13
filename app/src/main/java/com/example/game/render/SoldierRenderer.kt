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
    val sphere: GpuMesh = MeshFactory.createSphereMesh(14, 18)
    val head: GpuMesh = MeshFactory.createHumanHeadMesh(26, 32)
    val hair: GpuMesh = MeshFactory.createTacticalHairMesh(12, 24)
    val torso: GpuMesh = MeshFactory.createHumanTorsoMesh(26)
    val thigh: GpuMesh = MeshFactory.createTaperedLimbMesh(topRad = 0.56f, midBulgeRad = 0.54f, botRad = 0.37f, slices = 16)
    val calf: GpuMesh = MeshFactory.createTaperedLimbMesh(topRad = 0.42f, midBulgeRad = 0.48f, botRad = 0.31f, slices = 16)
    val upperArm: GpuMesh = MeshFactory.createTaperedLimbMesh(topRad = 0.52f, midBulgeRad = 0.49f, botRad = 0.38f, slices = 14)
    val forearm: GpuMesh = MeshFactory.createTaperedLimbMesh(topRad = 0.42f, midBulgeRad = 0.39f, botRad = 0.29f, slices = 14)
    val altynHelmet: GpuMesh = MeshFactory.createAltynHelmetMesh(12, 26)
    val altynVisor: GpuMesh = MeshFactory.createAltynVisorMesh(8, 18)
    val fryingPan: GpuMesh = MeshFactory.createFryingPanMesh(22)
    val cylinder: GpuMesh = MeshFactory.createLimbCylinderMesh(16, 0.92f)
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
        // 1. HEROIC PUBG CONTRAPPOSTO / COMBAT LEGS WITH EXACT 2-BONE IK
        // ====================================================================
        val pelvisY = 0.96f + crouchDrop + (if (spec.isMoving && spec.alive) abs(sin(spec.animTime)) * 0.032f else 0f)
        val pelvisShiftX = if (spec.isLobbyHeroPose) 0.018f else 0f
        val thighLen = 0.465f
        val calfLen = 0.455f

        val hipLX = pelvisShiftX - 0.105f; val hipLY = pelvisY - 0.02f; val hipLZ = 0.0f
        val hipRX = pelvisShiftX + 0.105f; val hipRY = pelvisY - 0.02f; val hipRZ = 0.0f

        // Compute grounded ankle positions for Lobby Hero Stance vs Running / Crouching
        val ankleLX: Float; val ankleLY: Float; val ankleLZ: Float; val bootYawL: Float
        val ankleRX: Float; val ankleRY: Float; val ankleRZ: Float; val bootYawR: Float
        if (spec.isLobbyHeroPose) {
            // Iconic PUBG Lobby Stance: left foot forward angled out, right foot back bearing weight!
            ankleLX = -0.155f; ankleLY = 0.095f; ankleLZ = 0.115f; bootYawL = -16f
            ankleRX = 0.165f; ankleRY = 0.095f; ankleRZ = -0.075f; bootYawR = 26f
        } else if (spec.alive && spec.isMoving) {
            val amp = if (spec.isSprinting) 0.34f else 0.22f
            val s = sin(spec.animTime)
            val c = cos(spec.animTime)
            ankleLX = -0.115f; ankleLY = 0.095f + max(0f, c) * 0.13f; ankleLZ = s * amp; bootYawL = -5f
            ankleRX = 0.115f; ankleRY = 0.095f + max(0f, -c) * 0.13f; ankleRZ = -s * amp; bootYawR = 5f
        } else {
            ankleLX = -0.135f; ankleLY = 0.095f; ankleLZ = 0.06f; bootYawL = -10f
            ankleRX = 0.135f; ankleRY = 0.095f; ankleRZ = -0.05f; bootYawR = 14f
        }

        val kneeL = FloatArray(3)
        val kneeR = FloatArray(3)
        solveTwoBoneIK(hipLX, hipLY, hipLZ, ankleLX, ankleLY, ankleLZ, ankleLX - 0.05f, pelvisY * 0.55f, 0.55f, thighLen, calfLen, kneeL)
        solveTwoBoneIK(hipRX, hipRY, hipRZ, ankleRX, ankleRY, ankleRZ, ankleRX + 0.06f, pelvisY * 0.55f, 0.50f, thighLen, calfLen, kneeR)

        // Pelvis & Cargo Hips
        drawChild(rootMat, meshes.beveledBox, pelvisShiftX, pelvisY - 0.01f, 0f, 0.355f, 0.17f, 0.225f, r = pantsR, g = pantsG, b = pantsB, matId = MaterialIds.MAT_CLOTH, texId = textures.pantsTex)

        // Left Leg (Thigh -> Knee -> Calf -> Multi-Part Combat Boot)
        drawBone(rootMat, meshes.thigh, hipLX, hipLY, hipLZ, kneeL[0], kneeL[1], kneeL[2], 0.185f, 0.195f, pantsR, pantsG, pantsB, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawBone(rootMat, meshes.calf, kneeL[0], kneeL[1], kneeL[2], ankleLX, ankleLY, ankleLZ, 0.145f, 0.155f, pantsR * 0.94f, pantsG * 0.94f, pantsB * 0.94f, MaterialIds.MAT_CLOTH, textures.pantsTex)
        // Left Hardshell Tactical Kneepad + Elastic Retention Straps
        drawChild(rootMat, meshes.beveledBox, kneeL[0], kneeL[1], kneeL[2] + 0.068f, 0.098f, 0.115f, 0.048f, rotX = 6f, rotY = bootYawL * 0.5f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
        if (spec.ultraDetail) {
            drawChild(rootMat, meshes.cylinder, kneeL[0], kneeL[1] + 0.025f, kneeL[2], 0.158f, 0.020f, 0.162f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, kneeL[0], kneeL[1] - 0.032f, kneeL[2], 0.150f, 0.020f, 0.156f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            // Left Cargo Pocket on Outer Thigh
            val pocketX = (hipLX + kneeL[0]) * 0.5f - 0.082f
            val pocketY = (hipLY + kneeL[1]) * 0.5f - 0.02f
            val pocketZ = (hipLZ + kneeL[2]) * 0.5f
            drawChild(rootMat, meshes.beveledBox, pocketX, pocketY, pocketZ, 0.042f, 0.155f, 0.115f, r = pantsR * 0.88f, g = pantsG * 0.88f, b = pantsB * 0.88f, matId = MaterialIds.MAT_CLOTH, texId = textures.pantsTex)
        }

        // Right Leg (Thigh -> Drop-Leg Holster + Sidearm -> Knee -> Calf -> Multi-Part Combat Boot)
        drawBone(rootMat, meshes.thigh, hipRX, hipRY, hipRZ, kneeR[0], kneeR[1], kneeR[2], 0.185f, 0.195f, pantsR, pantsG, pantsB, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawBone(rootMat, meshes.calf, kneeR[0], kneeR[1], kneeR[2], ankleRX, ankleRY, ankleRZ, 0.145f, 0.155f, pantsR * 0.94f, pantsG * 0.94f, pantsB * 0.94f, MaterialIds.MAT_CLOTH, textures.pantsTex)
        drawChild(rootMat, meshes.beveledBox, kneeR[0], kneeR[1], kneeR[2] + 0.068f, 0.098f, 0.115f, 0.048f, rotX = 6f, rotY = bootYawR * 0.5f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
        if (spec.ultraDetail) {
            drawChild(rootMat, meshes.cylinder, kneeR[0], kneeR[1] + 0.025f, kneeR[2], 0.158f, 0.020f, 0.162f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, kneeR[0], kneeR[1] - 0.032f, kneeR[2], 0.150f, 0.020f, 0.156f, r = 0.11f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_CLOTH)
            val hMidX = (hipRX + kneeR[0]) * 0.5f
            val hMidY = (hipRY + kneeR[1]) * 0.5f
            val hMidZ = (hipRZ + kneeR[2]) * 0.5f
            // Drop-Leg Tactical Straps + Kydex Holster + Holstered Pistol Grip
            drawChild(rootMat, meshes.cylinder, hMidX, hMidY + 0.045f, hMidZ, 0.190f, 0.026f, 0.198f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.cylinder, hMidX, hMidY - 0.045f, hMidZ, 0.178f, 0.024f, 0.186f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
            drawChild(rootMat, meshes.beveledBox, hMidX + 0.094f, hMidY, hMidZ + 0.01f, 0.056f, 0.165f, 0.098f, rotX = 8f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(rootMat, meshes.beveledBox, hMidX + 0.102f, hMidY + 0.082f, hMidZ - 0.02f, 0.040f, 0.082f, 0.072f, rotX = -24f, r = 0.22f, g = 0.18f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL)
        }

        // Multi-Part Sculpted Combat Boots (Ankle Shaft, Laced Vamp, Rubber Toe Cap, Lugged Sole)
        fun drawBoot(ax: Float, ay: Float, az: Float, yaw: Float) {
            val bootMat = FloatArray(16)
            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, ax, ay - 0.095f, az)
            Matrix.rotateM(localMat, 0, yaw, 0f, 1f, 0f)
            Matrix.multiplyMM(bootMat, 0, rootMat, 0, localMat, 0)
            // Padded Leather Boot Shaft
            drawChild(bootMat, meshes.cylinder, 0f, 0.135f, -0.01f, 0.128f, 0.165f, 0.138f, r = bootR, g = bootG, b = bootB, matId = MaterialIds.MAT_CLOTH)
            // Sculpted Vamp & Heel
            drawChild(bootMat, meshes.beveledBox, 0f, 0.062f, 0.045f, 0.125f, 0.086f, 0.255f, r = bootR * 1.15f, g = bootG * 1.15f, b = bootB * 1.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            // Reinforced Toe Cap + Heavy Lugged Rubber Outsole
            drawChild(bootMat, meshes.sphere, 0f, 0.055f, 0.142f, 0.118f, 0.078f, 0.105f, r = bootR * 1.25f, g = bootG * 1.25f, b = bootB * 1.25f, matId = MaterialIds.MAT_GUNMETAL)
            drawChild(bootMat, meshes.beveledBox, 0f, 0.018f, 0.052f, 0.134f, 0.036f, 0.275f, r = 0.07f, g = 0.07f, b = 0.07f, matId = MaterialIds.MAT_DEFAULT)
        }
        drawBoot(ankleLX, ankleLY, ankleLZ, bootYawL)
        drawBoot(ankleRX, ankleRY, ankleRZ, bootYawR)

        // ====================================================================
        // 2. HIERARCHICAL SPINE / TORSO (Classic PUBG White Shirt & Crimson Tie!)
        // ====================================================================
        val torsoTwistDeg = when {
            spec.isLobbyHeroPose -> -16f + sin(spec.idleTime * 0.9f) * 1.4f // Classic PUBG heroic 3/4 chest angle
            spec.isAiming -> -18f
            else -> -8f
        }
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, pelvisShiftX, pelvisY + 0.04f, 0f)
        Matrix.rotateM(localMat, 0, torsoTwistDeg, 0f, 1f, 0f)
        if (spec.isSprinting && spec.isMoving) Matrix.rotateM(localMat, 0, 9f, 1f, 0f, 0f)
        Matrix.multiplyMM(torsoMat, 0, rootMat, 0, localMat, 0)

        // Utility Belt + Brass Buckle + Magazine Belt Pouch (anchored at waist y = 0.0)
        drawChild(torsoMat, meshes.beveledBox, 0f, 0.01f, 0f, 0.375f, 0.062f, 0.245f, r = leatherR, g = leatherG, b = leatherB, matId = MaterialIds.MAT_CLOTH)
        drawChild(torsoMat, meshes.beveledBox, 0f, 0.01f, 0.124f, 0.078f, 0.052f, 0.024f, r = 0.66f, g = 0.56f, b = 0.32f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)

        // Sculpted Athletic Torso with Zone Zero Crye-Style Tactical Combat Jacket!
        drawChild(torsoMat, meshes.torso, 0f, 0.295f + breathe, 0f, 0.455f, 0.565f, 0.445f, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)

        // Tactical Stand-Up Zip Collar + Woven Tactical Shemagh Neck Scarf (Zone Zero Signature!)
        drawChild(torsoMat, meshes.cylinder, 0f, 0.558f + breathe, 0.006f, 0.168f, 0.068f, 0.168f, rotX = 8f, r = shirt[0] * 0.78f, g = shirt[1] * 0.78f, b = shirt[2] * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        drawChild(torsoMat, meshes.beveledBox, 0f, 0.515f + breathe, 0.088f, 0.162f, 0.072f, 0.076f, rotX = 16f, r = tie[0] * 0.65f + 0.12f, g = tie[1] * 0.65f + 0.12f, b = tie[2] * 0.65f + 0.12f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
        if (spec.ultraDetail) {
            // Dual Tactical Glowstick / Chem-Lights clipped on chest harness
            drawChild(torsoMat, meshes.cylinder, -0.042f, 0.430f + breathe, 0.168f, 0.014f, 0.092f, 0.014f, rotZ = 14f, r = tie[0], g = tie[1], b = tie[2], matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(torsoMat, meshes.cylinder, -0.022f, 0.426f + breathe, 0.168f, 0.014f, 0.086f, 0.014f, rotZ = 10f, r = 0.85f, g = 0.64f, b = 0.16f, matId = MaterialIds.MAT_VISOR_GLASS)
        }

        // ====================================================================
        // 3. TEXTURED PUBG BALLISTIC PLATE CARRIER VEST (Lv1 / Lv2 / Lv3)
        // ====================================================================
        val vestLvl = spec.armorLevel
        if (vestLvl > 0) {
            val (vr, vg, vb) = when (vestLvl) {
                1 -> Triple(0.32f, 0.37f, 0.28f) // Lv1 Olive Police Kevlar
                2 -> Triple(0.46f, 0.42f, 0.31f) // Lv2 Tan Military Plate Carrier
                else -> Triple(0.20f, 0.22f, 0.25f) // Lv3 Heavy Dark-Steel Spetsnaz Plate Carrier
            }
            val depth = 0.265f + vestLvl * 0.018f
            val vestMat = if (vestLvl == 3) MaterialIds.MAT_GUNMETAL else MaterialIds.MAT_CLOTH
            // Front & Back Beveled Ballistic Ceramic Plates (textured with MOLLE webbing!)
            drawChild(torsoMat, meshes.beveledBox, 0f, 0.295f + breathe, 0.068f, 0.345f + vestLvl * 0.015f, 0.360f, depth * 0.56f, r = vr, g = vg, b = vb, matId = vestMat, texId = textures.vestTex)
            drawChild(torsoMat, meshes.beveledBox, 0f, 0.300f + breathe, -0.056f, 0.345f + vestLvl * 0.015f, 0.375f, depth * 0.52f, r = vr * 0.92f, g = vg * 0.92f, b = vb * 0.92f, matId = vestMat, texId = textures.vestTex)
            // Side Cummerbund Straps
            drawChild(torsoMat, meshes.beveledBox, 0f, 0.205f + breathe, 0f, 0.415f + vestLvl * 0.014f, 0.145f, depth * 0.78f, r = vr * 0.85f, g = vg * 0.85f, b = vb * 0.85f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            // Padded Ballistic Shoulder Harness Straps
            drawChild(torsoMat, meshes.beveledBox, -0.135f, 0.495f + breathe, 0.01f, 0.072f, 0.105f, 0.20f, rotZ = 10f, r = vr * 0.86f, g = vg * 0.86f, b = vb * 0.86f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.beveledBox, 0.135f, 0.495f + breathe, 0.01f, 0.072f, 0.105f, 0.20f, rotZ = -10f, r = vr * 0.86f, g = vg * 0.86f, b = vb * 0.86f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)

            // 3 Beveled 5.56 STANAG Magazine Pouches across front chest
            val pouchZ = 0.068f + depth * 0.30f
            for (px in floatArrayOf(-0.105f, 0.0f, 0.105f)) {
                drawChild(torsoMat, meshes.beveledBox, px, 0.195f + breathe, pouchZ, 0.082f, 0.132f, 0.054f, r = vr * 0.78f, g = vg * 0.78f, b = vb * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                if (spec.ultraDetail) {
                    drawChild(torsoMat, meshes.beveledBox, px, 0.262f + breathe, pouchZ, 0.048f, 0.034f, 0.030f, r = 0.20f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL)
                }
            }
            if (spec.ultraDetail) {
                // Tactical Walkie-Talkie Radio + Whip Antenna on Left Chest
                drawChild(torsoMat, meshes.beveledBox, -0.148f, 0.405f + breathe, pouchZ - 0.012f, 0.058f, 0.108f, 0.042f, rotZ = 5f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.cylinder, -0.165f, 0.540f + breathe, pouchZ - 0.012f, 0.011f, 0.22f, 0.011f, rotX = -6f, rotZ = 8f, r = 0.10f, g = 0.10f, b = 0.12f, matId = MaterialIds.MAT_GUNMETAL)
                // Clipped Olive M67 Frag Grenade on Right Pectoral
                drawChild(torsoMat, meshes.sphere, 0.138f, 0.370f + breathe, pouchZ - 0.005f, 0.066f, 0.078f, 0.066f, r = 0.24f, g = 0.31f, b = 0.20f, matId = MaterialIds.MAT_GUNMETAL)
                drawChild(torsoMat, meshes.beveledBox, 0.138f, 0.418f + breathe, pouchZ - 0.005f, 0.025f, 0.030f, 0.025f, r = 0.65f, g = 0.56f, b = 0.28f, matId = MaterialIds.MAT_GUNMETAL)
            }
            if (vestLvl == 3) {
                // Heavy Lv3 Throat Guard Collar + Armored Deltoid Pauldrons
                drawChild(torsoMat, meshes.beveledBox, 0f, 0.525f + breathe, -0.02f, 0.245f, 0.068f, 0.195f, r = 0.20f, g = 0.22f, b = 0.25f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.beveledBox, -0.238f, 0.468f + breathe, 0f, 0.095f, 0.135f, 0.165f, rotZ = 16f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(torsoMat, meshes.beveledBox, 0.238f, 0.468f + breathe, 0f, 0.095f, 0.135f, 0.165f, rotZ = -16f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            }
        }

        // ====================================================================
        // 4. ORIGINAL ZONE ZERO HIP GEAR: COMBAT KNIFE SHEATH + DUMP POUCH + BACKPACK + SLUNG K-98
        // ====================================================================
        val holdingShieldInHand = spec.isLobbyHeroPose && spec.lobbyWeaponPose == LobbyWeaponPose.SHIELD
        if (spec.ultraDetail) {
            // Kydex Tactical Breach Knife Sheath + Knurled Handle angled on left utility hip
            drawChild(torsoMat, meshes.beveledBox, -0.195f, 0.015f, -0.055f, 0.036f, 0.195f, 0.054f, rotX = 22f, rotZ = 14f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.cylinder, -0.188f, 0.135f, -0.020f, 0.032f, 0.105f, 0.036f, rotX = 22f, rotZ = 14f, r = 0.24f, g = 0.22f, b = 0.18f, matId = MaterialIds.MAT_CLOTH)
            // Rear Roll-Up Tactical Dump Pouch on Belt
            drawChild(torsoMat, meshes.beveledBox, -0.085f, 0.01f, -0.145f, 0.135f, 0.145f, 0.072f, r = 0.22f, g = 0.24f, b = 0.20f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
        }

        // Tactical Backpack (Lv0 Hydration -> Lv1 Tan -> Lv2 Olive Rucksack -> Lv3 Heavy Spec-Ops Pack)
        val packLvl = spec.backpackLevel
        val packScale = 0.78f + packLvl * 0.14f
        val (pr, pg, pb) = when (packLvl) {
            0 -> Triple(0.28f, 0.30f, 0.26f)
            1 -> Triple(0.49f, 0.43f, 0.31f)
            2 -> Triple(0.27f, 0.34f, 0.22f)
            else -> Triple(0.19f, 0.21f, 0.24f)
        }
        val packZ = -0.205f - packLvl * 0.016f
        drawChild(torsoMat, meshes.beveledBox, 0f, 0.32f + breathe, packZ, 0.29f * packScale, 0.39f * packScale, 0.15f * packScale, r = pr, g = pg, b = pb, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.beveledBox, 0f, 0.46f + breathe, packZ - 0.015f, 0.30f * packScale, 0.095f * packScale, 0.16f * packScale, rotX = 10f, r = pr * 0.86f, g = pg * 0.86f, b = pb * 0.86f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.beveledBox, 0f, 0.21f + breathe, packZ - 0.072f * packScale, 0.23f * packScale, 0.14f * packScale, 0.068f * packScale, r = pr * 0.78f, g = pg * 0.78f, b = pb * 0.78f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
            drawChild(torsoMat, meshes.beveledBox, -0.072f * packScale, 0.32f + breathe, packZ - 0.078f * packScale, 0.030f, 0.30f * packScale, 0.020f, r = 0.12f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_GUNMETAL)
            drawChild(torsoMat, meshes.beveledBox, 0.072f * packScale, 0.32f + breathe, packZ - 0.078f * packScale, 0.030f, 0.30f * packScale, 0.020f, r = 0.12f, g = 0.12f, b = 0.13f, matId = MaterialIds.MAT_GUNMETAL)
            // Routed Hydration Pack Tube arching over right shoulder strap
            drawChild(torsoMat, meshes.cylinder, 0.142f, 0.520f + breathe, -0.02f, 0.018f, 0.22f, 0.018f, rotX = 82f, r = 0.18f, g = 0.20f, b = 0.17f, matId = MaterialIds.MAT_CLOTH)
            drawChild(torsoMat, meshes.cylinder, 0.142f, 0.435f + breathe, 0.125f, 0.017f, 0.16f, 0.017f, rotX = 12f, r = 0.18f, g = 0.20f, b = 0.17f, matId = MaterialIds.MAT_CLOTH)
        }

        // Slung Secondary Kar98k Sniper Rifle angled diagonally across the backpack!
        if (spec.hasSecondaryWeapon) {
            val slingZ = packZ - 0.088f * packScale - 0.028f
            drawChild(torsoMat, meshes.cylinder, 0.05f, 0.38f + breathe, slingZ, 0.038f, 0.98f, 0.038f, rotZ = -34f, r = 0.20f, g = 0.22f, b = 0.25f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.beveledBox, -0.02f, 0.27f + breathe, slingZ - 0.01f, 0.064f, 0.36f, 0.074f, rotZ = -34f, r = 0.38f, g = 0.24f, b = 0.14f, matId = MaterialIds.MAT_WOOD_CRATE)
            if (spec.ultraDetail) {
                drawChild(torsoMat, meshes.cylinder, 0.04f, 0.42f + breathe, slingZ - 0.052f, 0.044f, 0.24f, 0.044f, rotZ = -34f, r = 0.13f, g = 0.14f, b = 0.16f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            }
        }

        // ====================================================================
        // 5. SCULPTED REALISTIC HUMAN HEAD, PAINTED FACE, SWEPT HAIR & ALTYN HELMET
        // ====================================================================
        // Neck & Head Counter-Rotation (gazing steadily toward camera in Lobby!)
        val headYawOffset = -torsoTwistDeg * 0.88f + sin(spec.idleTime * 0.7f) * 2.2f
        val headPitchOffset = if (spec.isLobbyHeroPose) -2f else 0f
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, 0f, 0.595f + breathe, 0.008f)
        Matrix.rotateM(localMat, 0, headYawOffset, 0f, 1f, 0f)
        Matrix.rotateM(localMat, 0, headPitchOffset, 1f, 0f, 0f)
        Matrix.multiplyMM(headMat, 0, torsoMat, 0, localMat, 0)

        // Muscular Neck Cylinder
        drawChild(headMat, meshes.cylinder, 0f, -0.025f, 0f, 0.115f, 0.135f, 0.115f, r = skinR * 0.92f, g = skinG * 0.92f, b = skinB * 0.92f, matId = MaterialIds.MAT_SKIN)

        // Sculpted Realistic Human Head with 512x512 Painted Male Survivor Face Texture!
        drawChild(headMat, meshes.head, 0f, 0.118f, 0.008f, 0.215f, 0.252f, 0.228f, r = 1.0f, g = 1.0f, b = 1.0f, matId = MaterialIds.MAT_SKIN, texId = textures.faceTex)
        if (spec.ultraDetail) {
            // Subtle Sculpted Ears
            drawChild(headMat, meshes.sphere, -0.092f, 0.105f, 0.0f, 0.032f, 0.058f, 0.036f, r = skinR * 0.90f, g = skinG * 0.90f, b = skinB * 0.90f, matId = MaterialIds.MAT_SKIN)
            drawChild(headMat, meshes.sphere, 0.092f, 0.105f, 0.0f, 0.032f, 0.058f, 0.036f, r = skinR * 0.90f, g = skinG * 0.90f, b = skinB * 0.90f, matId = MaterialIds.MAT_SKIN)
        }

        // ComTac Tactical Ear-Pro Headset + Boom Mic (Visible on Face, Recon & Spec-Ops!)
        if (spec.ultraDetail && spec.helmetLevel < 3) {
            drawChild(headMat, meshes.beveledBox, -0.112f, 0.108f, 0.002f, 0.042f, 0.082f, 0.068f, r = 0.19f, g = 0.21f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(headMat, meshes.beveledBox, 0.112f, 0.108f, 0.002f, 0.042f, 0.082f, 0.068f, r = 0.19f, g = 0.21f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            // Boom mic curving around left cheek
            drawChild(headMat, meshes.cylinder, -0.088f, 0.068f, 0.068f, 0.010f, 0.095f, 0.010f, rotX = 76f, rotZ = -34f, r = 0.12f, g = 0.13f, b = 0.14f, matId = MaterialIds.MAT_GUNMETAL)
            drawChild(headMat, meshes.sphere, -0.048f, 0.056f, 0.112f, 0.022f, 0.018f, 0.024f, r = 0.10f, g = 0.10f, b = 0.11f, matId = MaterialIds.MAT_CLOTH)
        }

        // Original Zone Zero Modular Ballistic Headgear: FACE / LV.1 RECON / LV.2 FAST SPEC-OPS / LV.3 VANGUARD NVG!
        when (spec.helmetLevel) {
            0 -> {
                // Sculpted Layered Hair Cap + ComTac Headband Strap
                drawChild(headMat, meshes.hair, 0f, 0.128f, 0.004f, 0.224f, 0.252f, 0.236f, r = 0.20f, g = 0.15f, b = 0.11f, matId = MaterialIds.MAT_CLOTH, texId = textures.hairTex)
                if (spec.ultraDetail) {
                    drawChild(headMat, meshes.beveledBox, 0f, 0.252f, 0.002f, 0.228f, 0.022f, 0.036f, r = 0.14f, g = 0.15f, b = 0.16f, matId = MaterialIds.MAT_CLOTH)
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
                // Front Wilcox NVG Shroud + Side ARC Rails
                drawChild(headMat, meshes.beveledBox, 0f, 0.188f, 0.144f, 0.056f, 0.062f, 0.030f, rotX = -14f, r = 0.14f, g = 0.15f, b = 0.17f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                drawChild(headMat, meshes.beveledBox, -0.138f, 0.148f, 0.018f, 0.022f, 0.036f, 0.125f, r = 0.16f, g = 0.17f, b = 0.19f, matId = MaterialIds.MAT_GUNMETAL)
                drawChild(headMat, meshes.beveledBox, 0.138f, 0.148f, 0.018f, 0.022f, 0.036f, 0.125f, r = 0.16f, g = 0.17f, b = 0.19f, matId = MaterialIds.MAT_GUNMETAL)
                // Tinted Forehead Goggles
                drawChild(headMat, meshes.altynVisor, 0f, 0.162f, 0.018f, 0.284f, 0.062f, 0.292f, rotX = -8f, r = 0.06f, g = 0.13f, b = 0.20f, matId = MaterialIds.MAT_VISOR_GLASS)
            }
            else -> {
                // Lv3 ZONE ZERO VANGUARD HELMET:
                // Matte titanium high-cut shell + Dual-Tube Panoramic NVG mount + Armored Chin Mandible + Cyan-Tinted Reflective Visor!
                drawChild(headMat, meshes.altynHelmet, 0f, 0.138f, 0.002f, 0.302f, 0.288f, 0.312f, r = 0.19f, g = 0.21f, b = 0.24f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                // Sculpted Armored Lower Jaw Mandible Guard
                drawChild(headMat, meshes.altynVisor, 0f, 0.062f, 0.016f, 0.292f, 0.098f, 0.304f, rotX = 8f, r = 0.22f, g = 0.24f, b = 0.27f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                // Sleek Curved Tactical Ballistic Visor with Cyan Anti-Glare Tint
                drawChild(headMat, meshes.altynVisor, 0f, 0.122f, 0.024f, 0.288f, 0.072f, 0.310f, rotX = 2f, r = 0.06f, g = 0.26f, b = 0.36f, matId = MaterialIds.MAT_VISOR_GLASS)
                if (spec.ultraDetail) {
                    // Flipped-Up Dual-Tube Night Vision Goggles (NVG) mounted on forehead shroud!
                    drawChild(headMat, meshes.beveledBox, 0f, 0.204f, 0.136f, 0.068f, 0.056f, 0.044f, rotX = -18f, r = 0.14f, g = 0.15f, b = 0.18f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    for (nx in floatArrayOf(-0.044f, 0.044f)) {
                        drawChild(headMat, meshes.cylinder, nx, 0.236f, 0.152f, 0.046f, 0.105f, 0.046f, rotX = 52f, r = 0.12f, g = 0.13f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                        drawChild(headMat, meshes.cylinder, nx, 0.266f, 0.194f, 0.038f, 0.016f, 0.038f, rotX = 52f, r = 0.06f, g = 0.56f, b = 0.68f, matId = MaterialIds.MAT_VISOR_GLASS)
                    }
                    // Side ARC Mount Rails & Counterweight Battery Pack at rear of helmet
                    drawChild(headMat, meshes.beveledBox, -0.150f, 0.130f, 0.022f, 0.024f, 0.042f, 0.118f, r = 0.28f, g = 0.30f, b = 0.34f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    drawChild(headMat, meshes.beveledBox, 0.150f, 0.130f, 0.022f, 0.024f, 0.042f, 0.118f, r = 0.28f, g = 0.30f, b = 0.34f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
                    drawChild(headMat, meshes.beveledBox, 0f, 0.115f, -0.154f, 0.095f, 0.062f, 0.038f, r = 0.15f, g = 0.16f, b = 0.18f, matId = MaterialIds.MAT_CLOTH, texId = textures.vestTex)
                }
            }
        }

        // ====================================================================
        // 6. WEAPON RIG & 2-BONE ANALYTICAL IK ARMS (100% LOCKED GRIP!)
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
            // Zone Zero Tactical Breach Shield + Sidearm Ready Pose!
            handLX = -0.205f; handLY = 0.285f + breathe; handLZ = 0.295f
            handRX = 0.235f; handRY = 0.195f + breathe; handRZ = 0.225f

            Matrix.setIdentityM(localMat, 0)
            Matrix.translateM(localMat, 0, handLX - 0.02f, handLY + 0.03f, handLZ + 0.08f)
            Matrix.rotateM(localMat, 0, 26f, 0f, 1f, 0f)
            Matrix.rotateM(localMat, 0, -6f, 1f, 0f, 0f)
            Matrix.multiplyMM(weaponMat, 0, torsoMat, 0, localMat, 0)
            // Matte Carbon-Steel Ballistic Breach Shield + Reinforced Viewport + Side Rivets
            drawChild(weaponMat, meshes.beveledBox, 0f, 0f, 0f, 0.44f, 0.72f, 0.042f, r = 0.16f, g = 0.18f, b = 0.21f, matId = MaterialIds.MAT_CAST_IRON, texId = textures.metalWearTex)
            drawChild(weaponMat, meshes.beveledBox, 0f, 0.18f, 0.018f, 0.26f, 0.095f, 0.024f, r = 0.07f, g = 0.26f, b = 0.36f, matId = MaterialIds.MAT_VISOR_GLASS)
            drawChild(weaponMat, meshes.beveledBox, 0f, -0.14f, 0.020f, 0.30f, 0.045f, 0.014f, r = tie[0], g = tie[1], b = tie[2], matId = MaterialIds.MAT_GUNMETAL)
        } else if (effectiveWeapon != null) {
            Matrix.setIdentityM(localMat, 0)
            if (spec.isLobbyHeroPose) {
                Matrix.translateM(localMat, 0, 0.035f, 0.255f + breathe, 0.265f)
                Matrix.rotateM(localMat, 0, -52f, 0f, 1f, 0f)
                Matrix.rotateM(localMat, 0, 14f, 1f, 0f, 0f)
                Matrix.rotateM(localMat, 0, 6f, 0f, 0f, 1f)
            } else {
                val aimLift = if (spec.isAiming || spec.isShooting) 0.055f else 0f
                Matrix.translateM(localMat, 0, 0.135f, 0.305f + breathe + aimLift, 0.315f + recoilKick)
                Matrix.rotateM(localMat, 0, if (spec.isAiming) 6f else -14f, 0f, 1f, 0f)
                Matrix.rotateM(localMat, 0, (if (spec.isAiming) -2f else 6f) - spec.aimPitchDeg * 0.65f, 1f, 0f, 0f)
            }
            // Transform exact weapon grip anchors into Torso Local Space for 100% locked IK!
            // Pistol grip local = (0, -0.075, -0.095), Foregrip/Handguard local = (0, -0.035, +0.235)
            tmpVec[0] = 0f; tmpVec[1] = -0.075f; tmpVec[2] = -0.095f; tmpVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, localMat, 0, tmpVec, 0)
            handRX = outVec[0]; handRY = outVec[1]; handRZ = outVec[2]

            tmpVec[0] = 0f; tmpVec[1] = -0.030f; tmpVec[2] = 0.235f; tmpVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, localMat, 0, tmpVec, 0)
            handLX = outVec[0]; handLY = outVec[1]; handLZ = outVec[2]

            Matrix.multiplyMM(weaponMat, 0, torsoMat, 0, localMat, 0)
            drawDetailedWeapon(weaponMat, effectiveWeapon, spec.hasScope, spec.isSilenced, spec.ultraDetail, ::drawChild)
        } else {
            // Unarmed Natural Athletic Arm Swing
            val swing = if (spec.alive && spec.isMoving) sin(spec.animTime) * 0.24f else 0f
            handRX = 0.255f; handRY = 0.02f + breathe; handRZ = -swing
            handLX = -0.255f; handLY = 0.02f + breathe; handLZ = swing
        }

        // Solve Exact 2-Bone IK for Right & Left Elbows in Torso Local Space!
        val elbowR = FloatArray(3)
        val elbowL = FloatArray(3)
        solveTwoBoneIK(shRX, shRY, shRZ, handRX, handRY, handRZ, 0.46f, 0.16f, -0.18f, upperArmLen, forearmLen, elbowR)
        solveTwoBoneIK(shLX, shLY, shLZ, handLX, handLY, handLZ, -0.44f, 0.12f, 0.04f, upperArmLen, forearmLen, elbowL)

        // Rounded Deltoid Caps + Tactical Sleeve Insignia Patch
        drawChild(torsoMat, meshes.sphere, shRX, shRY, shRZ, 0.145f, 0.145f, 0.145f, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        drawChild(torsoMat, meshes.sphere, shLX, shLY, shLZ, 0.145f, 0.145f, 0.145f, r = shirt[0], g = shirt[1], b = shirt[2], matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.beveledBox, shLX - 0.072f, shLY - 0.028f, shLZ, 0.014f, 0.056f, 0.072f, rotZ = 10f, r = tie[0] * 0.85f, g = tie[1] * 0.85f, b = tie[2] * 0.85f, matId = MaterialIds.MAT_CLOTH)
        }

        // Right Arm: Rolled Shirt Upper Sleeve -> Muscular Tanned Forearm -> Tactical Gloved Hand
        drawBone(torsoMat, meshes.upperArm, shRX, shRY, shRZ, elbowR[0], elbowR[1], elbowR[2], 0.120f, 0.120f, shirt[0], shirt[1], shirt[2], MaterialIds.MAT_CLOTH, textures.shirtTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.sphere, elbowR[0], elbowR[1], elbowR[2], 0.105f, 0.105f, 0.105f, r = shirt[0] * 0.90f, g = shirt[1] * 0.90f, b = shirt[2] * 0.90f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
        }
        drawBone(torsoMat, meshes.forearm, elbowR[0], elbowR[1], elbowR[2], handRX, handRY, handRZ, 0.095f, 0.095f, skinR, skinG, skinB, MaterialIds.MAT_SKIN)
        drawChild(torsoMat, meshes.beveledBox, handRX, handRY, handRZ, 0.068f, 0.076f, 0.088f, r = gloveR, g = gloveG, b = gloveB, matId = MaterialIds.MAT_CLOTH)

        // Left Arm: Rolled Shirt Upper Sleeve -> Muscular Forearm + Tactical Wrist GPS Unit -> Gloved Hand
        drawBone(torsoMat, meshes.upperArm, shLX, shLY, shLZ, elbowL[0], elbowL[1], elbowL[2], 0.120f, 0.120f, shirt[0], shirt[1], shirt[2], MaterialIds.MAT_CLOTH, textures.shirtTex)
        if (spec.ultraDetail) {
            drawChild(torsoMat, meshes.sphere, elbowL[0], elbowL[1], elbowL[2], 0.105f, 0.105f, 0.105f, r = shirt[0] * 0.90f, g = shirt[1] * 0.90f, b = shirt[2] * 0.90f, matId = MaterialIds.MAT_CLOTH, texId = textures.shirtTex)
            // Spec-Ops Forearm Wrist-Mounted Tactical GPS Computer with Cyan Screen
            val wx = elbowL[0] * 0.24f + handLX * 0.76f
            val wy = elbowL[1] * 0.24f + handLY * 0.76f
            val wz = elbowL[2] * 0.24f + handLZ * 0.76f
            drawChild(torsoMat, meshes.beveledBox, wx, wy, wz, 0.086f, 0.072f, 0.096f, r = 0.12f, g = 0.13f, b = 0.15f, matId = MaterialIds.MAT_GUNMETAL, texId = textures.metalWearTex)
            drawChild(torsoMat, meshes.beveledBox, wx - 0.008f, wy + 0.032f, wz + 0.005f, 0.056f, 0.016f, 0.064f, r = 0.08f, g = 0.72f, b = 0.88f, matId = MaterialIds.MAT_VISOR_GLASS)
        }
        drawBone(torsoMat, meshes.forearm, elbowL[0], elbowL[1], elbowL[2], handLX, handLY, handLZ, 0.095f, 0.095f, skinR, skinG, skinB, MaterialIds.MAT_SKIN)
        drawChild(torsoMat, meshes.beveledBox, handLX, handLY, handLZ, 0.070f, 0.074f, 0.088f, r = gloveR, g = gloveG, b = gloveB, matId = MaterialIds.MAT_CLOTH)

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
