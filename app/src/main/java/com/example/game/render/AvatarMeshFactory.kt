package com.example.game.render

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// SECTION: HIGH-CRAFT PUBG / FREE FIRE HERO AVATAR SCULPTED 3D MESH FACTORY
// ============================================================================

object AvatarMeshFactory {

    private class MeshBuilder {
        private val vList = ArrayList<Float>(1024)
        private val iList = ArrayList<Int>(1024)

        val vertexCount: Int get() = vList.size / 11

        fun addVertex(x: Float, y: Float, z: Float, u: Float, v: Float): Int {
            val idx = vertexCount
            vList.add(x); vList.add(y); vList.add(z)
            vList.add(0f); vList.add(1f); vList.add(0f) // placeholder normal
            vList.add(1f); vList.add(1f); vList.add(1f) // neutral white color
            vList.add(u); vList.add(v)
            return idx
        }

        fun addTri(a: Int, b: Int, c: Int) {
            iList.add(a); iList.add(b); iList.add(c)
        }

        fun addQuad(a: Int, b: Int, c: Int, d: Int) {
            iList.add(a); iList.add(b); iList.add(c)
            iList.add(a); iList.add(c); iList.add(d)
        }

        /**
         * Adds a thick sculpted tapered 3D hair tuft ribbon along a quadratic Bezier curve
         * (with hexagonal cross-section so strands have genuine 3D volume and never look paper-thin).
         */
        fun addHairTuft(
            p0x: Float, p0y: Float, p0z: Float,
            p1x: Float, p1y: Float, p1z: Float,
            p2x: Float, p2y: Float, p2z: Float,
            baseWidth: Float,
            baseThick: Float,
            steps: Int = 7,
            sides: Int = 6
        ) {
            val startVert = vertexCount
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val inv = 1f - t
                // Position on quadratic Bezier
                val cx = inv * inv * p0x + 2f * inv * t * p1x + t * t * p2x
                val cy = inv * inv * p0y + 2f * inv * t * p1y + t * t * p2y
                val cz = inv * inv * p0z + 2f * inv * t * p1z + t * t * p2z

                // Tangent vector along strand
                var tx = 2f * inv * (p1x - p0x) + 2f * t * (p2x - p1x)
                var ty = 2f * inv * (p1y - p0y) + 2f * t * (p2y - p1y)
                var tz = 2f * inv * (p1z - p0z) + 2f * t * (p2z - p1z)
                val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
                tx /= tLen; ty /= tLen; tz /= tLen

                // Outward radial normal reference from head center (0, 0, 0)
                var rx = cx; var ry = cy; var rz = cz
                val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
                rx /= rLen; ry /= rLen; rz /= rLen

                // Side axis B = normalize(T x R)
                var bx = ty * rz - tz * ry
                var by = tz * rx - tx * rz
                var bz = tx * ry - ty * rx
                val bLen = sqrt(bx * bx + by * by + bz * bz)
                if (bLen < 1e-4f) {
                    bx = 1f; by = 0f; bz = 0f
                } else {
                    bx /= bLen; by /= bLen; bz /= bLen
                }

                // Orthogonal outward normal N = normalize(B x T)
                var nx = by * tz - bz * ty
                var ny = bz * tx - bx * tz
                var nz = bx * ty - by * tx
                val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                nx /= nLen; ny /= nLen; nz /= nLen

                // Natural root-to-tip taper profile (full near root/mid, sharp feathered tip!)
                val profile = when {
                    t < 0.18f -> 0.78f + (t / 0.18f) * 0.22f
                    else -> ((1f - (t - 0.18f) / 0.82f).coerceAtLeast(0.03f)).pow(0.72f)
                }
                val w = baseWidth * profile
                val h = baseThick * profile

                for (k in 0..sides) {
                    val ang = (k.toFloat() / sides) * (PI * 2.0)
                    val ca = cos(ang).toFloat()
                    val sa = sin(ang).toFloat()
                    // Slight ridge along outer spine for crisp anisotropic hair reflection
                    val ridge = if (sa > 0f) 1.15f else 0.78f
                    val vx = cx + bx * (ca * w) + nx * (sa * h * ridge)
                    val vy = cy + by * (ca * w) + ny * (sa * h * ridge)
                    val vz = cz + bz * (ca * w) + nz * (sa * h * ridge)
                    addVertex(vx, vy, vz, k.toFloat() / sides, t)
                }
            }
            val stride = sides + 1
            for (s in 0 until steps) {
                for (k in 0 until sides) {
                    val a = startVert + s * stride + k
                    val b = a + 1
                    val c = a + stride + 1
                    val d = a + stride
                    addQuad(a, b, c, d)
                }
            }
        }

        /** Adds a smooth closed organic cap shell covering top/back of skull. */
        fun addSkullCap(
            latSteps: Int,
            lonSteps: Int,
            vMin: Float,
            vMax: Float,
            radiusScale: (u: Float, v: Float, theta: Float, phi: Float) -> FloatArray // returns [rx, ry, rz, yOfs]
        ) {
            val base = vertexCount
            for (r in 0..latSteps) {
                val fracV = r.toFloat() / latSteps
                val v = vMin + fracV * (vMax - vMin)
                val phi = v * PI.toFloat()
                val sp = sin(phi)
                val cp = cos(phi)
                for (c in 0..lonSteps) {
                    val u = c.toFloat() / lonSteps
                    val theta = u * (PI * 2.0).toFloat()
                    val sc = radiusScale(u, v, theta, phi)
                    val x = cos(theta) * sp * sc[0]
                    val y = cp * sc[1] + sc[3]
                    val z = sin(theta) * sp * sc[2]
                    addVertex(x, y, z, u, fracV)
                }
            }
            val stride = lonSteps + 1
            for (r in 0 until latSteps) {
                for (c in 0 until lonSteps) {
                    val a = base + r * stride + c
                    val b = a + 1
                    val d = a + stride
                    val e = d + 1
                    addQuad(a, d, e, b)
                }
            }
        }

        fun build(): GpuMesh {
            val verts = vList.toFloatArray()
            val inds = iList.toIntArray()
            computeSmoothNormals(verts, inds)
            return uploadInterleaved(verts, inds)
        }
    }

    private fun computeSmoothNormals(verts: FloatArray, indices: IntArray) {
        val vCount = verts.size / 11
        for (i in 0 until vCount) {
            verts[i * 11 + 3] = 0f
            verts[i * 11 + 4] = 0f
            verts[i * 11 + 5] = 0f
        }
        var t = 0
        while (t + 2 < indices.size) {
            val i0 = indices[t] * 11
            val i1 = indices[t + 1] * 11
            val i2 = indices[t + 2] * 11
            val e1x = verts[i1] - verts[i0]
            val e1y = verts[i1 + 1] - verts[i0 + 1]
            val e1z = verts[i1 + 2] - verts[i0 + 2]
            val e2x = verts[i2] - verts[i0]
            val e2y = verts[i2 + 1] - verts[i0 + 1]
            val e2z = verts[i2 + 2] - verts[i0 + 2]
            val nx = e1y * e2z - e1z * e2y
            val ny = e1z * e2x - e1x * e2z
            val nz = e1x * e2y - e1y * e2x
            verts[i0 + 3] += nx; verts[i0 + 4] += ny; verts[i0 + 5] += nz
            verts[i1 + 3] += nx; verts[i1 + 4] += ny; verts[i1 + 5] += nz
            verts[i2 + 3] += nx; verts[i2 + 4] += ny; verts[i2 + 5] += nz
            t += 3
        }
        for (i in 0 until vCount) {
            val o = i * 11 + 3
            val nx = verts[o]; val ny = verts[o + 1]; val nz = verts[o + 2]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                verts[o] = nx / len; verts[o + 1] = ny / len; verts[o + 2] = nz / len
            } else {
                verts[o] = 0f; verts[o + 1] = 1f; verts[o + 2] = 0f
            }
        }
    }

    private fun uploadInterleaved(vertices: FloatArray, indices: IntArray): GpuMesh {
        val vaos = IntArray(1); GLES30.glGenVertexArrays(1, vaos, 0)
        val vbos = IntArray(1); GLES30.glGenBuffers(1, vbos, 0)
        val ibos = IntArray(1); GLES30.glGenBuffers(1, ibos, 0)

        GLES30.glBindVertexArray(vaos[0])
        val vb: FloatBuffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(vertices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vb, GLES30.GL_STATIC_DRAW)

        val ib: IntBuffer = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        ib.put(indices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibos[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, ib, GLES30.GL_STATIC_DRAW)

        val stride = 11 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(6)
        GLES30.glVertexAttribPointer(6, 2, GLES30.GL_FLOAT, false, stride, 9 * 4)
        GLES30.glBindVertexArray(0)

        return GpuMesh(vaos[0], vbos[0], ibos[0], indices.size)
    }

    // ========================================================================
    // 1. SCULPTED MALE & FEMALE HERO HEADS (Matches SoldierTextures UV u=0.25 front!)
    // ========================================================================

    fun createHeroHeadMesh(isFemale: Boolean, stacks: Int = 34, slices: Int = 42): GpuMesh {
        val mb = MeshBuilder()
        val jawSharp = if (isFemale) 0.72f else 0.90f
        val browProm = if (isFemale) 0.022f else 0.044f
        val cheekLift = if (isFemale) 0.036f else 0.026f
        val chinDrop = if (isFemale) -0.022f else -0.038f

        for (r in 0..stacks) {
            val v = r.toFloat() / stacks // 0 = crown, 1 = chin/neck base
            val phi = v * PI.toFloat()
            val sp = sin(phi)
            val cp = cos(phi)
            for (c in 0..slices) {
                val u = c.toFloat() / slices // 0.25 = +Z (front face!)
                val theta = u * (PI * 2.0).toFloat()
                val ct = cos(theta)
                val st = sin(theta)

                // Base anatomical cranium ovoid
                var rx = 0.44f
                var ry = 0.50f
                var rz = 0.48f

                // Taper lower half into sculpted jaw & chin
                val lowerT = ((v - 0.50f) / 0.50f).coerceIn(0f, 1f)
                rx *= (1f - lowerT * (if (isFemale) 0.36f else 0.24f))
                rz *= (1f - lowerT * 0.14f)

                // Back-of-head occipital fullness
                if (st < 0f) {
                    val occ = (-st) * exp(-((v - 0.44f) / 0.22f).pow(2))
                    rz += occ * 0.045f
                }

                // Front facial anatomy features (centered around u = 0.25 -> ct = 0, st = +1)
                val frontMask = max(0f, st)
                var zBoost = 0f
                var yShift = 0f
                if (frontMask > 0.05f) {
                    val du = (u - 0.25f)
                    // Brow ridge
                    val brow = exp(-((v - 0.415f) / 0.045f).pow(2)) * exp(-(du / 0.11f).pow(2))
                    zBoost += brow * browProm

                    // Subtle orbital eye-socket hollows
                    val eyeL = exp(-((v - 0.468f) / 0.032f).pow(2)) * exp(-((du + 0.047f) / 0.034f).pow(2))
                    val eyeR = exp(-((v - 0.468f) / 0.032f).pow(2)) * exp(-((du - 0.047f) / 0.034f).pow(2))
                    zBoost -= (eyeL + eyeR) * 0.036f

                    // Sculpted nose bridge & tip
                    val noseBridge = exp(-((v - 0.535f) / 0.060f).pow(2)) * exp(-(du / 0.022f).pow(2))
                    val noseTip = exp(-((v - 0.578f) / 0.024f).pow(2)) * exp(-(du / 0.025f).pow(2))
                    zBoost += noseBridge * 0.058f + noseTip * 0.048f

                    // High sculpted cheekbones
                    val cheekL = exp(-((v - 0.558f) / 0.048f).pow(2)) * exp(-((du + 0.068f) / 0.042f).pow(2))
                    val cheekR = exp(-((v - 0.558f) / 0.048f).pow(2)) * exp(-((du - 0.068f) / 0.042f).pow(2))
                    zBoost += (cheekL + cheekR) * cheekLift

                    // Subtle upper & lower lip pillow projection
                    val lips = exp(-((v - 0.654f) / 0.024f).pow(2)) * exp(-(du / 0.036f).pow(2))
                    zBoost += lips * 0.026f

                    // Chin projection & defined jawline
                    val chin = exp(-((v - 0.775f) / 0.055f).pow(2)) * exp(-(du / (0.046f * jawSharp)).pow(2))
                    zBoost += chin * (if (isFemale) 0.034f else 0.050f)
                    yShift += chin * chinDrop
                }

                // Slightly narrow temple planes above cheekbones for sleek hero proportions
                val temple = exp(-((v - 0.40f) / 0.09f).pow(2)) * (abs(ct) * 0.85f)
                rx -= temple * 0.024f

                val x = ct * sp * rx
                val y = cp * ry + yShift
                val z = st * sp * rz + zBoost
                mb.addVertex(x, y, z, u, v)
            }
        }
        val stride = slices + 1
        for (r in 0 until stacks) {
            for (c in 0 until slices) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, d, e, b)
            }
        }
        return mb.build()
    }

    // ========================================================================
    // 2. 5 MULTI-TUFT 3D HAIRSTYLES (PUBG Victor, Hayato Ronin, Kira Ponytail, Valkyrie Bob, Ghost Beanie)
    // ========================================================================

    /** Sleek PUBG-style tapered undercut with swept-back volumetric top locks! */
    fun createLayeredUndercutHairMesh(): GpuMesh {
        val mb = MeshBuilder()
        // Smooth fitted hair volume cap over crown & back
        mb.addSkullCap(14, 28, 0.0f, 0.56f) { u, v, _, _ ->
            val front = sin(u * PI * 2.0).toFloat()
            val topLift = exp(-((v - 0.14f) / 0.18f).pow(2)) * (if (front > 0f) 0.085f else 0.035f)
            val rx = 0.475f + (if (v < 0.34f) 0.025f else -0.018f)
            val ry = 0.525f + topLift
            val rz = 0.515f + (if (front > 0.2f && v < 0.38f) 0.055f else 0.015f)
            floatArrayOf(rx, ry, rz, 0.035f)
        }
        // Sculpted swept-back pompadour & side-part hair lock ribbons!
        val tuftOffsets = floatArrayOf(-0.26f, -0.18f, -0.10f, -0.02f, 0.06f, 0.14f, 0.22f, 0.28f)
        for ((idx, ox) in tuftOffsets.withIndex()) {
            val sideSweep = ox * 0.65f + 0.08f
            val lift = 0.56f - abs(ox) * 0.24f + (if (idx % 2 == 0) 0.03f else 0f)
            mb.addHairTuft(
                p0x = ox * 0.85f, p0y = 0.34f - abs(ox) * 0.14f, p0z = 0.44f - abs(ox) * 0.32f,
                p1x = ox + sideSweep * 0.25f, p1y = lift + 0.08f, p1z = 0.12f,
                p2x = ox * 1.05f + sideSweep * 0.45f, p2y = 0.24f - abs(ox) * 0.18f, p2z = -0.48f,
                baseWidth = 0.085f,
                baseThick = 0.052f
            )
        }
        // Front side-swept tactical fringe lock across right brow
        mb.addHairTuft(
            p0x = -0.14f, p0y = 0.42f, p0z = 0.38f,
            p1x = 0.04f, p1y = 0.36f, p1z = 0.52f,
            p2x = 0.24f, p2y = 0.22f, p2z = 0.42f,
            baseWidth = 0.082f,
            baseThick = 0.044f
        )
        return mb.build()
    }

    /** Iconic Free Fire Hayato / Chrono dynamic multi-blade spiky Ronin hair! */
    fun createSpikyRoninHairMesh(): GpuMesh {
        val mb = MeshBuilder()
        // Base hair shell covering crown and nape
        mb.addSkullCap(14, 26, 0.0f, 0.60f) { u, v, _, _ ->
            val back = max(0f, -sin(u * PI * 2.0).toFloat())
            val rx = 0.478f
            val ry = 0.525f
            val rz = 0.518f + back * 0.045f * v
            floatArrayOf(rx, ry, rz, 0.025f)
        }
        // 11 Crown & Back swept dynamic Ronin hair blades
        for (i in 0 until 11) {
            val frac = (i / 10f) * 2f - 1f // -1..1
            val ang = frac * 1.15f
            val bx = sin(ang) * 0.34f
            val bz = cos(ang) * 0.18f - 0.05f
            val tipLift = 0.62f - abs(frac) * 0.24f + (if (i % 2 == 0) 0.06f else -0.02f)
            mb.addHairTuft(
                p0x = bx * 0.65f, p0y = 0.42f, p0z = bz + 0.12f,
                p1x = bx * 1.25f, p1y = tipLift + 0.10f, p1z = -0.20f,
                p2x = bx * 1.55f, p2y = tipLift - 0.18f, p2z = -0.66f,
                baseWidth = 0.095f,
                baseThick = 0.056f
            )
        }
        // 5 Sharp Anime-Tactical Forehead Bang Spikes framing eyes & temples!
        val bangSpecs = arrayOf(
            floatArrayOf(-0.28f, -0.34f, 0.14f, 0.40f),
            floatArrayOf(-0.15f, -0.18f, 0.18f, 0.49f),
            floatArrayOf(-0.02f,  0.04f, 0.20f, 0.52f),
            floatArrayOf( 0.14f,  0.19f, 0.17f, 0.49f),
            floatArrayOf( 0.28f,  0.34f, 0.14f, 0.40f)
        )
        for (b in bangSpecs) {
            mb.addHairTuft(
                p0x = b[0] * 0.7f, p0y = 0.46f, p0z = 0.22f,
                p1x = b[0], p1y = 0.34f, p1z = b[3] + 0.04f,
                p2x = b[1], p2y = b[2], p2z = b[3] - 0.02f,
                baseWidth = 0.068f,
                baseThick = 0.038f
            )
        }
        // Nape flared back spikes
        for (side in floatArrayOf(-0.22f, 0f, 0.22f)) {
            mb.addHairTuft(
                p0x = side, p0y = 0.05f, p0z = -0.44f,
                p1x = side * 1.25f, p1y = -0.14f, p1z = -0.56f,
                p2x = side * 1.45f, p2y = -0.32f, p2z = -0.62f,
                baseWidth = 0.082f,
                baseThick = 0.042f
            )
        }
        return mb.build()
    }

    /** Sleek PUBG / Free Fire Heroine High Ponytail with Flowing S-Curve Tail & Cheek-Framing Bangs! */
    fun createHighPonytailHairMesh(): GpuMesh {
        val mb = MeshBuilder()
        // Smooth sleek pulled-back crown hair wrap
        mb.addSkullCap(14, 28, 0.0f, 0.62f) { u, v, _, _ ->
            val back = max(0f, -sin(u * PI * 2.0).toFloat())
            val rx = 0.472f
            val ry = 0.518f
            val rz = 0.505f + back * 0.022f
            floatArrayOf(rx, ry, rz, 0.02f)
        }
        // Main thick flowing high ponytail arching gracefully down the back (4 layered cascading ribbons)
        val tailOffsets = arrayOf(
            floatArrayOf( 0.00f,  0.34f, -0.48f,  0.00f,  0.14f, -0.84f,  0.00f, -0.62f, -0.70f, 0.145f, 0.088f),
            floatArrayOf(-0.07f,  0.32f, -0.48f, -0.16f,  0.06f, -0.80f, -0.18f, -0.54f, -0.68f, 0.095f, 0.056f),
            floatArrayOf( 0.07f,  0.32f, -0.48f,  0.16f,  0.06f, -0.80f,  0.18f, -0.54f, -0.68f, 0.095f, 0.056f),
            floatArrayOf( 0.00f,  0.37f, -0.46f,  0.03f,  0.30f, -0.86f,  0.06f, -0.38f, -0.82f, 0.105f, 0.060f)
        )
        for (t in tailOffsets) {
            mb.addHairTuft(
                t[0], t[1], t[2],
                t[3], t[4], t[5],
                t[6], t[7], t[8],
                baseWidth = t[9], baseThick = t[10], steps = 10
            )
        }
        // Soft sweeping cheek-framing front side strands (iconic Kira / Sara silhouette!)
        for (side in floatArrayOf(-1f, 1f)) {
            mb.addHairTuft(
                p0x = side * 0.24f, p0y = 0.36f, p0z = 0.30f,
                p1x = side * 0.42f, p1y = 0.04f, p1z = 0.36f,
                p2x = side * 0.34f, p2y = -0.30f, p2z = 0.30f,
                baseWidth = 0.062f,
                baseThick = 0.036f,
                steps = 8
            )
        }
        // Soft wispy side-parted forehead fringe
        mb.addHairTuft(
            p0x = -0.16f, p0y = 0.44f, p0z = 0.30f,
            p1x = 0.06f, p1y = 0.36f, p1z = 0.50f,
            p2x = 0.30f, p2y = 0.16f, p2z = 0.42f,
            baseWidth = 0.075f,
            baseThick = 0.036f
        )
        return mb.build()
    }

    /** Sleek Angled Cyber-Tactical Valkyrie Bob Cut framing the jawline! */
    fun createValkyrieBobHairMesh(): GpuMesh {
        val mb = MeshBuilder()
        mb.addSkullCap(14, 28, 0.0f, 0.58f) { _, _, _, _ ->
            floatArrayOf(0.478f, 0.525f, 0.515f, 0.025f)
        }
        // 12 Layered bob panels wrapping smoothly from left cheek around back to right cheek!
        for (i in 0 until 12) {
            val ang = -0.18f * PI.toFloat() + (i / 11f) * (1.36f * PI.toFloat())
            // ang = 0 -> +X side, PI/2 -> -Z back, PI -> -X side
            val cx = cos(ang)
            val cz = -sin(ang)
            val lenDrop = -0.34f - (if (abs(cx) > 0.55f) 0.08f else 0.0f) // longer angled front corners!
            mb.addHairTuft(
                p0x = cx * 0.43f, p0y = 0.34f, p0z = cz * 0.45f,
                p1x = cx * 0.54f, p1y = -0.02f, p1z = cz * 0.55f,
                p2x = cx * 0.42f, p2y = lenDrop, p2z = cz * 0.46f,
                baseWidth = 0.125f,
                baseThick = 0.058f,
                steps = 8
            )
        }
        // Asymmetric swooping Valkyrie front fringe
        mb.addHairTuft(
            p0x = 0.18f, p0y = 0.44f, p0z = 0.32f,
            p1x = -0.04f, p1y = 0.34f, p1z = 0.52f,
            p2x = -0.34f, p2y = 0.08f, p2z = 0.42f,
            baseWidth = 0.095f,
            baseThick = 0.044f
        )
        return mb.build()
    }

    /** Ghost / Recon Tactical Ribbed Knit Watch Cap Beanie! */
    fun createReconBeanieMesh(): GpuMesh {
        val mb = MeshBuilder()
        mb.addSkullCap(16, 28, 0.0f, 0.54f) { u, v, _, _ ->
            val rib = sin(u * PI * 2.0 * 18.0).toFloat() * 0.010f
            val cuff = if (v > 0.36f) 0.036f * sin(((v - 0.36f) / 0.18f) * PI).toFloat() else 0f
            val slouch = if (v < 0.25f) 0.055f * (1f - v / 0.25f) else 0f
            val rx = 0.488f + cuff + rib
            val ry = 0.545f + slouch
            val rz = 0.530f + cuff + rib + slouch * 0.4f
            floatArrayOf(rx, ry, rz, 0.035f)
        }
        return mb.build()
    }

    // ========================================================================
    // 3. 3D FACEWEAR (Aviator Shades, Ghost Skull Half-Mask, Cyber Visor)
    // ========================================================================

    /** Sleek Wraparound Tactical Aviator Sunglasses (Dual Curved Lenses + Bridge + Temple Arms). */
    fun createTacticalShadesMesh(): GpuMesh {
        val mb = MeshBuilder()
        // Left & Right slightly curved aviator lenses
        for (side in floatArrayOf(-1f, 1f)) {
            val base = mb.vertexCount
            val cols = 6; val rows = 4
            for (r in 0..rows) {
                val fv = r.toFloat() / rows // 0 top .. 1 bottom
                for (c in 0..cols) {
                    val fu = c.toFloat() / cols // 0 inner .. 1 outer
                    // Teardrop aviator contour
                    val xLocal = 0.048f + fu * 0.215f
                    val topY = 0.068f - fu * 0.016f
                    val botY = -0.072f + (fu - 0.45f).pow(2) * 0.06f
                    val y = topY + fv * (botY - topY)
                    val zCurve = 0.485f - xLocal * xLocal * 0.72f
                    val x = side * xLocal
                    mb.addVertex(x, y, zCurve, fu, fv)
                }
            }
            val stride = cols + 1
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val a = base + r * stride + c
                    val b = a + 1
                    val d = a + stride
                    val e = d + 1
                    if (side > 0f) mb.addQuad(a, d, e, b) else mb.addQuad(a, b, e, d)
                }
            }
            // Sleek temple arm sweeping back toward ear
            mb.addHairTuft(
                p0x = side * 0.26f, p0y = 0.048f, p0z = 0.42f,
                p1x = side * 0.44f, p1y = 0.048f, p1z = 0.20f,
                p2x = side * 0.45f, p2y = 0.020f, p2z = -0.06f,
                baseWidth = 0.022f, baseThick = 0.014f, steps = 4, sides = 4
            )
        }
        // Top double-bar nose bridge
        mb.addHairTuft(
            p0x = -0.06f, p0y = 0.056f, p0z = 0.488f,
            p1x = 0.0f, p1y = 0.062f, p1z = 0.502f,
            p2x = 0.06f, p2y = 0.056f, p2z = 0.488f,
            baseWidth = 0.014f, baseThick = 0.010f, steps = 3, sides = 4
        )
        return mb.build()
    }

    /** Contoured Lower-Face Ghost Skull Half-Mask wrapping smoothly over nose, cheeks & chin! */
    fun createSkullMaskMesh(): GpuMesh {
        val mb = MeshBuilder()
        val rows = 14
        val cols = 24
        for (r in 0..rows) {
            val fv = r.toFloat() / rows // 0 = upper nose bridge, 1 = chin / upper neck
            val vHead = 0.51f + fv * 0.42f
            val phi = vHead * PI.toFloat()
            val sp = sin(phi)
            val cp = cos(phi)
            for (c in 0..cols) {
                val fu = c.toFloat() / cols // 0 = left ear (-X), 0.5 = nose (+Z), 1 = right ear (+X)
                val ang = (fu - 0.5f) * (PI * 1.18f).toFloat()
                val st = cos(ang) // +1 at front nose
                val ct = sin(ang) // -1 left, +1 right

                val lowerT = ((vHead - 0.50f) / 0.50f).coerceIn(0f, 1f)
                val rx = 0.470f * (1f - lowerT * 0.18f)
                val ry = 0.518f
                val rz = 0.515f * (1f - lowerT * 0.08f)
                // Slight nose-bridge tenting so mask never clips through nose tip!
                val noseTent = exp(-((fu - 0.5f) / 0.12f).pow(2)) * exp(-((fv - 0.24f) / 0.24f).pow(2)) * 0.078f
                // Slight upper edge dip over cheekbones
                val upperDip = (1f - fv) * (1f - st) * 0.06f
                val x = ct * sp * rx
                val y = cp * ry - upperDip
                val z = st * sp * rz + noseTent
                mb.addVertex(x, y, z, fu, fv)
            }
        }
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, d, e, b)
            }
        }
        return mb.build()
    }

    /** Sleek Wraparound Curved Cyber-Tac Neon Visor Blade! */
    fun createCyberVisorMesh(): GpuMesh {
        val mb = MeshBuilder()
        val rows = 6
        val cols = 20
        for (r in 0..rows) {
            val fv = r.toFloat() / rows
            for (c in 0..cols) {
                val fu = c.toFloat() / cols
                val ang = (fu - 0.5f) * (PI * 0.96f).toFloat()
                val ct = sin(ang)
                val st = cos(ang)
                // Sleek sharp chevron taper along bottom edge
                val noseV = exp(-((fu - 0.5f) / 0.16f).pow(2)) * 0.025f
                val topY = 0.095f - abs(fu - 0.5f) * 0.04f
                val botY = -0.055f + noseV + abs(fu - 0.5f) * 0.05f
                val y = topY + fv * (botY - topY)
                val rScale = 0.505f + sin(fv * PI).toFloat() * 0.015f
                val x = ct * rScale * 0.96f
                val z = st * rScale * 1.03f
                mb.addVertex(x, y, z, fu, fv)
            }
        }
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, d, e, b)
            }
        }
        return mb.build()
    }

    // ========================================================================
    // 4. SLEEK ATHLETIC MALE & FEMALE TORSO, PELVIS, PLATE CARRIER & OUTFIT EXTRAS
    // ========================================================================

    /**
     * Realistic 8-Head Athletic Hero Torso (y = -0.5..+0.5, unit scale).
     * Eliminates the old bloated barrel-belly: crisp V-taper for male, sculpted hourglass waist & chest for female!
     */
    fun createHeroTorsoMesh(isFemale: Boolean, slices: Int = 32): GpuMesh {
        val mb = MeshBuilder()
        // Rings: [y, rx, rzFront, rzBack, pecBoost]
        val rings = if (!isFemale) arrayOf(
            floatArrayOf(-0.50f, 0.34f, 0.25f, 0.24f, 0.00f), // Waist hem
            floatArrayOf(-0.34f, 0.35f, 0.26f, 0.25f, 0.00f), // Lean obliques
            floatArrayOf(-0.14f, 0.39f, 0.28f, 0.27f, 0.01f), // Lower ribcage
            floatArrayOf( 0.08f, 0.46f, 0.32f, 0.30f, 0.045f),// Sculpted pectorals / lats
            floatArrayOf( 0.26f, 0.52f, 0.31f, 0.30f, 0.035f),// Broad athletic chest/delts
            floatArrayOf( 0.40f, 0.44f, 0.26f, 0.26f, 0.00f), // Collarbone / traps
            floatArrayOf( 0.50f, 0.22f, 0.20f, 0.20f, 0.00f)  // Neck base
        ) else arrayOf(
            floatArrayOf(-0.50f, 0.31f, 0.23f, 0.23f, 0.00f), // Slender lower waist
            floatArrayOf(-0.32f, 0.28f, 0.22f, 0.22f, 0.00f), // Hourglass waist cinch
            floatArrayOf(-0.12f, 0.33f, 0.25f, 0.24f, 0.02f), // Slim ribcage
            floatArrayOf( 0.09f, 0.39f, 0.31f, 0.26f, 0.075f),// Sculpted athletic bust
            floatArrayOf( 0.26f, 0.43f, 0.27f, 0.26f, 0.025f),// Refined shoulders
            floatArrayOf( 0.40f, 0.36f, 0.22f, 0.22f, 0.00f), // Delicate collarbone
            floatArrayOf( 0.50f, 0.19f, 0.18f, 0.18f, 0.00f)  // Slender neck base
        )
        for (ri in rings.indices) {
            val v = 1f - ri.toFloat() / (rings.size - 1)
            val y = rings[ri][0]
            val rx = rings[ri][1]
            val rzF = rings[ri][2]
            val rzB = rings[ri][3]
            val pec = rings[ri][4]
            for (c in 0..slices) {
                val u = c.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val ct = cos(theta)
                val st = sin(theta)
                var zRad = if (st >= 0f) rzF else rzB
                if (st > 0f && pec > 0f) {
                    // Twin sculpted chest mounds separated gently by sternum valley
                    val sternumDip = exp(-(ct / 0.26f).pow(2)) * 0.42f
                    val chestCurve = max(0f, st).pow(1.4f) * (1f - sternumDip)
                    zRad += pec * chestCurve
                }
                // Subtle dorsal spine groove on back
                if (st < -0.5f) {
                    zRad -= exp(-(ct / 0.22f).pow(2)) * 0.022f
                }
                val x = ct * rx
                val z = st * zRad
                mb.addVertex(x, y, z, u, v)
            }
        }
        val stride = slices + 1
        for (r in 0 until rings.size - 1) {
            for (c in 0 until slices) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, b, e, d)
            }
        }
        return mb.build()
    }

    /** Slim tailored anatomical pelvis / hip mesh (Male vs Female athletic silhouette). */
    fun createHeroPelvisMesh(isFemale: Boolean, slices: Int = 24): GpuMesh {
        val mb = MeshBuilder()
        val rings = if (!isFemale) arrayOf(
            floatArrayOf(-0.48f, 0.36f, 0.28f),
            floatArrayOf(-0.18f, 0.45f, 0.35f),
            floatArrayOf( 0.16f, 0.44f, 0.33f),
            floatArrayOf( 0.48f, 0.40f, 0.29f)
        ) else arrayOf(
            floatArrayOf(-0.48f, 0.38f, 0.30f),
            floatArrayOf(-0.15f, 0.49f, 0.37f), // Athletic feminine hip contour
            floatArrayOf( 0.18f, 0.44f, 0.33f),
            floatArrayOf( 0.48f, 0.35f, 0.26f)  // Tapered waist join
        )
        for (ri in rings.indices) {
            val v = 1f - ri.toFloat() / (rings.size - 1)
            val y = rings[ri][0]
            val rx = rings[ri][1]
            val rz = rings[ri][2]
            for (c in 0..slices) {
                val u = c.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val ct = cos(theta)
                val st = sin(theta)
                val gluteBoost = if (st < 0f && ri in 1..2) (-st) * (if (isFemale) 0.065f else 0.032f) else 0f
                mb.addVertex(ct * rx, y, st * (rz + gluteBoost), u, v)
            }
        }
        val stride = slices + 1
        for (r in 0 until rings.size - 1) {
            for (c in 0 until slices) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, b, e, d)
            }
        }
        return mb.build()
    }

    /** Sleek Low-Profile Crye JPC Plate Carrier hugging the hero torso cleanly without barrel bulk! */
    fun createSleekPlateCarrierMesh(isFemale: Boolean, slices: Int = 28): GpuMesh {
        val mb = MeshBuilder()
        val wScale = if (isFemale) 0.88f else 1.0f
        val rings = arrayOf(
            floatArrayOf(-0.46f, 0.42f * wScale, 0.34f),
            floatArrayOf(-0.16f, 0.45f * wScale, 0.36f),
            floatArrayOf( 0.16f, 0.47f * wScale, 0.37f),
            floatArrayOf( 0.44f, 0.40f * wScale, 0.32f)
        )
        for (ri in rings.indices) {
            val v = 1f - ri.toFloat() / (rings.size - 1)
            val y = rings[ri][0]
            val rx = rings[ri][1]
            val rz = rings[ri][2]
            for (c in 0..slices) {
                val u = c.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val ct = cos(theta)
                val st = sin(theta)
                // Slight ballistic SAPI plate flatness on front & back
                val plateFlat = if (abs(st) > 0.65f) 0.96f else 1.0f
                mb.addVertex(ct * rx, y, st * rz * plateFlat, u, v)
            }
        }
        val stride = slices + 1
        for (r in 0 until rings.size - 1) {
            for (c in 0 until slices) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, b, e, d)
            }
        }
        return mb.build()
    }

    /** Popped Free Fire / Cyber-Techwear High Open-Front Storm Collar flaring around back of neck! */
    fun createHighStormCollarMesh(): GpuMesh {
        val mb = MeshBuilder()
        val rows = 6
        val cols = 22
        for (r in 0..rows) {
            val fv = r.toFloat() / rows // 0 bottom .. 1 flared top rim
            val y = -0.5f + fv * 1.0f
            val flare = 1f + fv * 0.30f
            for (c in 0..cols) {
                val fu = c.toFloat() / cols
                // Open in front (+Z): spans from front-left around back (-Z) to front-right
                val ang = (0.36f + fu * 1.28f) * PI.toFloat() // 65deg .. 295deg (0 is +X, 90 is +Z? Wait: let's center around -Z)
                // Actually let's use theta where +Z = 0, -Z = PI:
                val th = 0.24f * PI.toFloat() + fu * (1.52f * PI.toFloat())
                val x = sin(th) * 0.50f * flare
                val z = cos(th) * 0.50f * flare
                val backBoost = max(0f, -cos(th)) * fv * 0.24f
                mb.addVertex(x, y + backBoost, z, fu, fv)
            }
        }
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                // Double-sided so inside & outside of popped collar both shade solidly!
                mb.addQuad(a, d, e, b)
                mb.addQuad(a, b, e, d)
            }
        }
        return mb.build()
    }

    /** Dynamic Split-Front Techwear / Ronin Trench Coat Skirt Tails draping from waist to mid-thigh! */
    fun createTrenchCoatSkirtMesh(): GpuMesh {
        val mb = MeshBuilder()
        val rows = 8
        val cols = 26
        for (r in 0..rows) {
            val fv = r.toFloat() / rows // 0 = waist top, 1 = flared coat hem
            val y = -fv
            val flare = 1f + fv * 0.42f
            for (c in 0..cols) {
                val fu = c.toFloat() / cols
                // Open front vent (+Z): wraps from +34deg around back (180deg) to 326deg
                val th = 0.19f * PI.toFloat() + fu * (1.62f * PI.toFloat())
                val flutter = sin(fu * PI * 4.0).toFloat() * 0.032f * fv
                val x = sin(th) * (0.48f * flare + flutter)
                val z = cos(th) * (0.40f * flare + flutter)
                // Dramatic slight tail drop at center back
                val tailDrop = max(0f, -cos(th)) * 0.14f * fv
                mb.addVertex(x, y - tailDrop, z, fu, fv)
            }
        }
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val a = r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, d, e, b)
                mb.addQuad(a, b, e, d)
            }
        }
        return mb.build()
    }

    /** Double-Sided Solid Curved Armor Pad (Kneepads, Shoulder Pauldrons, Pockets — zero backface holes!). */
    fun createSolidArmorPadMesh(rows: Int = 6, cols: Int = 10): GpuMesh {
        val mb = MeshBuilder()
        val frontBase = mb.vertexCount
        for (r in 0..rows) {
            val fv = r.toFloat() / rows
            val y = (0.5f - fv)
            for (c in 0..cols) {
                val fu = c.toFloat() / cols
                val ang = (fu - 0.5f) * 1.45f
                val dome = sin(fv * PI).toFloat() * 0.16f
                val x = sin(ang) * 0.54f
                val z = (cos(ang) - 0.72f) * 0.85f + dome
                mb.addVertex(x, y, z, fu, fv)
            }
        }
        val stride = cols + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val a = frontBase + r * stride + c
                val b = a + 1
                val d = a + stride
                val e = d + 1
                mb.addQuad(a, d, e, b)
                // Back face so pad is solid from every camera angle
                mb.addQuad(a, b, e, d)
            }
        }
        return mb.build()
    }
}
