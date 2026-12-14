package com.example.game.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// SECTION: HIGH-RESOLUTION 1024x1024 PROCEDURAL PBR SOLDIER TEXTURE ATLASES
// ============================================================================

class SoldierTextures {
    val faceTex: Int = uploadBitmap(createFaceBitmap())
    val shirtTex: Int = uploadBitmap(createShirtBitmap())
    val vestTex: Int = uploadBitmap(createVestBitmap())
    val pantsTex: Int = uploadBitmap(createPantsBitmap())
    val metalWearTex: Int = uploadBitmap(createMetalWearBitmap())
    val hairTex: Int = uploadBitmap(createHairBitmap())

    companion object {
        fun loadDrawableTexture(context: Context, resId: Int): Int {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val bmp = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return 0
            return uploadBitmap(bmp, repeat = false)
        }

        private fun uploadBitmap(bmp: Bitmap, repeat: Boolean = true): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS)
            if (ext != null && ext.contains("GL_EXT_texture_filter_anisotropic")) {
                val maxA = FloatArray(1)
                GLES30.glGetFloatv(0x84FF, maxA, 0)
                GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, 0x84FE, maxA[0].coerceIn(1f, 8f))
            }
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            bmp.recycle()
            return ids[0]
        }

        /**
         * 1024x1024 Photorealistic Tactical Operator Face Map:
         * Multi-zone dermal color zones (golden forehead, rosy cheeks/nose, cooler stubble jaw),
         * fine skin pores, fibrous multi-ring hazel iris, individual brow & beard strokes, natural lips.
         */
        private fun createFaceBitmap(): Bitmap {
            val w = 1024; val h = 1024
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(4207)

            // 1. Base warm lifelike tanned skin tone gradient
            p.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    Color.rgb(212, 166, 132),
                    Color.rgb(228, 180, 144),
                    Color.rgb(212, 162, 128),
                    Color.rgb(184, 136, 104)
                ),
                floatArrayOf(0f, 0.44f, 0.76f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            // 2. Anatomical hemoglobin warmth (rosy cheeks, nose bridge/tip) + olive jaw undertone
            p.shader = RadialGradient(w * 0.415f, h * 0.56f, 110f, Color.argb(56, 206, 108, 86), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.415f, h * 0.56f, 110f, p)
            p.shader = RadialGradient(w * 0.585f, h * 0.56f, 110f, Color.argb(56, 206, 108, 86), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.585f, h * 0.56f, 110f, p)
            p.shader = RadialGradient(w * 0.50f, h * 0.565f, 52f, Color.argb(46, 212, 118, 96), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.50f, h * 0.565f, 52f, p)
            p.shader = null

            // 3. Natural skin pore micro-variation & weathered outdoor freckles across face
            for (i in 0 until 4200) {
                val px = w * (0.28f + rng.nextFloat() * 0.44f)
                val py = h * (0.30f + rng.nextFloat() * 0.52f)
                val dark = rng.nextBoolean()
                p.color = if (dark) Color.argb(22, 112, 68, 46) else Color.argb(18, 255, 224, 198)
                c.drawCircle(px, py, 1.0f + rng.nextFloat() * 1.8f, p)
            }

            // 4. Short hairline & faded sides/back of scalp with fine feathered edge
            p.color = Color.rgb(42, 32, 26)
            c.drawRect(0f, 0f, w.toFloat(), h * 0.275f, p)
            p.color = Color.argb(240, 40, 31, 25)
            c.drawRect(0f, h * 0.22f, w * 0.285f, h * 0.67f, p)
            c.drawRect(w * 0.715f, h * 0.22f, w.toFloat(), h * 0.67f, p)
            // Tapered sideburns
            p.shader = LinearGradient(w * 0.27f, 0f, w * 0.33f, 0f, Color.argb(220, 44, 34, 26), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(w * 0.27f, h * 0.33f, w * 0.33f, h * 0.63f, p)
            p.shader = LinearGradient(w * 0.73f, 0f, w * 0.67f, 0f, Color.argb(220, 44, 34, 26), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(w * 0.67f, h * 0.33f, w * 0.73f, h * 0.63f, p)
            p.shader = null

            // 5. Rugged Spec-Ops 5-o'clock beard & mustache stubble with directional hair strokes
            p.shader = RadialGradient(w * 0.50f, h * 0.735f, 224f, Color.argb(88, 52, 40, 32), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawOval(RectF(w * 0.31f, h * 0.59f, w * 0.69f, h * 0.88f), p)
            p.shader = null
            p.strokeWidth = 1.6f
            for (i in 0 until 2400) {
                val sx = w * (0.33f + rng.nextFloat() * 0.34f)
                val sy = h * (0.61f + rng.nextFloat() * 0.22f)
                val dx = (sx - w * 0.5f) / (w * 0.165f)
                val dy = (sy - h * 0.725f) / (h * 0.115f)
                // Keep immediate lips area clear of beard hairs
                val nearLip = kotlin.math.abs(sx - w * 0.5f) < w * 0.048f && sy in (h * 0.646f)..(h * 0.684f)
                if (dx * dx + dy * dy < 1.0f && !nearLip) {
                    val alpha = (48 + rng.nextInt(54)).coerceAtMost(105)
                    p.color = Color.argb(alpha, 38, 29, 23)
                    c.drawLine(sx, sy, sx + (rng.nextFloat() - 0.5f) * 2.5f, sy + 3.2f + rng.nextFloat() * 2.4f, p)
                }
            }

            // 6. Sculpted Eye Socket Ambient Occlusion + Nasolabial & Brow Furrow Shading
            val eyeY = h * 0.485f
            val eyeLX = w * 0.432f
            val eyeRX = w * 0.568f
            for (ex in floatArrayOf(eyeLX, eyeRX)) {
                p.shader = RadialGradient(ex, eyeY, 64f, Color.argb(92, 112, 72, 54), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawCircle(ex, eyeY, 64f, p)
            }
            p.shader = null
            // Subtle expression furrow between eyebrows & nasolabial fold lines
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.0f
            p.color = Color.argb(46, 108, 68, 48)
            c.drawLine(w * 0.493f, h * 0.430f, w * 0.493f, h * 0.468f, p)
            c.drawLine(w * 0.507f, h * 0.430f, w * 0.507f, h * 0.468f, p)
            c.drawArc(RectF(w * 0.41f, h * 0.57f, w * 0.49f, h * 0.70f), 110f, 65f, false, p)
            c.drawArc(RectF(w * 0.51f, h * 0.57f, w * 0.59f, h * 0.70f), 5f, 65f, false, p)
            p.style = Paint.Style.FILL

            // 7. Ultra-Detailed Photorealistic Eyes (Tear duct, shaded sclera, fibrous hazel iris, dual catchlight)
            fun drawEye(ex: Float, isLeft: Boolean) {
                // Soft almond sclera with upper-lid shadow gradient
                p.shader = LinearGradient(ex, eyeY - 16f, ex, eyeY + 15f, Color.rgb(196, 188, 182), Color.rgb(238, 234, 228), Shader.TileMode.CLAMP)
                c.drawOval(RectF(ex - 32f, eyeY - 14.5f, ex + 32f, eyeY + 14.5f), p)
                p.shader = null
                // Inner caruncle / tear duct pinkness
                val innerX = if (isLeft) ex + 26f else ex - 26f
                p.color = Color.argb(145, 198, 126, 114)
                c.drawCircle(innerX, eyeY + 1f, 5.2f, p)
                // Dark limbal ring of iris
                p.color = Color.rgb(34, 26, 20)
                c.drawCircle(ex, eyeY, 14.2f, p)
                // Rich hazel-amber iris base gradient
                p.shader = RadialGradient(ex, eyeY, 12.6f, Color.rgb(122, 86, 52), Color.rgb(58, 42, 28), Shader.TileMode.CLAMP)
                c.drawCircle(ex, eyeY, 12.4f, p)
                p.shader = null
                // Radial fibrous iris flecks
                p.strokeWidth = 1.2f
                for (f in 0 until 24) {
                    val ang = f * (6.28318f / 24f)
                    p.color = if (f % 2 == 0) Color.argb(90, 176, 134, 78) else Color.argb(75, 42, 28, 18)
                    c.drawLine(ex + cos(ang) * 5.2f, eyeY + sin(ang) * 5.2f, ex + cos(ang) * 11.4f, eyeY + sin(ang) * 11.4f, p)
                }
                // Deep black pupil
                p.color = Color.rgb(10, 10, 12)
                c.drawCircle(ex, eyeY, 5.8f, p)
                // Crisp sky + studio dual specular catchlights
                p.color = Color.argb(245, 255, 252, 245)
                c.drawCircle(ex + 4.2f, eyeY - 4.0f, 3.0f, p)
                p.color = Color.argb(140, 210, 232, 255)
                c.drawCircle(ex - 4.8f, eyeY + 3.4f, 1.5f, p)
                // Upper lash line, lower lid rim & deep upper crease
                p.style = Paint.Style.STROKE
                p.strokeWidth = 6.2f
                p.color = Color.rgb(28, 20, 15)
                c.drawArc(RectF(ex - 34f, eyeY - 17f, ex + 34f, eyeY + 16f), 192f, 156f, false, p)
                p.strokeWidth = 2.6f
                p.color = Color.argb(120, 108, 70, 52)
                c.drawArc(RectF(ex - 35f, eyeY - 27f, ex + 35f, eyeY + 8f), 198f, 144f, false, p)
                p.strokeWidth = 2.2f
                p.color = Color.argb(82, 128, 84, 66)
                c.drawArc(RectF(ex - 30f, eyeY - 12f, ex + 30f, eyeY + 17f), 20f, 140f, false, p)
                p.style = Paint.Style.FILL
            }
            drawEye(eyeLX, isLeft = true)
            drawEye(eyeRX, isLeft = false)

            // 8. Layered Individual-Stroke Tactical Eyebrows
            fun drawEyebrow(ex: Float, dir: Float) {
                p.color = Color.argb(185, 42, 30, 22)
                val browPath = Path().apply {
                    moveTo(ex - 44f * dir, eyeY - 30f)
                    lineTo(ex + 36f * dir, eyeY - 38f)
                    lineTo(ex + 40f * dir, eyeY - 22f)
                    lineTo(ex - 40f * dir, eyeY - 20f)
                    close()
                }
                c.drawPath(browPath, p)
                p.strokeWidth = 2.4f
                for (b in 0 until 46) {
                    val t = b / 45f
                    val bx = ex - 42f * dir + t * 80f * dir
                    val by = eyeY - 24f - t * 8f + (rng.nextFloat() - 0.5f) * 6f
                    p.color = Color.argb(165, 28 + rng.nextInt(26), 20 + rng.nextInt(18), 14 + rng.nextInt(12))
                    c.drawLine(bx, by + 5f, bx + 6f * dir, by - 7f, p)
                }
            }
            drawEyebrow(eyeLX, 1f)
            drawEyebrow(eyeRX, -1f)

            // 9. Nose Bridge Specular Highlight, Wing Shadows & Nostrils
            p.shader = LinearGradient(w * 0.50f, h * 0.46f, w * 0.50f, h * 0.59f, Color.argb(72, 255, 236, 218), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawOval(RectF(w * 0.484f, h * 0.47f, w * 0.516f, h * 0.585f), p)
            p.shader = null
            p.color = Color.argb(135, 92, 58, 42)
            c.drawOval(RectF(w * 0.474f, h * 0.580f, w * 0.494f, h * 0.596f), p)
            c.drawOval(RectF(w * 0.506f, h * 0.580f, w * 0.526f, h * 0.596f), p)

            // 10. Natural Sculpted Lips with Subtle Vertical Texture & Lower Lip Sheen
            p.shader = LinearGradient(w * 0.50f, h * 0.648f, w * 0.50f, h * 0.684f, Color.rgb(142, 86, 74), Color.rgb(174, 112, 98), Shader.TileMode.CLAMP)
            c.drawOval(RectF(w * 0.454f, h * 0.650f, w * 0.546f, h * 0.682f), p)
            p.shader = null
            // Lower lip light catch
            p.color = Color.argb(60, 255, 224, 214)
            c.drawOval(RectF(w * 0.474f, h * 0.669f, w * 0.526f, h * 0.679f), p)
            p.color = Color.rgb(86, 48, 40)
            p.strokeWidth = 4.5f
            p.style = Paint.Style.STROKE
            c.drawLine(w * 0.452f, h * 0.665f, w * 0.548f, h * 0.665f, p)
            p.style = Paint.Style.FILL

            // 11. Cheekbone Contour & Jawline Under-Chin AO Shadow
            p.color = Color.argb(42, 84, 52, 38)
            c.drawOval(RectF(w * 0.34f, h * 0.56f, w * 0.42f, h * 0.65f), p)
            c.drawOval(RectF(w * 0.58f, h * 0.56f, w * 0.66f, h * 0.65f), p)
            p.shader = LinearGradient(0f, h * 0.80f, 0f, h.toFloat(), Color.TRANSPARENT, Color.argb(128, 58, 38, 26), Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.80f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            return bmp
        }

        /**
         * 1024x1024 Crye-Style Tactical Combat Jacket Texture:
         * Ripstop micro-grid, subtle tonal Multicam field mottling, cloth folds, twin-needle stitching & zipper.
         */
        private fun createShirtBitmap(): Bitmap {
            val w = 1024; val h = 1024
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(1337)

            c.drawColor(Color.rgb(236, 238, 240))

            // Subtle tonal tactical field-camo micro-mottling (works cleanly with any equipped outfit tint!)
            for (i in 0 until 90) {
                val mx = rng.nextFloat() * w
                val my = rng.nextFloat() * h
                val mr = 28f + rng.nextFloat() * 76f
                val dark = rng.nextBoolean()
                p.color = if (dark) Color.argb(24, 96, 102, 92) else Color.argb(20, 255, 254, 248)
                c.drawOval(RectF(mx - mr, my - mr * 0.65f, mx + mr, my + mr * 0.65f), p)
            }

            // Crisp micro-ripstop crosshatch weave
            p.color = Color.argb(22, 42, 46, 52)
            p.strokeWidth = 1.4f
            for (i in 0 until w step 8) {
                c.drawLine(0f, i.toFloat(), w.toFloat(), i.toFloat(), p)
                c.drawLine(i.toFloat(), 0f, i.toFloat(), h.toFloat(), p)
            }

            // Reinforced shoulder yoke with twin-needle topstitching
            p.color = Color.argb(44, 34, 38, 44)
            c.drawRect(0f, 0f, w.toFloat(), h * 0.21f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.2f
            p.color = Color.argb(135, 42, 46, 52)
            c.drawLine(0f, h * 0.21f, w.toFloat(), h * 0.21f, p)
            p.strokeWidth = 1.8f
            p.color = Color.argb(90, 250, 252, 255)
            c.drawLine(0f, h * 0.21f - 5f, w.toFloat(), h * 0.21f - 5f, p)

            // Realistic diagonal cloth tension folds & shadowed creases
            for (i in 0 until 54) {
                val fy = h * (0.16f + rng.nextFloat() * 0.74f)
                val fx = rng.nextFloat() * w
                val len = 64f + rng.nextFloat() * 145f
                val dy = (rng.nextFloat() - 0.5f) * 44f
                p.color = Color.argb(32, 54, 56, 60)
                p.strokeWidth = 5f + rng.nextFloat() * 6f
                c.drawLine(fx, fy, fx + len, fy + dy, p)
                p.color = Color.argb(24, 255, 255, 255)
                p.strokeWidth = 2.6f
                c.drawLine(fx, fy - 4f, fx + len, fy + dy - 4f, p)
            }

            // Center Storm-Flap Tactical Zipper Track (u = 0.50)
            val cx = w * 0.50f
            p.style = Paint.Style.FILL
            p.color = Color.rgb(198, 200, 204)
            c.drawRect(cx - 22f, 0f, cx + 22f, h.toFloat(), p)
            p.color = Color.rgb(66, 70, 76)
            c.drawRect(cx - 4.5f, 0f, cx + 4.5f, h.toFloat(), p)
            p.strokeWidth = 3f
            p.color = Color.argb(150, 34, 38, 42)
            for (zy in 18 until h step 14) {
                c.drawLine(cx - 9f, zy.toFloat(), cx + 9f, zy.toFloat(), p)
            }

            // Angled Spec-Ops Utility Chest Pockets with Velcro & Zip Pulls
            for (side in floatArrayOf(-1f, 1f)) {
                val px = if (side < 0f) cx - 192f else cx + 60f
                p.style = Paint.Style.FILL
                p.color = Color.argb(38, 40, 44, 50)
                c.drawRoundRect(RectF(px, h * 0.25f, px + 132f, h * 0.45f), 10f, 10f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3.6f
                p.color = Color.argb(135, 50, 54, 60)
                c.drawRoundRect(RectF(px, h * 0.25f, px + 132f, h * 0.45f), 10f, 10f, p)
                p.strokeWidth = 5.2f
                p.color = Color.argb(175, 32, 36, 40)
                c.drawLine(px + 14f, h * 0.285f, px + 116f, h * 0.34f, p)
            }

            // Waistline field wear & subtle dust patina
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, h * 0.78f, 0f, h.toFloat(), Color.TRANSPARENT, Color.argb(86, 70, 64, 54), Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.78f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            return bmp
        }

        /**
         * 1024x1024 1000D Cordura Ballistic Plate Carrier Texture:
         * Heavy weave, deep drop-shadowed MOLLE/PALS webbing, bar-tack stitching, Velcro loop-field & rivets.
         */
        private fun createVestBitmap(): Bitmap {
            val w = 1024; val h = 1024
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(3119)

            c.drawColor(Color.rgb(228, 228, 224))

            // 1000D Cordura ballistic nylon coarse crosshatch weave
            p.strokeWidth = 2.4f
            p.color = Color.argb(28, 28, 30, 34)
            for (i in 0 until w step 8) {
                c.drawLine(i.toFloat(), 0f, i.toFloat(), h.toFloat(), p)
                c.drawLine(0f, i.toFloat(), w.toFloat(), i.toFloat(), p)
            }
            // Subtle field dust & edge abrasion mottling
            for (i in 0 until 180) {
                val gx = rng.nextFloat() * w
                val gy = rng.nextFloat() * h
                p.color = Color.argb(20, 112, 102, 86)
                c.drawCircle(gx, gy, 10f + rng.nextFloat() * 32f, p)
            }

            // Horizontal MOLLE/PALS webbing rows with drop shadows, highlight bevel & heavy bar-tacks
            for (row in 0 until 7) {
                val ry = 136f + row * 124f
                p.style = Paint.Style.FILL
                // Cast shadow beneath webbing strap
                p.color = Color.argb(82, 14, 16, 18)
                c.drawRect(36f, ry + 54f, w - 36f, ry + 66f, p)
                // Main nylon strap
                p.color = Color.argb(72, 26, 28, 30)
                c.drawRect(36f, ry, w - 36f, ry + 56f, p)
                // Top ridge light catch
                p.color = Color.argb(46, 255, 255, 255)
                c.drawRect(36f, ry + 2f, w - 36f, ry + 11f, p)
                // Vertical heavy bar-tack stitches
                p.strokeWidth = 5.5f
                p.color = Color.argb(145, 16, 18, 20)
                for (sx in 84 until w - 56 step 96) {
                    c.drawLine(sx.toFloat(), ry + 2f, sx.toFloat(), ry + 54f, p)
                }
            }

            // Upper chest Velcro loop-field patch panel + corner gunmetal snap rivets
            p.style = Paint.Style.FILL
            p.color = Color.argb(92, 20, 22, 24)
            c.drawRoundRect(RectF(w * 0.26f, 38f, w * 0.74f, 112f), 10f, 10f, p)
            // Velcro micro-loop grain
            p.color = Color.argb(38, 180, 184, 190)
            for (i in 0 until 320) {
                c.drawCircle(w * (0.27f + rng.nextFloat() * 0.46f), 44f + rng.nextFloat() * 62f, 1.4f, p)
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.8f
            p.color = Color.argb(115, 180, 184, 190)
            c.drawRoundRect(RectF(w * 0.26f, 38f, w * 0.74f, 112f), 10f, 10f, p)
            p.style = Paint.Style.FILL
            for (rx in floatArrayOf(64f, w - 64f)) {
                for (ry in floatArrayOf(72f, h - 72f)) {
                    p.color = Color.rgb(58, 62, 68)
                    c.drawCircle(rx, ry, 13f, p)
                    p.color = Color.rgb(174, 178, 186)
                    c.drawCircle(rx - 3f, ry - 3f, 5.5f, p)
                }
            }

            return bmp
        }

        /**
         * 1024x1024 Heavy Ripstop Tactical Cargo Pants Texture (twin seams, articulated knee pleats, dust).
         */
        private fun createPantsBitmap(): Bitmap {
            val w = 1024; val h = 1024
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(5147)

            c.drawColor(Color.rgb(225, 225, 228))

            // Ripstop woven crosshatch
            p.strokeWidth = 1.6f
            p.color = Color.argb(24, 24, 27, 31)
            for (i in 0 until w step 12) {
                c.drawLine(i.toFloat(), 0f, i.toFloat(), h.toFloat(), p)
                c.drawLine(0f, i.toFloat(), w.toFloat(), i.toFloat(), p)
            }
            // Subtle knee & thigh fabric creases
            for (i in 0 until 40) {
                val fy = h * (0.12f + rng.nextFloat() * 0.76f)
                val fx = rng.nextFloat() * w
                p.strokeWidth = 5f
                p.color = Color.argb(26, 40, 42, 46)
                c.drawLine(fx, fy, fx + 70f + rng.nextFloat() * 90f, fy + (rng.nextFloat() - 0.5f) * 28f, p)
            }

            // Double vertical outer-leg reinforced seam + topstitch
            p.strokeWidth = 4.8f
            p.color = Color.argb(105, 22, 24, 28)
            c.drawLine(w * 0.25f, 0f, w * 0.25f, h.toFloat(), p)
            c.drawLine(w * 0.75f, 0f, w * 0.75f, h.toFloat(), p)
            p.strokeWidth = 2.0f
            p.color = Color.argb(65, 245, 246, 250)
            c.drawLine(w * 0.25f + 6f, 0f, w * 0.25f + 6f, h.toFloat(), p)
            c.drawLine(w * 0.75f + 6f, 0f, w * 0.75f + 6f, h.toFloat(), p)

            // Articulated accordion knee reinforcement pleats with highlight/shadow pairs
            for (ky in floatArrayOf(h * 0.43f, h * 0.48f, h * 0.53f, h * 0.58f)) {
                p.strokeWidth = 6.5f
                p.color = Color.argb(78, 20, 22, 26)
                c.drawLine(0f, ky, w.toFloat(), ky, p)
                p.strokeWidth = 2.8f
                p.color = Color.argb(45, 255, 255, 255)
                c.drawLine(0f, ky - 5f, w.toFloat(), ky - 5f, p)
            }

            // Lower boot cuff earthy mud/dust weathering gradient
            p.shader = LinearGradient(0f, h * 0.74f, 0f, h.toFloat(), Color.TRANSPARENT, Color.argb(104, 122, 108, 86), Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.74f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            return bmp
        }

        /**
         * 1024x1024 Brushed & Battle-Worn Anodized Steel Texture (Helmets, Rifles, Armor Plates, Boots).
         */
        private fun createMetalWearBitmap(): Bitmap {
            val w = 1024; val h = 1024
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(9911)

            c.drawColor(Color.rgb(218, 220, 224))

            // Fine directional brushed steel machining grain
            p.strokeWidth = 1.6f
            for (i in 0 until 420) {
                val y = rng.nextFloat() * h
                p.color = if (rng.nextBoolean()) Color.argb(18, 255, 255, 255) else Color.argb(22, 24, 28, 34)
                c.drawLine(0f, y, w.toFloat(), y + (rng.nextFloat() - 0.5f) * 8f, p)
            }

            // Parkerized phosphate oil mottling
            for (i in 0 until 320) {
                val x = rng.nextFloat() * w
                val y = rng.nextFloat() * h
                val rad = 14f + rng.nextFloat() * 58f
                p.color = if (rng.nextBoolean()) Color.argb(20, 255, 255, 255) else Color.argb(28, 16, 18, 22)
                c.drawCircle(x, y, rad, p)
            }

            // Crisp metallic combat micro-scratches & edge chipping
            p.strokeWidth = 2.2f
            for (i in 0 until 180) {
                val x = rng.nextFloat() * w
                val y = rng.nextFloat() * h
                val dx = (rng.nextFloat() - 0.5f) * 96f
                val dy = (rng.nextFloat() - 0.5f) * 52f
                p.color = Color.argb(68, 246, 250, 255)
                c.drawLine(x, y, x + dx, y + dy, p)
            }

            return bmp
        }

        /**
         * 1024x1024 Layered Multi-Tone Hair Strands Texture for realistic swept tactical hair.
         */
        private fun createHairBitmap(): Bitmap {
            val w = 1024; val h = 1024
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(7741)

            c.drawColor(Color.rgb(196, 190, 184))
            for (i in 0 until 920) {
                val x = rng.nextFloat() * w
                val shade = 128 + rng.nextInt(118)
                p.strokeWidth = 2.0f + rng.nextFloat() * 3.0f
                p.color = Color.argb(128, shade, (shade * 0.94f).toInt(), (shade * 0.88f).toInt())
                c.drawLine(x, 0f, x + (rng.nextFloat() - 0.5f) * 44f, h.toFloat(), p)
            }
            return bmp
        }
    }
}
