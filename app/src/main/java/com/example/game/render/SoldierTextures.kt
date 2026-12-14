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
import kotlin.random.Random

// ============================================================================
// SECTION: PROCEDURAL 512x512 PBR TEXTURE ATLASES FOR PUBG-MIRROR AVATAR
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
            val texId = uploadBitmap(bmp, repeat = false)
            bmp.recycle()
            return texId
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
            return ids[0]
        }

        /**
         * 512x512 Photorealistic Rugged Male PUBG Survivor Face Map!
         * UV layout on createHumanHeadMesh:
         *  u = 0.50 is exact front nose center (+Z), u = 0.0 / 1.0 is back of head (-Z)
         *  v = 0.00 is top crown of head, v = 0.50 is eye/brow midline, v = 1.00 is neck base
         */
        private fun createFaceBitmap(): Bitmap {
            val w = 512; val h = 512
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)

            // Base warm lifelike tanned skin tone (multiplied by white 1,1,1 in shader)
            p.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    Color.rgb(214, 168, 134),
                    Color.rgb(224, 178, 144),
                    Color.rgb(206, 158, 126),
                    Color.rgb(184, 138, 108)
                ),
                floatArrayOf(0f, 0.45f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            // Subtle natural cheek & forehead warmth + temple shading
            p.shader = RadialGradient(w * 0.41f, h * 0.56f, 52f, Color.argb(46, 198, 114, 92), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.41f, h * 0.56f, 52f, p)
            p.shader = RadialGradient(w * 0.59f, h * 0.56f, 52f, Color.argb(46, 198, 114, 92), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(w * 0.59f, h * 0.56f, 52f, p)
            p.shader = null

            // Short hairline & faded sides/back of scalp
            p.color = Color.rgb(44, 34, 28)
            c.drawRect(0f, 0f, w.toFloat(), h * 0.28f, p)
            // Back & side hair taper (u < 0.28 and u > 0.72)
            p.color = Color.argb(235, 42, 33, 27)
            c.drawRect(0f, h * 0.22f, w * 0.29f, h * 0.66f, p)
            c.drawRect(w * 0.71f, h * 0.22f, w.toFloat(), h * 0.66f, p)
            // Sideburns fading into temples
            p.color = Color.argb(180, 50, 38, 30)
            c.drawRect(w * 0.28f, h * 0.34f, w * 0.32f, h * 0.62f, p)
            c.drawRect(w * 0.68f, h * 0.34f, w * 0.72f, h * 0.62f, p)

            // Rugged PUBG 5-o'clock beard stubble across lower cheeks, upper lip & chin
            val rng = Random(4207)
            p.shader = RadialGradient(w * 0.50f, h * 0.72f, 112f, Color.argb(92, 58, 44, 34), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawOval(RectF(w * 0.32f, h * 0.59f, w * 0.68f, h * 0.86f), p)
            p.shader = null
            p.color = Color.argb(72, 46, 36, 28)
            for (i in 0 until 650) {
                val sx = w * (0.34f + rng.nextFloat() * 0.32f)
                val sy = h * (0.62f + rng.nextFloat() * 0.20f)
                val dx = (sx - w * 0.5f) / (w * 0.16f)
                val dy = (sy - h * 0.72f) / (h * 0.11f)
                if (dx * dx + dy * dy < 1.0f) {
                    c.drawCircle(sx, sy, 1.3f, p)
                }
            }

            // Recessed Eye Socket Shading (Ambient Occlusion around eyes)
            val eyeY = h * 0.485f
            val eyeLX = w * 0.432f
            val eyeRX = w * 0.568f
            for (ex in floatArrayOf(eyeLX, eyeRX)) {
                p.shader = RadialGradient(ex, eyeY, 32f, Color.argb(85, 118, 78, 58), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawCircle(ex, eyeY, 32f, p)
            }
            p.shader = null

            // Detailed Realistic Human Eyes (Sclera, Dark Lash Line, Hazel-Brown Iris, Pupil, Specular Catchlight)
            fun drawEye(ex: Float) {
                // Almond sclera
                p.color = Color.rgb(232, 226, 220)
                c.drawOval(RectF(ex - 16f, eyeY - 7.5f, ex + 16f, eyeY + 7.5f), p)
                // Dark iris outer ring
                p.color = Color.rgb(48, 34, 24)
                c.drawCircle(ex, eyeY, 7.2f, p)
                // Warm hazel-brown inner iris
                p.color = Color.rgb(92, 64, 42)
                c.drawCircle(ex, eyeY, 5.4f, p)
                // Black pupil
                p.color = Color.rgb(12, 12, 14)
                c.drawCircle(ex, eyeY, 3.0f, p)
                // Bright catchlight glint
                p.color = Color.argb(235, 255, 250, 240)
                c.drawCircle(ex + 2.2f, eyeY - 2.0f, 1.6f, p)
                // Upper dark lash & eyelid crease
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3.2f
                p.color = Color.rgb(34, 24, 18)
                c.drawArc(RectF(ex - 17f, eyeY - 9f, ex + 17f, eyeY + 8f), 195f, 150f, false, p)
                p.strokeWidth = 1.6f
                p.color = Color.argb(120, 110, 72, 52)
                c.drawArc(RectF(ex - 18f, eyeY - 14f, ex + 18f, eyeY + 4f), 200f, 140f, false, p)
                p.style = Paint.Style.FILL
            }
            drawEye(eyeLX)
            drawEye(eyeRX)

            // Focused Intense Tactical Eyebrows (angled slightly down toward nose bridge)
            p.color = Color.rgb(42, 30, 22)
            val browL = Path().apply {
                moveTo(eyeLX - 22f, eyeY - 15f)
                lineTo(eyeLX + 18f, eyeY - 19f)
                lineTo(eyeLX + 20f, eyeY - 11f)
                lineTo(eyeLX - 20f, eyeY - 10f)
                close()
            }
            val browR = Path().apply {
                moveTo(eyeRX + 22f, eyeY - 15f)
                lineTo(eyeRX - 18f, eyeY - 19f)
                lineTo(eyeRX - 20f, eyeY - 11f)
                lineTo(eyeRX + 20f, eyeY - 10f)
                close()
            }
            c.drawPath(browL, p)
            c.drawPath(browR, p)

            // Nose Bridge Highlight & Underside Nostril Shadow
            p.shader = LinearGradient(w * 0.50f, h * 0.46f, w * 0.50f, h * 0.59f, Color.argb(65, 255, 232, 212), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawOval(RectF(w * 0.484f, h * 0.47f, w * 0.516f, h * 0.585f), p)
            p.shader = null
            p.color = Color.argb(120, 102, 66, 48)
            c.drawOval(RectF(w * 0.475f, h * 0.580f, w * 0.494f, h * 0.596f), p)
            c.drawOval(RectF(w * 0.506f, h * 0.580f, w * 0.525f, h * 0.596f), p)

            // Natural Determined Mouth & Lips
            p.color = Color.rgb(154, 96, 82)
            c.drawOval(RectF(w * 0.456f, h * 0.652f, w * 0.544f, h * 0.678f), p)
            p.color = Color.rgb(92, 52, 44)
            p.strokeWidth = 2.6f
            p.style = Paint.Style.STROKE
            c.drawLine(w * 0.454f, h * 0.665f, w * 0.546f, h * 0.665f, p)
            p.style = Paint.Style.FILL

            // Subtle Cheekbone & Forehead Sculptural Shading + Natural Pore Grain
            p.shader = LinearGradient(0f, h * 0.42f, 0f, h * 0.50f, Color.argb(38, 255, 232, 210), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(w * 0.34f, h * 0.42f, w * 0.66f, h * 0.50f, p)
            p.shader = null
            p.color = Color.argb(40, 86, 54, 40)
            c.drawOval(RectF(w * 0.35f, h * 0.56f, w * 0.42f, h * 0.64f), p)
            c.drawOval(RectF(w * 0.58f, h * 0.56f, w * 0.65f, h * 0.64f), p)

            // Jawline & Under-Chin Neck Shadow
            p.shader = LinearGradient(0f, h * 0.80f, 0f, h.toFloat(), Color.TRANSPARENT, Color.argb(115, 62, 40, 28), Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.80f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            return bmp
        }

        /**
         * 512x512 Zone Zero Crye-Style Tactical Combat Jacket Texture (tinted by outfit color in shader!)
         * Features: ripstop grid weave, storm-flap front zipper, reinforced shoulder yoke, angled zip chest pockets & battle grit.
         */
        private fun createShirtBitmap(): Bitmap {
            val w = 512; val h = 512
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)

            // Neutral light base so equipping any tactical outfit color tints cleanly without muddying
            c.drawColor(Color.rgb(236, 238, 240))

            // Ripstop crosshatch micro-grid weave
            p.color = Color.argb(20, 42, 46, 52)
            p.strokeWidth = 1.1f
            for (i in 0 until w step 6) {
                c.drawLine(0f, i.toFloat(), w.toFloat(), i.toFloat(), p)
                c.drawLine(i.toFloat(), 0f, i.toFloat(), h.toFloat(), p)
            }

            // Reinforced tactical shoulder yoke & upper chest panel
            p.color = Color.argb(38, 36, 40, 46)
            c.drawRect(0f, 0f, w.toFloat(), h * 0.21f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.6f
            p.color = Color.argb(120, 48, 52, 58)
            c.drawLine(0f, h * 0.21f, w.toFloat(), h * 0.21f, p)

            // Natural tactical jacket folds & creases
            val rng = Random(1337)
            for (i in 0 until 28) {
                val fy = h * (0.18f + rng.nextFloat() * 0.72f)
                val fx = rng.nextFloat() * w
                val len = 42f + rng.nextFloat() * 88f
                p.color = Color.argb(28, 62, 64, 68)
                p.strokeWidth = 3f + rng.nextFloat() * 3.8f
                c.drawLine(fx, fy, fx + len, fy + (rng.nextFloat() - 0.5f) * 26f, p)
            }

            // Center Storm-Flap Tactical Zipper Track (u = 0.50)
            val cx = w * 0.50f
            p.style = Paint.Style.FILL
            p.color = Color.rgb(198, 200, 204)
            c.drawRect(cx - 12f, 0f, cx + 12f, h.toFloat(), p)
            p.color = Color.rgb(74, 78, 84)
            c.drawRect(cx - 2.5f, 0f, cx + 2.5f, h.toFloat(), p)
            // Zipper teeth ticks
            p.strokeWidth = 2f
            p.color = Color.argb(135, 38, 42, 46)
            for (zy in 14 until h step 10) {
                c.drawLine(cx - 5f, zy.toFloat(), cx + 5f, zy.toFloat(), p)
            }

            // Angled Spec-Ops Utility Chest Pockets with Velcro & Zip Pulls
            for (side in floatArrayOf(-1f, 1f)) {
                val px = if (side < 0f) cx - 96f else cx + 30f
                p.style = Paint.Style.FILL
                p.color = Color.argb(34, 42, 46, 52)
                c.drawRoundRect(RectF(px, h * 0.26f, px + 66f, h * 0.45f), 6f, 6f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.4f
                p.color = Color.argb(128, 56, 60, 66)
                c.drawRoundRect(RectF(px, h * 0.26f, px + 66f, h * 0.45f), 6f, 6f, p)
                // Diagonal zip slash
                p.strokeWidth = 3.2f
                p.color = Color.argb(165, 34, 38, 42)
                c.drawLine(px + 8f, h * 0.29f, px + 58f, h * 0.34f, p)
            }

            // Waistline field wear & subtle dust patina
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, h * 0.78f, 0f, h.toFloat(), Color.TRANSPARENT, Color.argb(78, 72, 66, 56), Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.78f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            return bmp
        }

        /**
         * 512x512 Cordura Ballistic Plate Carrier Vest Texture (MOLLE webbing, Velcro, rivets).
         */
        private fun createVestBitmap(): Bitmap {
            val w = 512; val h = 512
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)

            c.drawColor(Color.rgb(228, 228, 224))

            // Heavy Cordura nylon crosshatch weave
            p.strokeWidth = 2f
            p.color = Color.argb(26, 30, 32, 34)
            for (i in 0 until w step 6) {
                c.drawLine(i.toFloat(), 0f, i.toFloat(), h.toFloat(), p)
                c.drawLine(0f, i.toFloat(), w.toFloat(), i.toFloat(), p)
            }

            // Horizontal MOLLE webbing rows & vertical bar-tack stitches
            for (row in 0 until 6) {
                val ry = 76f + row * 68f
                p.style = Paint.Style.FILL
                p.color = Color.argb(68, 24, 26, 28)
                c.drawRect(24f, ry, w - 24f, ry + 32f, p)
                p.color = Color.argb(38, 255, 255, 255)
                c.drawRect(24f, ry + 2f, w - 24f, ry + 7f, p)
                // Vertical stitches
                p.strokeWidth = 3f
                p.color = Color.argb(125, 16, 18, 20)
                for (sx in 48 until w - 32 step 54) {
                    c.drawLine(sx.toFloat(), ry, sx.toFloat(), ry + 32f, p)
                }
            }

            // Upper chest Velcro tactical patch panel + corner gunmetal snap rivets
            p.style = Paint.Style.FILL
            p.color = Color.argb(85, 20, 22, 24)
            c.drawRoundRect(RectF(w * 0.28f, 24f, w * 0.72f, 64f), 6f, 6f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.4f
            p.color = Color.argb(110, 180, 184, 190)
            c.drawRoundRect(RectF(w * 0.28f, 24f, w * 0.72f, 64f), 6f, 6f, p)
            p.style = Paint.Style.FILL
            for (rx in floatArrayOf(38f, w - 38f)) {
                for (ry in floatArrayOf(42f, h - 42f)) {
                    p.color = Color.rgb(66, 70, 76)
                    c.drawCircle(rx, ry, 7f, p)
                    p.color = Color.rgb(165, 170, 178)
                    c.drawCircle(rx - 1.5f, ry - 1.5f, 3f, p)
                }
            }

            return bmp
        }

        /**
         * 512x512 Heavy Ripstop Tactical Cargo Pants Texture (seam stitching, knee pleats, dust).
         */
        private fun createPantsBitmap(): Bitmap {
            val w = 512; val h = 512
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)

            c.drawColor(Color.rgb(225, 225, 228))

            // Ripstop grid pattern
            p.strokeWidth = 1.2f
            p.color = Color.argb(24, 25, 28, 32)
            for (i in 0 until w step 10) {
                c.drawLine(i.toFloat(), 0f, i.toFloat(), h.toFloat(), p)
                c.drawLine(0f, i.toFloat(), w.toFloat(), i.toFloat(), p)
            }

            // Double vertical outer-leg reinforced seam
            p.strokeWidth = 3f
            p.color = Color.argb(95, 24, 26, 30)
            c.drawLine(w * 0.25f, 0f, w * 0.25f, h.toFloat(), p)
            c.drawLine(w * 0.75f, 0f, w * 0.75f, h.toFloat(), p)

            // Horizontal knee reinforcement pleats
            for (ky in floatArrayOf(h * 0.44f, h * 0.50f, h * 0.56f)) {
                p.strokeWidth = 4f
                p.color = Color.argb(72, 22, 24, 28)
                c.drawLine(0f, ky, w.toFloat(), ky, p)
            }

            // Subtle lower boot cuff dust weathering
            p.shader = LinearGradient(0f, h * 0.76f, 0f, h.toFloat(), Color.TRANSPARENT, Color.argb(90, 128, 114, 92), Shader.TileMode.CLAMP)
            c.drawRect(0f, h * 0.76f, w.toFloat(), h.toFloat(), p)
            p.shader = null

            return bmp
        }

        /**
         * 512x512 Weathered Scratched Tactical Steel Texture (Altyn Lv3 Helmet, M416 Rifle, Cast-Iron Pan).
         */
        private fun createMetalWearBitmap(): Bitmap {
            val w = 512; val h = 512
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(9911)

            c.drawColor(Color.rgb(218, 220, 224))

            // Brushed dark metal mottling
            for (i in 0 until 240) {
                val x = rng.nextFloat() * w
                val y = rng.nextFloat() * h
                val rad = 8f + rng.nextFloat() * 34f
                val shade = if (rng.nextBoolean()) Color.argb(22, 255, 255, 255) else Color.argb(28, 18, 20, 24)
                p.color = shade
                c.drawCircle(x, y, rad, p)
            }

            // Crisp metallic micro-scratches & combat edge wear (authentic PUBG Altyn helmet look!)
            p.strokeWidth = 1.8f
            for (i in 0 until 95) {
                val x = rng.nextFloat() * w
                val y = rng.nextFloat() * h
                val dx = (rng.nextFloat() - 0.5f) * 58f
                val dy = (rng.nextFloat() - 0.5f) * 32f
                p.color = Color.argb(58, 245, 248, 255)
                c.drawLine(x, y, x + dx, y + dy, p)
            }

            return bmp
        }

        /**
         * 512x512 Layered Hair Strands Texture for realistic swept tactical hair.
         */
        private fun createHairBitmap(): Bitmap {
            val w = 512; val h = 512
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(7741)

            c.drawColor(Color.rgb(200, 194, 188))
            p.strokeWidth = 3f
            for (i in 0 until 320) {
                val x = rng.nextFloat() * w
                val shade = 140 + rng.nextInt(100)
                p.color = Color.argb(120, shade, (shade * 0.94f).toInt(), (shade * 0.88f).toInt())
                c.drawLine(x, 0f, x + (rng.nextFloat() - 0.5f) * 28f, h.toFloat(), p)
            }
            return bmp
        }
    }
}
