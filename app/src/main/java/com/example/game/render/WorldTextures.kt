package com.example.game.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.random.Random

// ============================================================================
// SECTION: HIGH-DETAIL SEAMLESS PROCEDURAL WORLD TEXTURES (OpenGL ES 3.0 Mipmapped)
// ============================================================================

class WorldTextures {
    val terrainTex: Int = uploadSeamless(createTerrainDetailBitmap())
    val asphaltTex: Int = uploadSeamless(createAsphaltBitmap())
    val concreteTex: Int = uploadSeamless(createConcreteBitmap())
    val brickTex: Int = uploadSeamless(createBrickBitmap())
    val woodCrateTex: Int = uploadSeamless(createWoodCrateBitmap())
    val containerTex: Int = uploadSeamless(createContainerBitmap())
    val roofShingleTex: Int = uploadSeamless(createRoofShingleBitmap())

    companion object {
        private const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE
        private const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF

        private fun applyAnisotropy() {
            val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: return
            if (ext.contains("GL_EXT_texture_filter_anisotropic")) {
                val maxAniso = FloatArray(1)
                GLES30.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, maxAniso, 0)
                val target = maxAniso[0].coerceIn(1f, 8f)
                GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, target)
            }
        }

        private fun uploadSeamless(bmp: Bitmap): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            applyAnisotropy()
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            bmp.recycle()
            return ids[0]
        }

        /** Seamless organic turf/soil/pebble micro-detail map with rich soil depth & grass blades. */
        private fun createTerrainDetailBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(214, 222, 210))
            val rng = Random(1013)

            fun drawWrappedCircle(x: Float, y: Float, r: Float) {
                for (ox in floatArrayOf(-s.toFloat(), 0f, s.toFloat())) {
                    for (oy in floatArrayOf(-s.toFloat(), 0f, s.toFloat())) {
                        if (x + ox in -r..(s + r) && y + oy in -r..(s + r)) {
                            c.drawCircle(x + ox, y + oy, r, p)
                        }
                    }
                }
            }

            // Large organic moss, clover & fertile loam soil patches (seamless wrap)
            for (i in 0 until 260) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 16f + rng.nextFloat() * 46f
                val dark = rng.nextBoolean()
                val v = if (dark) 156 + rng.nextInt(38) else 218 + rng.nextInt(34)
                p.color = Color.argb(52, v - 4, (v + 7).coerceAtMost(255), v - 12)
                drawWrappedCircle(x, y, r)
            }
            // Medium organic turf & root clumps
            for (i in 0 until 1100) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 3.5f + rng.nextFloat() * 10.5f
                val v = 148 + rng.nextInt(94)
                p.color = Color.argb(62, v - 6, (v + 8).coerceAtMost(255), v - 14)
                drawWrappedCircle(x, y, r)
            }
            // Crisp crisscrossing wild grass & golden dry straw micro-blades
            p.strokeWidth = 1.4f
            for (i in 0 until 4400) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val len = 4.5f + rng.nextFloat() * 12.5f
                val ang = rng.nextFloat() * 6.283f
                val shade = 148 + rng.nextInt(102)
                p.color = Color.argb(122, shade - 6, (shade + 10).coerceAtMost(255), shade - 14)
                c.drawLine(x, y, x + kotlin.math.cos(ang) * len, y + kotlin.math.sin(ang) * len, p)
            }
            // Natural stone pebbles with subtle contact shadow
            for (i in 0 until 460) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 1.2f + rng.nextFloat() * 2.6f
                p.color = Color.argb(95, 72, 68, 62)
                c.drawCircle(x + 1f, y + 1f, r + 0.6f, p)
                val g = 136 + rng.nextInt(88)
                p.color = Color.argb(150, g, g - 3, g - 8)
                c.drawCircle(x, y, r, p)
            }
            return bmp
        }

        /** Seamless overlapping architectural slate / terracotta roof shingles with moss patina & shadow courses. */
        private fun createRoofShingleBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(162, 164, 168))
            val rng = Random(7079)
            val rows = 14
            val cols = 10
            val rh = s.toFloat() / rows
            val cw = s.toFloat() / cols
            for (r in 0 until rows) {
                val off = if (r % 2 == 1) cw * 0.5f else 0f
                for (col in -1..cols) {
                    val x0 = col * cw + off
                    val y0 = r * rh
                    val tone = 160 + rng.nextInt(64)
                    p.color = Color.rgb(tone, tone - 2, tone - 5)
                    c.drawRect(x0 + 1.5f, y0 + 1.5f, x0 + cw - 1.5f, y0 + rh - 2f, p)
                    // Subtle vertical tile weathering grain
                    p.color = Color.argb(34, 48, 52, 46)
                    c.drawRect(x0 + 2f, y0 + rh * 0.55f, x0 + cw - 2f, y0 + rh - 4f, p)
                    // Deep overlapping shingle shadow lip along bottom edge
                    p.color = Color.argb(152, 32, 34, 38)
                    c.drawRect(x0, y0 + rh - 5.5f, x0 + cw, y0 + rh, p)
                    p.color = Color.argb(48, 248, 248, 252)
                    c.drawRect(x0 + 2f, y0 + 2f, x0 + cw - 2f, y0 + 4.5f, p)
                }
            }
            return bmp
        }

        /** Seamless grainy city asphalt with coarse basalt aggregate, oil tracks & sealed branching tar cracks. */
        private fun createAsphaltBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(214, 216, 220))
            val rng = Random(2027)

            // Subtle worn tire-track sheen bands
            p.color = Color.argb(26, 98, 100, 106)
            c.drawRect(s * 0.16f, 0f, s * 0.34f, s.toFloat(), p)
            c.drawRect(s * 0.66f, 0f, s * 0.84f, s.toFloat(), p)

            // High-density aggregate basalt grit speckles
            for (i in 0 until 7200) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 0.8f + rng.nextFloat() * 2.1f
                val g = 126 + rng.nextInt(118)
                p.color = Color.argb(165, g, g, (g + 2).coerceAtMost(255))
                c.drawCircle(x, y, r, p)
            }
            // Branching tar-sealed stress cracks with light edge bevel
            p.style = Paint.Style.STROKE
            for (k in 0 until 9) {
                var cx = rng.nextFloat() * s
                var cy = rng.nextFloat() * s
                for (step in 0 until 20) {
                    val nx = cx + (rng.nextFloat() - 0.5f) * 26f
                    val ny = cy + (rng.nextFloat() - 0.35f) * 26f
                    p.strokeWidth = 3.6f
                    p.color = Color.argb(40, 236, 238, 242)
                    c.drawLine(cx + 1.2f, cy + 1.2f, nx + 1.2f, ny + 1.2f, p)
                    p.strokeWidth = 2.4f
                    p.color = Color.argb(155, 64, 66, 70)
                    c.drawLine(cx, cy, nx, ny, p)
                    cx = nx; cy = ny
                }
            }
            return bmp
        }

        /** Seamless architectural poured concrete slabs with formwork seams, rain streaks & tie-rod dimples. */
        private fun createConcreteBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(226, 224, 220))
            val rng = Random(3037)

            // Fine concrete porosity, aggregate pitting & tonal weathering
            for (i in 0 until 3600) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 1f + rng.nextFloat() * 3.4f
                val v = 178 + rng.nextInt(64)
                p.color = Color.argb(78, v, v - 1, v - 3)
                c.drawCircle(x, y, r, p)
            }
            // Vertical rain runoff weathering streaks from slab joints
            for (i in 0 until 56) {
                val x = rng.nextFloat() * s
                val w = 4f + rng.nextFloat() * 15f
                val h = 75f + rng.nextFloat() * 260f
                val y = if (i % 2 == 0) 0f else s * 0.5f
                p.shader = LinearGradient(x, y, x, y + h, Color.argb(56, 86, 84, 78), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawRect(x, y, x + w, y + h, p)
            }
            p.shader = null
            // Recessed expansion slab seams (2x2 panels with light top lip)
            p.color = Color.argb(165, 106, 104, 100)
            c.drawRect(0f, 0f, s.toFloat(), 4.5f, p)
            c.drawRect(0f, s * 0.5f - 2.2f, s.toFloat(), s * 0.5f + 2.2f, p)
            c.drawRect(0f, 0f, 4.5f, s.toFloat(), p)
            c.drawRect(s * 0.5f - 2.2f, 0f, s * 0.5f + 2.2f, s.toFloat(), p)
            p.color = Color.argb(65, 250, 248, 244)
            c.drawRect(0f, 4.5f, s.toFloat(), 6.5f, p)
            c.drawRect(0f, s * 0.5f + 2.2f, s.toFloat(), s * 0.5f + 4.2f, p)
            // Formwork tie-rod recessed bolt dimples
            p.color = Color.argb(150, 96, 94, 92)
            for (gx in floatArrayOf(64f, 192f, 320f, 448f)) {
                for (gy in floatArrayOf(64f, 192f, 320f, 448f)) {
                    c.drawCircle(gx, gy, 4.8f, p)
                }
            }
            return bmp
        }

        /** Seamless running-bond kiln-fired masonry brick courses with chipped bevels & recessed mortar. */
        private fun createBrickBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(154, 150, 142))
            val rng = Random(4049)
            val rows = 12
            val cols = 6
            val rowH = s.toFloat() / rows
            val colW = s.toFloat() / cols
            val mortar = 4.6f

            for (r in 0 until rows) {
                val offset = if (r % 2 == 1) colW * 0.5f else 0f
                for (col in -1..cols) {
                    val x0 = col * colW + offset + mortar * 0.5f
                    val y0 = r * rowH + mortar * 0.5f
                    val x1 = x0 + colW - mortar
                    val y1 = y0 + rowH - mortar
                    val tone = 182 + rng.nextInt(68)
                    val warm = rng.nextInt(28) - 10
                    p.color = Color.rgb(
                        (tone + warm).coerceIn(124, 252),
                        (tone - 8).coerceIn(114, 245),
                        (tone - 16).coerceIn(108, 240)
                    )
                    c.drawRect(x0, y0, x1, y1, p)
                    // Top bevel highlight & deep underside mortar shadow
                    p.color = Color.argb(46, 255, 250, 244)
                    c.drawRect(x0, y0, x1, y0 + 2.8f, p)
                    p.color = Color.argb(70, 42, 30, 24)
                    c.drawRect(x0, y1 - 3.6f, x1, y1, p)
                }
            }
            // Kiln firing speckles & subtle mineral efflorescence
            for (i in 0 until 1900) {
                val g = 86 + rng.nextInt(134)
                p.color = Color.argb(52, g, g, g)
                c.drawCircle(rng.nextFloat() * s, rng.nextFloat() * s, 1.4f, p)
            }
            return bmp
        }

        /** Seamless military timber supply crate with slatted pine boards, grain & iron corner brackets. */
        private fun createWoodCrateBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(218, 206, 184))
            val rng = Random(5051)

            val planks = 6
            val ph = s.toFloat() / planks
            for (i in 0 until planks) {
                val y0 = i * ph
                val shade = 192 + rng.nextInt(46)
                p.color = Color.rgb(shade, (shade * 0.96f).toInt(), (shade * 0.88f).toInt())
                c.drawRect(0f, y0, s.toFloat(), y0 + ph, p)
                p.strokeWidth = 1.4f
                for (g in 0 until 32) {
                    val gy = y0 + rng.nextFloat() * ph
                    p.color = Color.argb(44, 86, 60, 34)
                    c.drawLine(0f, gy, s.toFloat(), gy + (rng.nextFloat() - 0.5f) * 6f, p)
                }
                p.color = Color.argb(195, 60, 46, 28)
                c.drawRect(0f, y0, s.toFloat(), y0 + 3.8f, p)
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = 34f
            p.color = Color.argb(126, 148, 130, 104)
            c.drawRect(17f, 17f, s - 17f, s - 17f, p)
            p.strokeWidth = 4.5f
            p.color = Color.argb(175, 56, 44, 28)
            c.drawRect(34f, 34f, s - 34f, s - 34f, p)
            p.style = Paint.Style.FILL
            p.color = Color.rgb(66, 68, 72)
            for (bx in floatArrayOf(22f, s - 22f)) {
                for (by in floatArrayOf(22f, s - 22f)) {
                    c.drawCircle(bx, by, 7.5f, p)
                }
            }
            return bmp
        }

        /** Seamless corrugated steel shipping container siding with deep stamped ribs & realistic rust drips. */
        private fun createContainerBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(220, 224, 228))
            val rng = Random(6067)

            val ribs = 16
            val rw = s.toFloat() / ribs
            for (i in 0 until ribs) {
                val x0 = i * rw
                p.shader = LinearGradient(
                    x0, 0f, x0 + rw, 0f,
                    intArrayOf(
                        Color.rgb(142, 146, 152),
                        Color.rgb(246, 248, 252),
                        Color.rgb(224, 228, 232),
                        Color.rgb(126, 130, 138)
                    ),
                    floatArrayOf(0f, 0.28f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(x0, 0f, x0 + rw, s.toFloat(), p)
            }
            p.shader = null
            // Top & bottom welded structural rails
            p.color = Color.argb(155, 118, 122, 128)
            c.drawRect(0f, 0f, s.toFloat(), 28f, p)
            c.drawRect(0f, s - 28f, s.toFloat(), s.toFloat(), p)
            // Vertical rust drip streaks from top weld seam
            for (i in 0 until 32) {
                val x = rng.nextFloat() * s
                val w = 3f + rng.nextFloat() * 8f
                val h = 40f + rng.nextFloat() * 140f
                p.shader = LinearGradient(x, 24f, x, 24f + h, Color.argb(82, 128, 72, 42), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawRect(x, 24f, x + w, 24f + h, p)
            }
            p.shader = null
            // Weathered paint scrapes & rust chips
            for (i in 0 until 320) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                p.color = Color.argb(66, 124, 80, 56)
                c.drawCircle(x, y, 2f + rng.nextFloat() * 7f, p)
            }
            return bmp
        }
    }
}
