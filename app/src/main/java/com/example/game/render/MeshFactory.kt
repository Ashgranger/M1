package com.example.game.render

import android.opengl.GLES30
import com.example.game.config.WorldConfig
import com.example.game.world.RoadNetwork
import com.example.game.world.TerrainGenerator
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// SECTION: MESH FACTORY — Sculpted Anatomical PUBG Character, Gear & City Meshes
// ============================================================================

data class GpuMesh(
    val vao: Int,
    val vbo: Int,
    val ibo: Int,
    val indexCount: Int
)

object MeshFactory {

    // Interleaved layout: pos(3) + normal(3) + color(3) + uv(2) = 11 floats = 44 bytes
    // Attribute 6 = aUv (avoids colliding with INSTANCED_VERT attributes 3, 4, 5)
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

    /** Computes smooth area-weighted vertex normals directly from sculpted triangle geometry. */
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
            val b = i * 11
            val nx = verts[b + 3]; val ny = verts[b + 4]; val nz = verts[b + 5]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-5f) {
                verts[b + 3] = nx / len; verts[b + 4] = ny / len; verts[b + 5] = nz / len
            } else {
                verts[b + 4] = 1f
            }
        }
    }

    /** Fullscreen quad for seamless Lobby Backdrop image rendering inside OpenGL. */
    fun createFullscreenQuadMesh(): GpuMesh {
        val verts = floatArrayOf(
            -1f, -1f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f, 1f,
             1f, -1f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f,
             1f,  1f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 0f,
            -1f,  1f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f, 0f
        )
        val idx = intArrayOf(0, 1, 2, 0, 2, 3)
        return uploadInterleaved(verts, idx)
    }

    fun createTerrainMesh(terrain: TerrainGenerator, gridRes: Int = 112): GpuMesh {
        val vertsPerSide = gridRes + 1
        val verts = FloatArray(vertsPerSide * vertsPerSide * 11)
        val normal = FloatArray(3)
        val color = FloatArray(3)
        val step = WorldConfig.WORLD_SIZE / gridRes

        var vi = 0
        for (gz in 0..gridRes) {
            val z = -WorldConfig.HALF_WORLD + gz * step
            for (gx in 0..gridRes) {
                val x = -WorldConfig.HALF_WORLD + gx * step
                val y = terrain.getHeight(x, z)
                terrain.getNormal(x, z, normal)
                terrain.getColor(x, z, y, normal[1], color)
                verts[vi++] = x; verts[vi++] = y; verts[vi++] = z
                verts[vi++] = normal[0]; verts[vi++] = normal[1]; verts[vi++] = normal[2]
                verts[vi++] = color[0]; verts[vi++] = color[1]; verts[vi++] = color[2]
                verts[vi++] = gx.toFloat() / gridRes; verts[vi++] = gz.toFloat() / gridRes
            }
        }

        val indices = IntArray(gridRes * gridRes * 6)
        var ii = 0
        for (gz in 0 until gridRes) {
            for (gx in 0 until gridRes) {
                val tl = gz * vertsPerSide + gx
                val tr = tl + 1
                val bl = tl + vertsPerSide
                val br = bl + 1
                indices[ii++] = tl; indices[ii++] = bl; indices[ii++] = tr
                indices[ii++] = tr; indices[ii++] = bl; indices[ii++] = br
            }
        }
        return uploadInterleaved(verts, indices)
    }

    /** Builds a single GPU mesh for all paved asphalt roads & yellow dashed lane markings. */
    fun createRoadNetworkMesh(terrain: TerrainGenerator, roadNetwork: RoadNetwork): GpuMesh {
        val verts = ArrayList<Float>(14000)
        val idx = ArrayList<Int>(4000)

        fun addQuad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            r: Float, g: Float, b: Float
        ) {
            val base = verts.size / 11
            verts.addAll(listOf(x0, y0, z0, 0f, 1f, 0f, r, g, b, 0f, 0f))
            verts.addAll(listOf(x1, y1, z1, 0f, 1f, 0f, r, g, b, 1f, 0f))
            verts.addAll(listOf(x2, y2, z2, 0f, 1f, 0f, r, g, b, 1f, 1f))
            verts.addAll(listOf(x3, y3, z3, 0f, 1f, 0f, r, g, b, 0f, 1f))
            idx.add(base); idx.add(base + 2); idx.add(base + 1)
            idx.add(base); idx.add(base + 3); idx.add(base + 2)
        }

        for (seg in roadNetwork.segments) {
            val dx = seg.x2 - seg.x1
            val dz = seg.z2 - seg.z1
            val len = hypot(dx, dz).coerceAtLeast(1f)
            val ux = dx / len
            val uz = dz / len
            val rx = -uz
            val rz = ux
            val halfW = seg.width * 0.5f
            val slices = (len / 14f).toInt().coerceIn(2, 40)

            val ar = if (seg.isDirt) 0.45f else 0.17f
            val ag = if (seg.isDirt) 0.37f else 0.18f
            val ab = if (seg.isDirt) 0.26f else 0.20f

            for (s in 0 until slices) {
                val t0 = s.toFloat() / slices
                val t1 = (s + 1).toFloat() / slices
                val ax = seg.x1 + dx * t0
                val az = seg.z1 + dz * t0
                val bx = seg.x1 + dx * t1
                val bz = seg.z1 + dz * t1

                val hA = max(terrain.getHeight(ax, az), 4.15f) + 0.14f
                val hB = max(terrain.getHeight(bx, bz), 4.15f) + 0.14f

                addQuad(
                    ax - rx * halfW, hA, az - rz * halfW,
                    ax + rx * halfW, hA, az + rz * halfW,
                    bx + rx * halfW, hB, bz + rz * halfW,
                    bx - rx * halfW, hB, bz - rz * halfW,
                    ar, ag, ab
                )

                // Grounded gravel/curb shoulder skirts so roads never appear to float above hills
                val skirtW = 1.45f
                val skirtDrop = 0.55f
                val sr = if (seg.isDirt) 0.36f else 0.28f
                val sg = if (seg.isDirt) 0.30f else 0.28f
                val sb = if (seg.isDirt) 0.22f else 0.27f
                addQuad(
                    ax - rx * (halfW + skirtW), hA - skirtDrop, az - rz * (halfW + skirtW),
                    ax - rx * halfW, hA, az - rz * halfW,
                    bx - rx * halfW, hB, bz - rz * halfW,
                    bx - rx * (halfW + skirtW), hB - skirtDrop, bz - rz * (halfW + skirtW),
                    sr, sg, sb
                )
                addQuad(
                    ax + rx * halfW, hA, az + rz * halfW,
                    ax + rx * (halfW + skirtW), hA - skirtDrop, az + rz * (halfW + skirtW),
                    bx + rx * (halfW + skirtW), hB - skirtDrop, bz + rz * (halfW + skirtW),
                    bx + rx * halfW, hB, bz + rz * halfW,
                    sr, sg, sb
                )

                // Outer crisp white highway edge lines on paved roads
                if (!seg.isDirt) {
                    val edgeOff = (halfW - 0.55f).coerceAtLeast(1.2f)
                    val ew = 0.16f
                    for (side in floatArrayOf(-1f, 1f)) {
                        val off = edgeOff * side
                        addQuad(
                            ax + rx * (off - ew), hA + 0.03f, az + rz * (off - ew),
                            ax + rx * (off + ew), hA + 0.03f, az + rz * (off + ew),
                            bx + rx * (off + ew), hB + 0.03f, bz + rz * (off + ew),
                            bx + rx * (off - ew), hB + 0.03f, bz + rz * (off - ew),
                            0.78f, 0.78f, 0.75f
                        )
                    }
                    // Yellow dashed center lane divider
                    if (s % 2 == 0) {
                        val lw = 0.21f
                        addQuad(
                            ax - rx * lw, hA + 0.035f, az - rz * lw,
                            ax + rx * lw, hA + 0.035f, az + rz * lw,
                            bx + rx * lw, hB + 0.035f, bz + rz * lw,
                            bx - rx * lw, hB + 0.035f, bz - rz * lw,
                            0.84f, 0.68f, 0.18f
                        )
                    }
                }
            }
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    fun createUnitCube(): GpuMesh {
        val verts = ArrayList<Float>(24 * 11)
        val idx = ArrayList<Int>(36)
        fun addFace(nx: Float, ny: Float, nz: Float, p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray) {
            val base = verts.size / 11
            val uvs = arrayOf(floatArrayOf(0f, 1f), floatArrayOf(1f, 1f), floatArrayOf(1f, 0f), floatArrayOf(0f, 0f))
            val pts = listOf(p0, p1, p2, p3)
            for (k in 0..3) {
                val p = pts[k]
                verts.add(p[0]); verts.add(p[1]); verts.add(p[2])
                verts.add(nx); verts.add(ny); verts.add(nz)
                verts.add(1f); verts.add(1f); verts.add(1f)
                verts.add(uvs[k][0]); verts.add(uvs[k][1])
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }
        val h = 0.5f
        addFace(0f, 0f, 1f, floatArrayOf(-h, -h, h), floatArrayOf(h, -h, h), floatArrayOf(h, h, h), floatArrayOf(-h, h, h))
        addFace(0f, 0f, -1f, floatArrayOf(h, -h, -h), floatArrayOf(-h, -h, -h), floatArrayOf(-h, h, -h), floatArrayOf(h, h, -h))
        addFace(1f, 0f, 0f, floatArrayOf(h, -h, h), floatArrayOf(h, -h, -h), floatArrayOf(h, h, -h), floatArrayOf(h, h, h))
        addFace(-1f, 0f, 0f, floatArrayOf(-h, -h, -h), floatArrayOf(-h, -h, h), floatArrayOf(-h, h, h), floatArrayOf(-h, h, -h))
        addFace(0f, 1f, 0f, floatArrayOf(-h, h, h), floatArrayOf(h, h, h), floatArrayOf(h, h, -h), floatArrayOf(-h, h, -h))
        addFace(0f, -1f, 0f, floatArrayOf(-h, -h, -h), floatArrayOf(h, -h, -h), floatArrayOf(h, -h, h), floatArrayOf(-h, -h, h))
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    /** Beveled tactical plate box with outward CCW winding and clean UVs. */
    fun createBeveledBoxMesh(stacks: Int = 10, slices: Int = 18): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        fun sgnPow(v: Float, p: Float): Float {
            val a = abs(v).coerceAtLeast(1e-5f)
            val r = Math.pow(a.toDouble(), p.toDouble()).toFloat()
            return if (v < 0f) -r else r
        }
        val exp = 0.26f
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks
            val phi = (0.5f - v) * PI.toFloat() // +PI/2 (top) -> -PI/2 (bottom)
            val cp = cos(phi); val sp = sin(phi)
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat() // u=0.5 -> +Z front
                val stSin = sin(theta); val ct = cos(theta)
                val x = 0.5f * sgnPow(cp, exp) * sgnPow(stSin, exp)
                val y = 0.5f * sgnPow(sp, exp)
                val z = 0.5f * sgnPow(cp, exp) * sgnPow(ct, exp)
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED HIGH-RES REALISTIC HUMAN HEAD MESH (32x40: brow arch, deep eye orbits, nose bridge & wings,
     * philtrum, upper/lower lips, sculpted cheekbones, angular masculine jaw, chin & occipital curve).
     * UV: u = 0.50 is exact front nose (+Z), v = 0.0 is crown, v = 0.485 is eyes, v = 1.0 is neck base.
     */
    fun createHumanHeadMesh(stacks: Int = 32, slices: Int = 40): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        fun gauss(x: Float, mu: Float, sig: Float): Float {
            val d = (x - mu) / sig
            return exp((-0.5f * d * d).toDouble()).toFloat()
        }
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks // 0 (crown) .. 1 (chin/neck base)
            val phi = v * PI.toFloat()
            val yBase = cos(phi) * 0.50f
            val rBase = sin(phi) * 0.50f
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat() // 0 = front (+Z)
                val stSin = sin(theta)
                val ct = cos(theta)

                // Realistic cranial proportions (narrowed temples, occipital rear dome, strong lower jaw)
                var rx = 0.83f
                var rz = 0.96f
                // Subtle temple concavity (v ~ 0.36..0.48, theta ~ ±1.1)
                rx -= 0.045f * gauss(v, 0.42f, 0.08f) * gauss(abs(theta), 1.05f, 0.32f)
                // Taper lower face into defined masculine jaw & chin
                if (v > 0.52f) {
                    val jawT = ((v - 0.52f) / 0.48f).coerceIn(0f, 1f)
                    rx *= (1f - 0.28f * jawT)
                    // Mandible jaw angle near theta = ±1.05 rad
                    rx += 0.075f * gauss(v, 0.72f, 0.085f) * gauss(abs(theta), 1.02f, 0.36f)
                }
                // Occipital rear cranium fullness & nape taper
                if (ct < 0f) {
                    rz += 0.095f * gauss(v, 0.40f, 0.21f) * (-ct)
                    if (v > 0.72f) rz -= 0.14f * ((v - 0.72f) / 0.28f) * (-ct)
                }

                var x = stSin * rBase * rx
                var y = yBase
                var z = ct * rBase * rz

                // Front facial sculptural relief
                val frontMask = max(0f, ct)
                if (frontMask > 0.04f) {
                    // Sculpted Brow Ridge & Glabella (v ~ 0.405)
                    val browArch = gauss(v, 0.405f, 0.042f) * gauss(theta, 0f, 0.56f)
                    z += 0.048f * browArch
                    // Deep Recessed Eye Orbits (left & right of nose bridge at v ~ 0.485)
                    val eyeIndent = (gauss(theta, -0.33f, 0.145f) + gauss(theta, 0.33f, 0.145f)) * gauss(v, 0.485f, 0.048f)
                    z -= 0.056f * eyeIndent
                    // Slight Eyeball Convexity inside socket center
                    val eyeBall = (gauss(theta, -0.33f, 0.075f) + gauss(theta, 0.33f, 0.075f)) * gauss(v, 0.488f, 0.025f)
                    z += 0.022f * eyeBall
                    // Defined Nose Bridge, Nose Tip & Nostril Wings (alae)
                    val noseBridge = gauss(theta, 0f, 0.085f) * gauss(v, 0.515f, 0.064f)
                    val noseTip = gauss(theta, 0f, 0.078f) * gauss(v, 0.574f, 0.028f)
                    val noseWings = (gauss(theta, -0.105f, 0.045f) + gauss(theta, 0.105f, 0.045f)) * gauss(v, 0.578f, 0.022f)
                    z += 0.078f * noseBridge + 0.058f * noseTip + 0.024f * noseWings
                    y -= 0.012f * noseTip
                    // High Defined Zygomatic Cheekbones (v ~ 0.56, theta ~ ±0.56)
                    val cheeks = (gauss(theta, -0.56f, 0.20f) + gauss(theta, 0.56f, 0.20f)) * gauss(v, 0.565f, 0.068f)
                    z += 0.038f * cheeks
                    x += (if (theta >= 0f) 1f else -1f) * 0.022f * cheeks
                    // Subtle Hollow Beneath Cheekbones (sculpted athletic face)
                    val cheekHollow = (gauss(theta, -0.56f, 0.18f) + gauss(theta, 0.56f, 0.18f)) * gauss(v, 0.68f, 0.065f)
                    z -= 0.018f * cheekHollow
                    // Upper & Lower Lip Protrusion + Subtle Mouth Seam Indentation
                    val upperLip = gauss(theta, 0f, 0.19f) * gauss(v, 0.650f, 0.020f)
                    val lowerLip = gauss(theta, 0f, 0.17f) * gauss(v, 0.682f, 0.022f)
                    val mouthSeam = gauss(theta, 0f, 0.19f) * gauss(v, 0.666f, 0.009f)
                    z += 0.034f * upperLip + 0.030f * lowerLip - 0.016f * mouthSeam
                    // Strong Masculine Chin + Mentolabial Crease
                    val chinCrease = gauss(theta, 0f, 0.18f) * gauss(v, 0.720f, 0.022f)
                    val chin = gauss(theta, 0f, 0.25f) * gauss(v, 0.785f, 0.062f)
                    z += 0.062f * chin - 0.014f * chinCrease
                    y -= 0.028f * chin
                }
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /** Sculpted Tactical Swept-Back Hair Cap (hugs skull with layered masculine undercut quiff!). */
    fun createTacticalHairMesh(stacks: Int = 12, slices: Int = 24): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val t = st.toFloat() / stacks // 0 (crown) .. 1 (hairline rim)
            val phi = t * (PI.toFloat() * 0.54f)
            val yBase = cos(phi) * 0.50f
            val rBase = sin(phi) * 0.50f
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val stSin = sin(theta); val ct = cos(theta)
                // Raised swept front quiff + textured hair ridges
                val quiff = if (ct > 0f) ct * (1f - t * 0.6f) * 0.095f else 0f
                val ridge = sin(theta * 9f + t * 2f) * 0.012f * sin(phi)
                val rx = 0.90f
                val rz = 1.02f
                val x = stSin * (rBase * rx + ridge)
                // Back hairline dips lower than forehead hairline
                val hairlineDrop = if (ct < 0f) (-ct) * t * 0.14f else -ct * t * 0.05f
                val y = yBase + quiff - hairlineDrop
                val z = ct * (rBase * rz + ridge) + quiff * 0.35f
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, t))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED HIGH-RES ATHLETIC HUMAN TORSO (32 slices, 11 anatomical rings:
     * clavicles, sloping trapezius, sculpted pectorals, broad lats V-taper, dorsal spine groove & jacket waist folds).
     * UV: u = 0.50 is exact front center jacket placket (+Z), v = 0 is collar, v = 1 is tucked waist.
     */
    fun createHumanTorsoMesh(slices: Int = 32): GpuMesh {
        // Profile rows: (y, halfWidthX, halfDepthZ, frontChestBulge, backSpineDepth, vCoord)
        val profile = arrayOf(
            floatArrayOf(0.55f, 0.165f, 0.150f, 0.000f,  0.000f, 0.00f), // Base of neck ring
            floatArrayOf(0.49f, 0.280f, 0.185f, 0.008f, -0.012f, 0.07f), // Trapezius upper slope
            floatArrayOf(0.41f, 0.440f, 0.235f, 0.025f, -0.024f, 0.16f), // Clavicle / shoulder line
            floatArrayOf(0.31f, 0.515f, 0.275f, 0.055f, -0.032f, 0.27f), // Broad deltoid-chest peak
            floatArrayOf(0.17f, 0.490f, 0.295f, 0.072f, -0.035f, 0.41f), // Lower pectoral & latissimus
            floatArrayOf(0.03f, 0.445f, 0.268f, 0.038f, -0.022f, 0.55f), // Upper ribcage taper
            floatArrayOf(-0.12f, 0.405f, 0.248f, 0.016f, -0.010f, 0.70f), // Mid-abdomen athletic taper
            floatArrayOf(-0.27f, 0.378f, 0.238f, 0.005f,  0.006f, 0.83f), // Athletic waist
            floatArrayOf(-0.40f, 0.402f, 0.255f, 0.012f,  0.008f, 0.92f), // Iliac crest / belt line
            floatArrayOf(-0.49f, 0.415f, 0.258f, 0.008f,  0.004f, 0.97f), // Jacket hem flare
            floatArrayOf(-0.54f, 0.335f, 0.205f, 0.000f,  0.000f, 1.00f)  // Closed lower tuck
        )
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (p in profile) {
            val y = p[0]; val rx = p[1]; val rz = p[2]; val chest = p[3]; val back = p[4]; val v = p[5]
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat() // 0 = +Z front
                val stSin = sin(theta); val ct = cos(theta)
                // Twin sculpted pectoral contour & sternum valley
                val pecPair = if (ct > 0.15f) {
                    val sideLobe = sin(abs(theta) * 2.2f).coerceIn(0f, 1f)
                    chest * (0.68f + 0.36f * sideLobe) * ct
                } else 0f
                // Subtle dorsal spine furrow + shoulder blade (scapula) contour on upper back
                val backSculpt = if (ct < -0.1f) {
                    val backFactor = -ct
                    val scapula = sin(abs(PI.toFloat() - abs(theta)) * 2.6f).coerceIn(0f, 1f)
                    back * backFactor * (0.55f + 0.55f * scapula)
                } else 0f
                // Subtle organic combat-jacket cloth creases near waist & flanks
                val clothFold = if (v > 0.50f && v < 0.96f) {
                    sin(theta * 7f + v * 9f) * 0.009f + cos(theta * 11f - v * 6f) * 0.004f
                } else 0f
                // Slight natural lumbar S-curve along spine
                val spineS = sin((v - 0.35f) * PI.toFloat()) * 0.020f
                val x = stSin * (rx + clothFold)
                val z = ct * (rz + clothFold) + pecPair + backSculpt + spineS
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (r in 0 until profile.size - 1) {
            for (sl in 0 until slices) {
                val a = r * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED ANATOMICAL PELVIS & GLUTES MESH (eliminates boxy Minecraft hips!).
     * Smoothly bridges waist belt down into athletic glutes and thigh hip sockets.
     */
    fun createAnatomicalPelvisMesh(slices: Int = 24): GpuMesh {
        val profile = arrayOf(
            // y, halfX, halfZ, gluteBackBulge, frontSlope, v
            floatArrayOf( 0.50f, 0.44f, 0.35f, 0.00f,  0.00f, 0.00f),
            floatArrayOf( 0.32f, 0.49f, 0.40f, 0.03f,  0.01f, 0.22f),
            floatArrayOf( 0.05f, 0.52f, 0.43f, 0.08f,  0.02f, 0.48f),
            floatArrayOf(-0.22f, 0.50f, 0.41f, 0.11f, -0.01f, 0.72f),
            floatArrayOf(-0.42f, 0.42f, 0.34f, 0.05f, -0.02f, 0.90f),
            floatArrayOf(-0.52f, 0.20f, 0.18f, 0.00f,  0.00f, 1.00f)
        )
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (p in profile) {
            val y = p[0]; val rx = p[1]; val rz = p[2]; val glute = p[3]; val front = p[4]; val v = p[5]
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val sx = sin(theta); val cz = cos(theta)
                val backLobe = if (cz < 0f) {
                    val twin = 0.65f + 0.35f * sin(abs(PI.toFloat() - abs(theta)) * 2.5f).coerceIn(0f, 1f)
                    -glute * (-cz) * twin
                } else front * cz
                val fold = sin(theta * 6f + v * 5f) * 0.008f
                val x = sx * (rx + fold)
                val z = cz * (rz + fold) + backLobe
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (r in 0 until profile.size - 1) {
            for (sl in 0 until slices) {
                val a = r * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * ERGONOMIC CONTOURED BALLISTIC PLATE CARRIER VEST MESH (Crye JPC / AVS silhouette!).
     * Hugs the curved athletic chest, ribs, and upper back with chamfered SAPI plate bevels & tapered waist — ZERO blocky bricks!
     */
    fun createContouredPlateCarrierMesh(slices: Int = 28): GpuMesh {
        val profile = arrayOf(
            // y, halfX, halfZ, sapiPlateRelief, v
            floatArrayOf( 0.52f, 0.34f, 0.28f, 0.00f, 0.00f), // Collar / upper chest chamfer
            floatArrayOf( 0.42f, 0.43f, 0.35f, 0.05f, 0.12f), // Upper SAPI bevel
            floatArrayOf( 0.22f, 0.48f, 0.39f, 0.08f, 0.34f), // Full armored chest & back plate
            floatArrayOf(-0.04f, 0.47f, 0.38f, 0.07f, 0.58f), // Mid MOLLE carrier section
            floatArrayOf(-0.30f, 0.45f, 0.36f, 0.05f, 0.80f), // Lower cummerbund & mag rig
            floatArrayOf(-0.46f, 0.42f, 0.33f, 0.02f, 0.94f), // Tapered lower edge
            floatArrayOf(-0.52f, 0.34f, 0.26f, 0.00f, 1.00f)  // Closed underside lip
        )
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (p in profile) {
            val y = p[0]; val rx = p[1]; val rz = p[2]; val sapi = p[3]; val v = p[4]
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val sx = sin(theta); val cz = cos(theta)
                // Raised chamfered front & back ceramic SAPI armor plates (smoothly blended into curved cummerbund sides)
                val absCos = abs(cz)
                val plateMask = ((absCos - 0.48f) / 0.32f).coerceIn(0f, 1f)
                val plateSmooth = plateMask * plateMask * (3f - 2f * plateMask)
                // Slight horizontal MOLLE webbing micro-ridge relief
                val molleRidge = if (v in 0.22f..0.84f) sin(v * 34f) * 0.006f * plateSmooth else 0f
                val x = sx * rx
                val z = cz * (rz + sapi * plateSmooth + molleRidge)
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (r in 0 until profile.size - 1) {
            for (sl in 0 until slices) {
                val a = r * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED ORGANIC MILITARY ASSAULT RUCKSACK (replaces boxy Minecraft cube on player's back!).
     * Curved contoured backpad, domed top storm-flap hood, organically stuffed canvas body & side compression contours.
     */
    fun createSculptedBackpackMesh(stacks: Int = 14, slices: Int = 24): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks // 0 = top dome .. 1 = bottom pack base
            val phi = v * PI.toFloat()
            val y = cos(phi) * 0.50f
            val rSin = sin(phi)
            // Organic rucksack profile: domed top hood, fuller lower cargo compartment, slightly narrower waist
            val widthProf = 0.48f * (0.86f + 0.18f * sin(v * PI.toFloat()) + 0.08f * (v - 0.3f))
            val depthProf = 0.48f * (0.82f + 0.26f * sin(v * PI.toFloat() * 0.92f))
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val sx = sin(theta); val cz = cos(theta)
                // Flatter ergonomic mesh pad against soldier's back (+Z side) and fuller bulging gear face (-Z side)
                val backFlatten = if (cz > 0f) 0.56f else 1.18f
                // Subtle horizontal compression cinch indentation at mid-pack & storm-flap seam near top
                val strapCinch = -0.032f * exp(-((v - 0.30f) * 14f) * ((v - 0.30f) * 14f)) -
                    0.024f * exp(-((v - 0.66f) * 16f) * ((v - 0.66f) * 16f))
                // Soft vertical side-pouch swell on left & right flanks
                val sideLobe = if (v in 0.35f..0.82f) (sx * sx) * 0.045f else 0f
                val x = sx * rSin * (widthProf + sideLobe + strapCinch)
                val z = cz * rSin * (depthProf * backFlatten + strapCinch)
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED ANATOMICAL COMBAT BOOT MESH (contoured ankle collar, sloped laced vamp, rounded toe box, heel & lug sole).
     * Normalized coordinates: y in [0..1] (0 = flat outsole bottom, 1 = top of boot shaft), +Z = toe forward.
     */
    fun createAnatomicalBootMesh(slices: Int = 20): GpuMesh {
        // Vertical rings from flat rubber sole (y=0) up to padded ankle cuff (y=1)
        // (y, zCenter, halfWidthX, halfLengthZ, toeRoundness)
        val profile = arrayOf(
            floatArrayOf(0.00f,  0.04f, 0.44f, 0.96f, 0.00f), // Sole bottom flat contact
            floatArrayOf(0.11f,  0.04f, 0.47f, 1.00f, 0.02f), // Heavy lugged outsole edge
            floatArrayOf(0.22f,  0.05f, 0.43f, 0.94f, 0.04f), // Welt / lower leather vamp
            floatArrayOf(0.38f,  0.01f, 0.40f, 0.80f, 0.05f), // Rounded toe-box crown & heel counter
            floatArrayOf(0.54f, -0.14f, 0.37f, 0.56f, 0.03f), // Sloped instep / laced tongue
            floatArrayOf(0.72f, -0.22f, 0.35f, 0.44f, 0.01f), // Contoured ankle collar
            floatArrayOf(0.92f, -0.23f, 0.38f, 0.46f, 0.00f), // Padded upper boot cuff
            floatArrayOf(1.00f, -0.23f, 0.24f, 0.30f, 0.00f)  // Closed top rim
        )
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (pi in profile.indices) {
            val p = profile[pi]
            val y = p[0]; val zc = p[1]; val rx = p[2]; val rz = p[3]
            val v = 1f - pi.toFloat() / (profile.size - 1)
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val sx = sin(theta); val cz = cos(theta)
                // Tapered realistic forefoot (slightly narrower at toe tip, slight arch pinch mid-foot)
                val toeTaper = if (cz > 0.25f) (1f - 0.14f * cz) else 1f
                val soleRidge = if (pi == 1) sin(theta * 14f) * 0.018f else 0f
                val x = sx * (rx * toeTaper + soleRidge)
                val z = zc + cz * (rz + soleRidge)
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (r in 0 until profile.size - 1) {
            for (sl in 0 until slices) {
                val a = r * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(b); idx.add(c)
                idx.add(b); idx.add(d); idx.add(c)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED ANATOMICAL GLOVED HAND MESH (tapered palm, curled gripping fingers, knuckle ridge & opposing thumb).
     */
    fun createSculptedHandMesh(stacks: Int = 10, slices: Int = 16): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks
            val phi = v * PI.toFloat()
            val y = cos(phi) * 0.50f
            val rSin = sin(phi)
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val sx = sin(theta); val cz = cos(theta)
                // Tapered wrist->palm->curled fingers silhouette + carbon knuckle guard bump + thumb bulge
                val knuckle = if (cz > 0.2f && v in 0.35f..0.65f) 0.08f * cz else 0f
                val thumbLobe = if (sx > 0.3f && v in 0.42f..0.78f) 0.14f * sx else 0f
                val fingerCurl = if (v > 0.62f) -0.10f * (v - 0.62f) else 0f
                val x = sx * rSin * 0.44f + thumbLobe * 0.32f
                val z = cz * rSin * (0.34f + knuckle) + fingerCurl
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * CURVED ERGONOMIC BALLISTIC ARMOR SHELL (for hardshell kneepads & curved deltoid shoulder pauldrons!).
     * Wraps organically around joints instead of protruding as flat cubes.
     */
    fun createCurvedArmorPadMesh(stacks: Int = 8, slices: Int = 14): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks
            val y = 0.50f - v
            val taperX = 0.72f + 0.28f * sin(v * PI.toFloat())
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * PI.toFloat() * 1.10f // curved wraparound arc
                val arch = cos(theta)
                val x = sin(theta) * 0.52f * taperX
                val z = (arch - 0.35f) * 0.48f + 0.10f * sin(v * PI.toFloat())
                verts.addAll(listOf(x, y, z, 0f, 0f, 1f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED ANATOMICAL MUSCULAR LIMB MESH (Pivot at TOP joint y=0, extends DOWN to y=-1.0!).
     * Supports asymmetric anterior/posterior anatomical muscle bulges (quadriceps, gastrocnemius calf, bicep/forearm)
     * plus realistic cloth sleeve/trouser folds.
     */
    fun createTaperedLimbMesh(
        topRad: Float = 0.50f,
        midBulgeRad: Float = 0.54f,
        botRad: Float = 0.36f,
        slices: Int = 20,
        musclePeakV: Float = 0.34f,
        posteriorBulge: Float = 0.04f,
        clothFolds: Boolean = true
    ): GpuMesh {
        // 10 anatomical rings from smooth spherical joint cap down to lower joint taper
        val tPeak = musclePeakV.coerceIn(0.22f, 0.50f)
        val profile = arrayOf(
            floatArrayOf( 0.11f, 0.001f, 0.00f, 0.00f),
            floatArrayOf( 0.07f, topRad * 0.74f, 0.05f, 0.00f),
            floatArrayOf( 0.00f, topRad, 0.12f, 0.01f),
            floatArrayOf(-0.14f, topRad * 0.52f + midBulgeRad * 0.48f, 0.22f, 0.02f),
            floatArrayOf(-tPeak, midBulgeRad, 0.38f, posteriorBulge), // Peak quadricep / gastrocnemius / bicep muscle
            floatArrayOf(-0.56f, midBulgeRad * 0.58f + botRad * 0.42f, 0.58f, posteriorBulge * 0.45f),
            floatArrayOf(-0.78f, midBulgeRad * 0.22f + botRad * 0.78f, 0.76f, 0.01f), // Tendon / lower trouser taper
            floatArrayOf(-0.96f, botRad, 0.90f, 0.00f),
            floatArrayOf(-1.05f, botRad * 0.68f, 0.96f, 0.00f),
            floatArrayOf(-1.09f, 0.001f, 1.00f, 0.00f)
        )
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (p in profile) {
            val y = p[0]; val rad = p[1]; val v = p[2]; val backCurve = p[3]
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val sx = sin(theta); val cz = cos(theta)
                val wrinkle = if (clothFolds && v in 0.16f..0.88f) {
                    (sin(theta * 5f + v * 11f) * 0.018f + cos(v * 18f) * 0.012f) * rad
                } else 0f
                val asymZ = if (cz < 0f) -backCurve * (-cz) else backCurve * 0.35f * cz
                val x = sx * (rad + wrinkle)
                val z = cz * (rad * 1.06f + wrinkle) + asymZ
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (r in 0 until profile.size - 1) {
            for (sl in 0 until slices) {
                val a = r * ring + sl; val b = a + 1
                val c = a + ring; val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * SCULPTED DOUBLE-WALLED SPETSNAZ ALTYN / MICH HELMET DOME!
     * Outer thick armored shell + beveled bottom lip + dark interior liner (never looks hollow!).
     */
    fun createAltynHelmetMesh(stacks: Int = 12, slices: Int = 26): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        // Outer shell from crown (phi=0) down to flared nape/ear skirt (phi=0.62*PI)
        for (st in 0..stacks) {
            val t = st.toFloat() / stacks
            val phi = t * (PI.toFloat() * 0.62f)
            val flare = if (t > 0.70f) (t - 0.70f) * 0.16f else 0f
            val y = cos(phi) * 0.50f
            val r = sin(phi) * 0.50f + flare
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val stSin = sin(theta); val ct = cos(theta)
                // Ear/neck skirt extends slightly lower on sides & back than brow front
                val skirtDrop = if (t > 0.65f) (t - 0.65f) * (if (ct > 0.35f) -0.10f else 0.14f) else 0f
                val x = stSin * r * 0.96f
                val z = ct * r * 1.06f
                verts.addAll(listOf(x, y - skirtDrop, z, 0f, 1f, 0f, 1f, 1f, 1f, u, t))
            }
        }
        // Bottom thickness rim + inner return lip (2 extra rings inward so underside looks solid)
        for (lipStep in 1..2) {
            val shrink = if (lipStep == 1) 0.90f else 0.84f
            val yOff = if (lipStep == 1) -0.02f else 0.14f
            val phi = PI.toFloat() * 0.62f
            val y = cos(phi) * 0.50f + yOff
            val r = (sin(phi) * 0.50f + 0.048f) * shrink
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val stSin = sin(theta); val ct = cos(theta)
                val skirtDrop = 0.35f * (if (ct > 0.35f) -0.10f else 0.14f)
                verts.addAll(listOf(stSin * r * 0.96f, y - skirtDrop, ct * r * 1.06f, 0f, -1f, 0f, 0.35f, 0.35f, 0.35f, u, 1f))
            }
        }
        val ring = slices + 1
        val totalRows = stacks + 2
        for (st in 0 until totalRows) {
            for (sl in 0 until slices) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /**
     * CURVED WRAPAROUND SPETSNAZ ALTYN BALLISTIC STEEL VISOR SHIELD!
     * Wraps organically across the entire front face (-78°..+78°) with chamfered thickness — NOT a flat box!
     */
    fun createAltynVisorMesh(stacks: Int = 8, slices: Int = 18): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val halfArc = (PI * 0.44).toFloat() // ±79° wraparound front shield
        val outerR = 0.54f
        val innerR = 0.48f

        fun addShell(radius: Float, flipWinding: Boolean) {
            val baseStart = verts.size / 11
            for (st in 0..stacks) {
                val v = st.toFloat() / stacks // 0 (top brow) .. 1 (chin guard)
                val y = 0.50f - v * 1.0f
                // Characteristic Altyn visor tapers slightly inward near chin and angles smoothly
                val zTilt = (0.5f - v) * 0.05f
                val chinTaper = 1f - max(0f, v - 0.55f) * 0.18f
                for (sl in 0..slices) {
                    val u = sl.toFloat() / slices
                    val theta = (u - 0.5f) * 2f * halfArc
                    val x = sin(theta) * radius * chinTaper
                    val z = cos(theta) * radius + zTilt
                    verts.addAll(listOf(x, y, z, 0f, 0f, 1f, 1f, 1f, 1f, u, v))
                }
            }
            val ring = slices + 1
            for (st in 0 until stacks) {
                for (sl in 0 until slices) {
                    val a = baseStart + st * ring + sl
                    val b = a + 1
                    val c = a + ring
                    val d = c + 1
                    if (!flipWinding) {
                        idx.add(a); idx.add(c); idx.add(b)
                        idx.add(b); idx.add(c); idx.add(d)
                    } else {
                        idx.add(a); idx.add(b); idx.add(c)
                        idx.add(b); idx.add(d); idx.add(c)
                    }
                }
            }
        }
        addShell(outerR, flipWinding = false)
        addShell(innerR, flipWinding = true)

        // Stitch top, bottom, left, right beveled thickness edges
        val ring = slices + 1
        val innerOffset = (stacks + 1) * ring
        // Top edge (st = 0) & Bottom edge (st = stacks)
        for (sl in 0 until slices) {
            val o0 = sl; val o1 = sl + 1
            val i0 = innerOffset + sl; val i1 = innerOffset + sl + 1
            idx.add(o0); idx.add(o1); idx.add(i0)
            idx.add(o1); idx.add(i1); idx.add(i0)

            val bo0 = stacks * ring + sl; val bo1 = bo0 + 1
            val bi0 = innerOffset + stacks * ring + sl; val bi1 = bi0 + 1
            idx.add(bo0); idx.add(bi0); idx.add(bo1)
            idx.add(bo1); idx.add(bi0); idx.add(bi1)
        }
        // Left & right side edges
        for (st in 0 until stacks) {
            val lo0 = st * ring; val lo1 = (st + 1) * ring
            val li0 = innerOffset + lo0; val li1 = innerOffset + lo1
            idx.add(lo0); idx.add(li0); idx.add(lo1)
            idx.add(lo1); idx.add(li0); idx.add(li1)

            val ro0 = st * ring + slices; val ro1 = (st + 1) * ring + slices
            val ri0 = innerOffset + ro0; val ri1 = innerOffset + ro1
            idx.add(ro0); idx.add(ro1); idx.add(ri0)
            idx.add(ro1); idx.add(ri1); idx.add(ri0)
        }

        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /** Smooth high-segment sphere with outward CCW winding and clean spherical UVs. */
    fun createSphereMesh(stacks: Int = 14, slices: Int = 18): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks
            val phi = v * PI.toFloat()
            val y = cos(phi) * 0.5f
            val r = sin(phi) * 0.5f
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = (u - 0.5f) * 2f * PI.toFloat()
                val x = sin(theta) * r
                val z = cos(theta) * r
                val nx = sin(theta) * sin(phi)
                val ny = cos(phi)
                val nz = cos(theta) * sin(phi)
                verts.addAll(listOf(x, y, z, nx, ny, nz, 1f, 1f, 1f, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    /** Iconic PUBG Cast-Iron Frying Pan (concave skillet dish + sloped rim + cast-iron handle). */
    fun createFryingPanMesh(slices: Int = 22): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val rings = arrayOf(
            floatArrayOf(0.00f, -0.05f, -0.10f),
            floatArrayOf(0.38f, -0.05f, -0.10f),
            floatArrayOf(0.48f, 0.08f, 0.02f),
            floatArrayOf(0.51f, 0.08f, 0.05f)
        )
        for (r in rings) {
            for (sl in 0..slices) {
                val a = (sl.toFloat() / slices) * 2f * PI.toFloat()
                val cx = cos(a); val cy = sin(a)
                val nx = if (r[0] > 0.39f) -cx * 0.45f else 0f
                val ny = if (r[0] > 0.39f) -cy * 0.45f else 0f
                verts.addAll(listOf(cx * r[0], cy * r[0], r[1], nx, ny, 0.9f, 1f, 1f, 1f, 0.5f + cx * r[0], 0.5f + cy * r[0]))
            }
        }
        val stride = slices + 1
        for (r in 0 until rings.size - 1) {
            for (sl in 0 until slices) {
                val a = r * stride + sl
                val b = a + 1
                val c = a + stride
                val d = c + 1
                idx.add(a); idx.add(b); idx.add(c)
                idx.add(b); idx.add(d); idx.add(c)
            }
        }
        val backStart = verts.size / 11
        for (r in rings) {
            for (sl in 0..slices) {
                val a = (sl.toFloat() / slices) * 2f * PI.toFloat()
                val cx = cos(a); val cy = sin(a)
                val nx = if (r[0] > 0.39f) cx * 0.45f else 0f
                val ny = if (r[0] > 0.39f) cy * 0.45f else 0f
                verts.addAll(listOf(cx * r[0], cy * r[0], r[2], nx, ny, -0.9f, 1f, 1f, 1f, 0.5f + cx * r[0], 0.5f + cy * r[0]))
            }
        }
        for (r in 0 until rings.size - 1) {
            for (sl in 0 until slices) {
                val a = backStart + r * stride + sl
                val b = a + 1
                val c = a + stride
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        fun addQuad(p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray, nx: Float, ny: Float, nz: Float) {
            val b = verts.size / 11
            val uvs = arrayOf(floatArrayOf(0f, 1f), floatArrayOf(1f, 1f), floatArrayOf(1f, 0f), floatArrayOf(0f, 0f))
            val pts = listOf(p0, p1, p2, p3)
            for (k in 0..3) {
                val p = pts[k]
                verts.addAll(listOf(p[0], p[1], p[2], nx, ny, nz, 1f, 1f, 1f, uvs[k][0], uvs[k][1]))
            }
            idx.add(b); idx.add(b + 1); idx.add(b + 2)
            idx.add(b); idx.add(b + 2); idx.add(b + 3)
        }
        val hw = 0.085f; val y0 = -0.46f; val y1 = -1.08f; val z0 = -0.02f; val z1 = 0.07f
        addQuad(floatArrayOf(-hw, y1, z1), floatArrayOf(hw, y1, z1), floatArrayOf(hw, y0, z1), floatArrayOf(-hw, y0, z1), 0f, 0f, 1f)
        addQuad(floatArrayOf(hw, y1, z0), floatArrayOf(-hw, y1, z0), floatArrayOf(-hw, y0, z0), floatArrayOf(hw, y0, z0), 0f, 0f, -1f)
        addQuad(floatArrayOf(hw, y1, z1), floatArrayOf(hw, y1, z0), floatArrayOf(hw, y0, z0), floatArrayOf(hw, y0, z1), 1f, 0f, 0f)
        addQuad(floatArrayOf(-hw, y1, z0), floatArrayOf(-hw, y1, z1), floatArrayOf(-hw, y0, z1), floatArrayOf(-hw, y0, z0), -1f, 0f, 0f)
        addQuad(floatArrayOf(-hw, y1, z0), floatArrayOf(hw, y1, z0), floatArrayOf(hw, y1, z1), floatArrayOf(-hw, y1, z1), 0f, -1f, 0f)
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    /** Closed tapered cylinder for rifle barrels, scopes, vehicle wheels & studio turntable pedestal. */
    fun createLimbCylinderMesh(sides: Int = 16, topScale: Float = 0.92f): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0..sides) {
            val u = i.toFloat() / sides
            val a = (u - 0.5f) * 2f * PI.toFloat()
            val sx = sin(a); val cz = cos(a)
            verts.addAll(listOf(sx * 0.5f, -0.5f, cz * 0.5f, sx, 0f, cz, 1f, 1f, 1f, u, 1f))
            verts.addAll(listOf(sx * 0.5f * topScale, 0.5f, cz * 0.5f * topScale, sx, 0f, cz, 1f, 1f, 1f, u, 0f))
        }
        for (i in 0 until sides) {
            val b = i * 2
            idx.add(b); idx.add(b + 2); idx.add(b + 1)
            idx.add(b + 1); idx.add(b + 2); idx.add(b + 3)
        }
        val botCenter = verts.size / 11
        verts.addAll(listOf(0f, -0.5f, 0f, 0f, -1f, 0f, 1f, 1f, 1f, 0.5f, 0.5f))
        val topCenter = verts.size / 11
        verts.addAll(listOf(0f, 0.5f, 0f, 0f, 1f, 0f, 1f, 1f, 1f, 0.5f, 0.5f))
        for (i in 0 until sides) {
            val b = i * 2
            idx.add(botCenter); idx.add(b + 2); idx.add(b)
            idx.add(topCenter); idx.add(b + 1); idx.add(b + 3)
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    fun createConeMesh(sides: Int = 8): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val am = (a0 + a1) * 0.5f
            val nx = cos(am); val nz = sin(am)
            val base = verts.size / 11
            verts.addAll(listOf(0f, 0.5f, 0f, nx * 0.8f, 0.6f, nz * 0.8f, 1f, 1f, 1f, 0.5f, 0f))
            verts.addAll(listOf(cos(a0) * 0.5f, -0.5f, sin(a0) * 0.5f, nx * 0.8f, 0.4f, nz * 0.8f, 1f, 1f, 1f, 0f, 1f))
            verts.addAll(listOf(cos(a1) * 0.5f, -0.5f, sin(a1) * 0.5f, nx * 0.8f, 0.4f, nz * 0.8f, 1f, 1f, 1f, 1f, 1f))
            idx.add(base); idx.add(base + 2); idx.add(base + 1)
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    fun createOpenCylinder(sides: Int = 48): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0..sides) {
            val u = i.toFloat() / sides
            val a = u * 2f * PI.toFloat()
            val x = cos(a); val z = sin(a)
            verts.addAll(listOf(x, 0f, z, x, 0f, z, 1f, 1f, 1f, u, 1f))
            verts.addAll(listOf(x, 1f, z, x, 0f, z, 1f, 1f, 1f, u, 0f))
        }
        for (i in 0 until sides) {
            val b = i * 2
            idx.add(b); idx.add(b + 1); idx.add(b + 2)
            idx.add(b + 2); idx.add(b + 1); idx.add(b + 3)
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    fun createWaterPlane(): GpuMesh {
        val s = 1800f
        val verts = floatArrayOf(
            -s, 0f, -s, 0f, 1f, 0f, 1f, 1f, 1f, 0f, 0f,
             s, 0f, -s, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 0f,
             s, 0f,  s, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 1f,
            -s, 0f,  s, 0f, 1f, 0f, 1f, 1f, 1f, 0f, 1f
        )
        val idx = intArrayOf(0, 2, 1, 0, 3, 2)
        return uploadInterleaved(verts, idx)
    }

    /** Unit XZ horizontal quad ([-0.5..0.5]) for grounded soft contact shadow decals. */
    fun createGroundQuadMesh(): GpuMesh {
        val h = 0.5f
        val verts = floatArrayOf(
            -h, 0f, -h, 0f, 1f, 0f, 1f, 1f, 1f, 0f, 0f,
             h, 0f, -h, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 0f,
             h, 0f,  h, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 1f,
            -h, 0f,  h, 0f, 1f, 0f, 1f, 1f, 1f, 0f, 1f
        )
        val idx = intArrayOf(0, 2, 1, 0, 3, 2)
        return uploadInterleaved(verts, idx)
    }

    /** Realistic natural tree trunk with flared buttress roots, organic slight lean & outward CCW normals. */
    fun createTreeTrunkMesh(sides: Int = 12, stacks: Int = 7): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val t = st.toFloat() / stacks // 0=base (-0.5) .. 1=crown (+0.5)
            val y = -0.5f + t
            val rootFlare = exp(-t * 4.8f) * 0.48f
            val baseR = 0.50f * (1f - t * 0.52f) + rootFlare * 0.48f
            val leanX = sin(t * 2.3f) * 0.07f
            val leanZ = cos(t * 1.8f) * 0.05f - 0.05f
            for (sl in 0..sides) {
                val u = sl.toFloat() / sides
                val a = u * 2f * PI.toFloat()
                val rootLobe = 1f + rootFlare * 0.42f * sin(a * 5f + 0.6f) + 0.05f * sin(a * 3f + t * 5f)
                val r = baseR * rootLobe
                val x = leanX + cos(a) * r
                val z = leanZ + sin(a) * r
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, 1f, 1f, 1f, u, 1f - t))
            }
        }
        val ring = sides + 1
        for (st in 0 until stacks) {
            for (sl in 0 until sides) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                // Outward CCW winding for (cos(a), sin(a)) right-handed geometry
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /** Multi-tiered organic woodland pine canopy with 6 irregular drooping bough tiers & baked core-to-tip ambient occlusion! */
    fun createRealisticCanopyMesh(sides: Int = 16): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val tiers = arrayOf(
            // yBottom, yTop, baseRadius, topRadius, phaseOffset, lobes
            floatArrayOf(-0.74f, -0.20f, 1.18f, 0.30f, 0.0f, 8f),
            floatArrayOf(-0.46f,  0.04f, 1.04f, 0.25f, 1.3f, 7f),
            floatArrayOf(-0.18f,  0.28f, 0.88f, 0.20f, 2.5f, 7f),
            floatArrayOf( 0.06f,  0.48f, 0.68f, 0.15f, 0.8f, 6f),
            floatArrayOf( 0.28f,  0.68f, 0.48f, 0.09f, 2.0f, 5f),
            floatArrayOf( 0.48f,  0.88f, 0.28f, 0.01f, 3.1f, 5f)
        )
        for (tier in tiers) {
            val yBot = tier[0]; val yTop = tier[1]
            val rBot = tier[2]; val rTop = tier[3]
            val ph = tier[4]; val lobes = tier[5]
            val baseStart = verts.size / 11
            // 4 vertical rings per tier: deep shaded inner underside -> jagged drooping outer needle tips -> ruffled mid -> upper crown
            val ringY = floatArrayOf(yBot + 0.07f, yBot - 0.02f, (yBot + yTop) * 0.50f, yTop)
            val ringR = floatArrayOf(rBot * 0.32f, rBot, rBot * 0.68f, rTop)
            for (ri in 0..3) {
                for (sl in 0..sides) {
                    val u = sl.toFloat() / sides
                    val a = u * 2f * PI.toFloat()
                    val boughWave = if (ri == 1 || ri == 2) {
                        1f + 0.28f * sin(a * lobes + ph) + 0.14f * cos(a * (lobes + 4f) - ph * 1.5f)
                    } else 1f
                    val droop = if (ri == 1) -0.12f * (0.5f + 0.5f * sin(a * lobes + ph)) else 0f
                    val r = ringR[ri] * boughWave
                    val x = cos(a) * r
                    val z = sin(a) * r
                    // Baked core-to-tip ambient occlusion in vertex color (shaded interior boughs, brighter sunlit outer needles)
                    val ao = when (ri) {
                        0 -> 0.52f
                        1 -> 0.86f + 0.14f * (boughWave - 0.8f).coerceIn(0f, 1f)
                        2 -> 0.96f
                        else -> 1.06f
                    }
                    verts.addAll(listOf(x, ringY[ri] + droop, z, 0f, 1f, 0f, ao, ao, ao, u, ri / 3f))
                }
            }
            val stride = sides + 1
            for (ri in 0 until 3) {
                for (sl in 0 until sides) {
                    val a = baseStart + ri * stride + sl
                    val b = a + 1
                    val c = a + stride
                    val d = c + 1
                    idx.add(a); idx.add(c); idx.add(b)
                    idx.add(b); idx.add(c); idx.add(d)
                }
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /** Sculpted high-detail craggy stratified granite boulder mesh (12x16) with natural rock ledges & baked crevice AO. */
    fun createCraggyRockMesh(stacks: Int = 12, slices: Int = 16): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val v = st.toFloat() / stacks
            val phi = v * PI.toFloat()
            val ny = cos(phi)
            val sinP = sin(phi)
            for (sl in 0..slices) {
                val u = sl.toFloat() / slices
                val theta = u * 2f * PI.toFloat()
                val nx = sin(theta) * sinP
                val nz = cos(theta) * sinP
                // Multi-octave angular granite crag & sedimentary shelf displacement
                val crag1 = sin(nx * 4.3f + ny * 2.9f) * cos(nz * 3.7f - ny * 2.1f) * 0.15f
                val crag2 = sin(nx * 8.4f - nz * 7.2f + ny * 5.8f) * 0.065f
                val shelf = sin(ny * 10.5f + nx * 2.1f) * 0.032f
                val flatBase = if (ny < -0.35f) 0.70f else 1.0f
                val rad = (0.48f + crag1 + crag2 + shelf) * flatBase
                val x = nx * rad * 1.15f
                val y = ny * rad * 0.86f
                val z = nz * rad * 1.06f
                val shade = (0.78f + (crag1 + crag2) * 1.15f).coerceIn(0.62f, 1.12f)
                verts.addAll(listOf(x, y, z, 0f, 1f, 0f, shade, shade, shade, u, v))
            }
        }
        val ring = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /** Multi-frond organic woodland shrub / fern concealment bush (replaces bubble spheres!). */
    fun createFoliageBushMesh(): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        // 16 radially splayed curving serrated leaf fronds fanning outward from root cluster
        val frondCount = 16
        for (f in 0 until frondCount) {
            val az = (f.toFloat() / frondCount) * 2f * PI.toFloat() + (f % 3) * 0.14f
            val ca = cos(az); val sa = sin(az)
            val rx = -sa; val rz = ca // side width vector
            val tilt = 0.28f + (f % 4) * 0.15f
            val reach = 0.42f + (f % 3) * 0.11f
            val height = 0.44f + ((f + 1) % 3) * 0.14f
            val baseW = 0.16f + (f % 2) * 0.04f
            val ox = ca * 0.06f
            val oz = sa * 0.06f
            val baseY = -0.34f

            val base = verts.size / 11
            // 3-segment arching leaf frond: stem -> wide mid -> narrower upper -> tapered tip
            val y0 = baseY
            val y1 = baseY + height * 0.45f
            val y2 = baseY + height * 0.85f
            val y3 = baseY + height * 0.96f
            val r1 = reach * 0.42f
            val r2 = reach * 0.82f
            val r3 = reach * (1.0f + tilt * 0.28f)

            val nx = ca * 0.35f; val ny = 0.88f; val nz = sa * 0.35f
            verts.addAll(listOf(ox - rx * baseW * 0.45f, y0, oz - rz * baseW * 0.45f, nx, ny, nz, 1f, 1f, 1f, 0.2f, 1f))
            verts.addAll(listOf(ox + rx * baseW * 0.45f, y0, oz + rz * baseW * 0.45f, nx, ny, nz, 1f, 1f, 1f, 0.8f, 1f))
            verts.addAll(listOf(ox + ca * r1 - rx * baseW, y1, oz + sa * r1 - rz * baseW, nx, ny, nz, 1f, 1f, 1f, 0f, 0.55f))
            verts.addAll(listOf(ox + ca * r1 + rx * baseW, y1, oz + sa * r1 + rz * baseW, nx, ny, nz, 1f, 1f, 1f, 1f, 0.55f))
            verts.addAll(listOf(ox + ca * r2 - rx * baseW * 0.65f, y2, oz + sa * r2 - rz * baseW * 0.65f, nx, ny, nz, 1f, 1f, 1f, 0.15f, 0.2f))
            verts.addAll(listOf(ox + ca * r2 + rx * baseW * 0.65f, y2, oz + sa * r2 + rz * baseW * 0.65f, nx, ny, nz, 1f, 1f, 1f, 0.85f, 0.2f))
            verts.addAll(listOf(ox + ca * r3, y3, oz + sa * r3, nx, ny, nz, 1f, 1f, 1f, 0.5f, 0f))

            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base + 1); idx.add(base + 3); idx.add(base + 2)
            idx.add(base + 2); idx.add(base + 3); idx.add(base + 4)
            idx.add(base + 3); idx.add(base + 5); idx.add(base + 4)
            idx.add(base + 4); idx.add(base + 5); idx.add(base + 6)
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    /** Realistic corrugated 55-gallon industrial steel fuel drum with rolled rims & outward CCW normals. */
    fun createOilDrumMesh(sides: Int = 18): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val profile = arrayOf(
            floatArrayOf(-0.50f, 0.44f),
            floatArrayOf(-0.48f, 0.49f),
            floatArrayOf(-0.45f, 0.46f),
            floatArrayOf(-0.18f, 0.46f),
            floatArrayOf(-0.15f, 0.50f),
            floatArrayOf(-0.12f, 0.46f),
            floatArrayOf( 0.12f, 0.46f),
            floatArrayOf( 0.15f, 0.50f),
            floatArrayOf( 0.18f, 0.46f),
            floatArrayOf( 0.45f, 0.46f),
            floatArrayOf( 0.48f, 0.49f),
            floatArrayOf( 0.50f, 0.44f)
        )
        for (pi in profile.indices) {
            val py = profile[pi][0]; val pr = profile[pi][1]
            val v = pi.toFloat() / (profile.size - 1)
            for (sl in 0..sides) {
                val u = sl.toFloat() / sides
                val a = u * 2f * PI.toFloat()
                verts.addAll(listOf(cos(a) * pr, py, sin(a) * pr, 0f, 1f, 0f, 1f, 1f, 1f, u, 1f - v))
            }
        }
        val ring = sides + 1
        for (pi in 0 until profile.size - 1) {
            for (sl in 0 until sides) {
                val a = pi * ring + sl
                val b = a + 1
                val c = a + ring
                val d = c + 1
                // Fixed outward CCW winding!
                idx.add(a); idx.add(c); idx.add(b)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        // Top recessed lid cap (outward +Y)
        val topCenter = verts.size / 11
        verts.addAll(listOf(0f, 0.47f, 0f, 0f, 1f, 0f, 1f, 1f, 1f, 0.5f, 0.5f))
        val topRingStart = (profile.size - 1) * ring
        for (sl in 0 until sides) {
            idx.add(topCenter); idx.add(topRingStart + sl + 1); idx.add(topRingStart + sl)
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        computeSmoothNormals(vArr, iArr)
        return uploadInterleaved(vArr, iArr)
    }

    /** Architectural gabled pitched roof mesh (ridge along X, eaves along ±Z, y in [0..1]) with crisp roof normals. */
    fun createPitchedRoofMesh(): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        fun addFace(nx: Float, ny: Float, nz: Float, pts: Array<FloatArray>) {
            val base = verts.size / 11
            val uvs = arrayOf(floatArrayOf(0f, 1f), floatArrayOf(1f, 1f), floatArrayOf(1f, 0f), floatArrayOf(0f, 0f))
            for (k in pts.indices) {
                val p = pts[k]
                verts.addAll(listOf(p[0], p[1], p[2], nx, ny, nz, 1f, 1f, 1f, uvs[k % 4][0], uvs[k % 4][1]))
            }
            if (pts.size == 4) {
                idx.add(base); idx.add(base + 1); idx.add(base + 2)
                idx.add(base); idx.add(base + 2); idx.add(base + 3)
            } else {
                idx.add(base); idx.add(base + 1); idx.add(base + 2)
            }
        }
        val h = 0.5f
        val slopeLen = sqrt(1f + 0.25f)
        val sny = 0.5f / slopeLen
        val snz = 1.0f / slopeLen
        // South sloped roof plane (+Z)
        addFace(0f, sny, snz, arrayOf(
            floatArrayOf(-h, 0f, h), floatArrayOf(h, 0f, h), floatArrayOf(h, 1f, 0f), floatArrayOf(-h, 1f, 0f)
        ))
        // North sloped roof plane (-Z)
        addFace(0f, sny, -snz, arrayOf(
            floatArrayOf(h, 0f, -h), floatArrayOf(-h, 0f, -h), floatArrayOf(-h, 1f, 0f), floatArrayOf(h, 1f, 0f)
        ))
        // East gable triangle (+X)
        addFace(1f, 0f, 0f, arrayOf(
            floatArrayOf(h, 0f, h), floatArrayOf(h, 0f, -h), floatArrayOf(h, 1f, 0f)
        ))
        // West gable triangle (-X)
        addFace(-1f, 0f, 0f, arrayOf(
            floatArrayOf(-h, 0f, -h), floatArrayOf(-h, 0f, h), floatArrayOf(-h, 1f, 0f)
        ))
        // Underside soffit (-Y)
        addFace(0f, -1f, 0f, arrayOf(
            floatArrayOf(-h, 0f, -h), floatArrayOf(h, 0f, -h), floatArrayOf(h, 0f, h), floatArrayOf(-h, 0f, h)
        ))
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }

    /** Lush 13-blade arching 3D wild meadow grass clump (y=0 base .. y=1 tapered tips for shader wind sway). */
    fun createGrassTuftMesh(): GpuMesh {
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val blades = 13
        for (b in 0 until blades) {
            val ang = (b.toFloat() / blades) * 2f * PI.toFloat() + (b % 3) * 0.19f
            val ca = cos(ang); val sa = sin(ang)
            val lean = 0.24f + (b % 4) * 0.11f
            val halfW = 0.095f + (b % 2) * 0.028f
            val h = 0.58f + (b % 5) * 0.115f
            val radOff = if (b < 4) 0.07f else 0.27f
            val ox = ca * radOff
            val oz = sa * radOff

            val base = verts.size / 11
            val rx = -sa; val rz = ca
            val p0x = ox - rx * halfW; val p0z = oz - rz * halfW
            val p1x = ox + rx * halfW; val p1z = oz + rz * halfW
            val mx = ox + ca * lean * 0.44f; val mz = oz + sa * lean * 0.44f
            val p2x = mx - rx * halfW * 0.54f; val p2z = mz - rz * halfW * 0.54f
            val p3x = mx + rx * halfW * 0.54f; val p3z = mz + rz * halfW * 0.54f
            val tx = ox + ca * lean; val tz = oz + sa * lean

            val nx = ca * 0.22f; val ny = 0.96f; val nz = sa * 0.22f
            verts.addAll(listOf(p0x, 0f, p0z, nx, ny, nz, 1f, 1f, 1f, 0f, 1f))
            verts.addAll(listOf(p1x, 0f, p1z, nx, ny, nz, 1f, 1f, 1f, 1f, 1f))
            verts.addAll(listOf(p2x, h * 0.56f, p2z, nx, ny, nz, 1f, 1f, 1f, 0.2f, 0.5f))
            verts.addAll(listOf(p3x, h * 0.56f, p3z, nx, ny, nz, 1f, 1f, 1f, 0.8f, 0.5f))
            verts.addAll(listOf(tx, h, tz, nx, ny, nz, 1f, 1f, 1f, 0.5f, 0f))

            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base + 1); idx.add(base + 3); idx.add(base + 2)
            idx.add(base + 2); idx.add(base + 3); idx.add(base + 4)
        }
        return uploadInterleaved(verts.toFloatArray(), idx.toIntArray())
    }
}
