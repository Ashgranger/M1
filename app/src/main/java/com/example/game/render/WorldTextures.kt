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
// SECTION: 512x512 SEAMLESS PROCEDURAL WORLD TEXTURES (OpenGL ES 3.0 Mipmapped)
// ============================================================================

class WorldTextures {
    val terrainTex: Int = uploadSeamless(createTerrainDetailBitmap())
    val asphaltTex: Int = uploadSeamless(createAsphaltBitmap())
    val concreteTex: Int = uploadSeamless(createConcreteBitmap())
    val brickTex: Int = uploadSeamless(createBrickBitmap())
    val woodCrateTex: Int = uploadSeamless(createWoodCrateBitmap())
    val containerTex: Int = uploadSeamless(createContainerBitmap())

    companion object {
        private fun uploadSeamless(bmp: Bitmap): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            bmp.recycle()
            return ids[0]
        }

        /** Seamless high-frequency ground micro-detail (grass blades, soil grain & pebbles). Neutral brightness ~0.95 so vertex biome colors shine accurately. */
        private fun createTerrainDetailBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(228, 232, 224))
            val rng = Random(1013)

            // Soft organic soil & moss blotches (tiled across edges)
            for (i in 0 until 260) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 12f + rng.nextFloat() * 34f
                val v = 195 + rng.nextInt(46)
                p.color = Color.argb(38, v, v + 4, v - 6)
                for (ox in floatArrayOf(-s.toFloat(), 0f, s.toFloat())) {
                    for (oy in floatArrayOf(-s.toFloat(), 0f, s.toFloat())) {
                        if (x + ox in -r..(s + r) && y + oy in -r..(s + r)) {
                            c.drawCircle(x + ox, y + oy, r, p)
                        }
                    }
                }
            }
            // Crisp crisscrossing grass blades & straw flecks
            p.strokeWidth = 1.6f
            for (i in 0 until 2600) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val len = 6f + rng.nextFloat() * 14f
                val ang = rng.nextFloat() * 6.283f
                val shade = 175 + rng.nextInt(76)
                p.color = Color.argb(120, shade - 10, (shade + 8).coerceAtMost(255), shade - 14)
                c.drawLine(x, y, x + kotlin.math.cos(ang) * len, y + kotlin.math.sin(ang) * len, p)
            }
            // Small scattered natural pebbles
            for (i in 0 until 320) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 1.4f + rng.nextFloat() * 2.6f
                val g = 140 + rng.nextInt(80)
                p.color = Color.argb(135, g, g - 4, g - 10)
                c.drawCircle(x, y, r, p)
            }
            return bmp
        }

        /** Seamless grainy city asphalt with coarse stone aggregate & sealed tar cracks. */
        private fun createAsphaltBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(218, 220, 224))
            val rng = Random(2027)

            // Aggregate grit speckles
            for (i in 0 until 5200) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 0.9f + rng.nextFloat() * 2.1f
                val g = 138 + rng.nextInt(106)
                p.color = Color.argb(155, g, g, g + 2)
                c.drawCircle(x, y, r, p)
            }
            // Subtle dark tar cracks
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.4f
            p.color = Color.argb(135, 76, 78, 82)
            for (k in 0 until 7) {
                var cx = rng.nextFloat() * s
                var cy = rng.nextFloat() * s
                for (step in 0 until 18) {
                    val nx = cx + (rng.nextFloat() - 0.5f) * 28f
                    val ny = cy + (rng.nextFloat() - 0.35f) * 26f
                    c.drawLine(cx, cy, nx, ny, p)
                    cx = nx; cy = ny
                }
            }
            return bmp
        }

        /** Seamless architectural poured concrete slabs with expansion joints, tie-rod holes & streaks. */
        private fun createConcreteBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(228, 226, 222))
            val rng = Random(3037)

            // Fine concrete porosity & mineral grain
            for (i in 0 until 2800) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                val r = 1f + rng.nextFloat() * 3.5f
                val v = 185 + rng.nextInt(58)
                p.color = Color.argb(72, v, v - 1, v - 3)
                c.drawCircle(x, y, r, p)
            }
            // Vertical rain weathering streaks
            for (i in 0 until 44) {
                val x = rng.nextFloat() * s
                val w = 4f + rng.nextFloat() * 14f
                val h = 80f + rng.nextFloat() * 260f
                val y = rng.nextFloat() * s
                p.shader = LinearGradient(x, y, x, y + h, Color.argb(46, 95, 92, 88), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawRect(x, y, x + w, y + h, p)
            }
            p.shader = null
            // Recessed expansion slab seams (2x2 panels)
            p.color = Color.argb(150, 118, 116, 112)
            c.drawRect(0f, 0f, s.toFloat(), 4f, p)
            c.drawRect(0f, s * 0.5f - 2f, s.toFloat(), s * 0.5f + 2f, p)
            c.drawRect(0f, 0f, 4f, s.toFloat(), p)
            c.drawRect(s * 0.5f - 2f, 0f, s * 0.5f + 2f, s.toFloat(), p)
            // Formwork tie-rod recessed bolt dimples
            p.color = Color.argb(140, 108, 106, 104)
            for (gx in floatArrayOf(64f, 192f, 320f, 448f)) {
                for (gy in floatArrayOf(64f, 192f, 320f, 448f)) {
                    c.drawCircle(gx, gy, 4.5f, p)
                }
            }
            return bmp
        }

        /** Seamless running-bond kiln-fired masonry brick courses with varied clay tones & recessed mortar. */
        private fun createBrickBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            // Recessed mortar bed
            c.drawColor(Color.rgb(162, 158, 150))
            val rng = Random(4049)
            val rows = 12
            val cols = 6
            val rowH = s.toFloat() / rows
            val colW = s.toFloat() / cols
            val mortar = 4.5f

            for (r in 0 until rows) {
                val offset = if (r % 2 == 1) colW * 0.5f else 0f
                for (col in -1..cols) {
                    val x0 = col * colW + offset + mortar * 0.5f
                    val y0 = r * rowH + mortar * 0.5f
                    val x1 = x0 + colW - mortar
                    val y1 = y0 + rowH - mortar
                    val tone = 192 + rng.nextInt(58)
                    val warm = rng.nextInt(24) - 10
                    p.color = Color.rgb(
                        (tone + warm).coerceIn(130, 252),
                        (tone - 6).coerceIn(120, 245),
                        (tone - 14).coerceIn(115, 240)
                    )
                    c.drawRect(x0, y0, x1, y1, p)
                    // Top bevel highlight & bottom lip shadow
                    p.color = Color.argb(38, 255, 250, 244)
                    c.drawRect(x0, y0, x1, y0 + 2.5f, p)
                    p.color = Color.argb(54, 48, 36, 30)
                    c.drawRect(x0, y1 - 3f, x1, y1, p)
                }
            }
            // Surface masonry grit
            for (i in 0 until 1400) {
                val g = 90 + rng.nextInt(120)
                p.color = Color.argb(45, g, g, g)
                c.drawCircle(rng.nextFloat() * s, rng.nextFloat() * s, 1.5f, p)
            }
            return bmp
        }

        /** Seamless military timber supply crate with slatted pine boards, diagonal brace & corner rivets. */
        private fun createWoodCrateBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(218, 206, 184))
            val rng = Random(5051)

            // 6 horizontal timber planks with grain lines
            val planks = 6
            val ph = s.toFloat() / planks
            for (i in 0 until planks) {
                val y0 = i * ph
                val shade = 198 + rng.nextInt(40)
                p.color = Color.rgb(shade, (shade * 0.96f).toInt(), (shade * 0.88f).toInt())
                c.drawRect(0f, y0, s.toFloat(), y0 + ph, p)
                p.strokeWidth = 1.4f
                for (g in 0 until 24) {
                    val gy = y0 + rng.nextFloat() * ph
                    p.color = Color.argb(38, 92, 66, 38)
                    c.drawLine(0f, gy, s.toFloat(), gy + (rng.nextFloat() - 0.5f) * 6f, p)
                }
                // Dark recessed plank gap
                p.color = Color.argb(180, 68, 52, 34)
                c.drawRect(0f, y0, s.toFloat(), y0 + 3.5f, p)
            }
            // Outer reinforced crate frame + iron corner brackets
            p.style = Paint.Style.STROKE
            p.strokeWidth = 34f
            p.color = Color.argb(120, 152, 134, 108)
            c.drawRect(17f, 17f, s - 17f, s - 17f, p)
            p.strokeWidth = 4f
            p.color = Color.argb(165, 62, 48, 32)
            c.drawRect(34f, 34f, s - 34f, s - 34f, p)
            // Corner bolt rivets
            p.style = Paint.Style.FILL
            p.color = Color.rgb(72, 74, 78)
            for (bx in floatArrayOf(22f, s - 22f)) {
                for (by in floatArrayOf(22f, s - 22f)) {
                    c.drawCircle(bx, by, 7f, p)
                }
            }
            return bmp
        }

        /** Seamless corrugated steel shipping container siding with vertical ribs, scuffs & rust streaks. */
        private fun createContainerBitmap(): Bitmap {
            val s = 512
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(Color.rgb(220, 224, 228))
            val rng = Random(6067)

            // Vertical stamped steel corrugations
            val ribs = 16
            val rw = s.toFloat() / ribs
            for (i in 0 until ribs) {
                val x0 = i * rw
                p.shader = LinearGradient(
                    x0, 0f, x0 + rw, 0f,
                    intArrayOf(
                        Color.rgb(162, 166, 172),
                        Color.rgb(242, 245, 248),
                        Color.rgb(226, 230, 234),
                        Color.rgb(144, 148, 154)
                    ),
                    floatArrayOf(0f, 0.30f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(x0, 0f, x0 + rw, s.toFloat(), p)
            }
            p.shader = null
            // Top & bottom welded frame rails
            p.color = Color.argb(140, 128, 132, 138)
            c.drawRect(0f, 0f, s.toFloat(), 26f, p)
            c.drawRect(0f, s - 26f, s.toFloat(), s.toFloat(), p)
            // Weathered paint scrapes & rust dings
            for (i in 0 until 260) {
                val x = rng.nextFloat() * s
                val y = rng.nextFloat() * s
                p.color = Color.argb(58, 126, 86, 62)
                c.drawCircle(x, y, 2f + rng.nextFloat() * 7f, p)
            }
            return bmp
        }
    }
}
