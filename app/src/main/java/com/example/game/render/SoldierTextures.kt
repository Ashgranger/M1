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
// SECTION: HIGH-RESOLUTION 1024x1024 PROCEDURAL PBR HERO AVATAR TEXTURE ATLASES
// ============================================================================

class SoldierTextures {
    val faceTex: Int = uploadBitmap(createHeroFaceBitmap(isFemale = false))
    val faceFemaleTex: Int = uploadBitmap(createHeroFaceBitmap(isFemale = true))
    val skullMaskTex: Int = uploadBitmap(createSkullMaskBitmap())
    val shirtTex: Int = uploadBitmap(createShirtBitmap())
    val vestTex: Int = uploadBitmap(createVestBitmap())
    val pantsTex: Int = uploadBitmap(createPantsBitmap())
    val bootTex: Int = uploadBitmap(createBootBitmap())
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
         * Neutral-luminance 1024x1024 Hero Face Texture (Male & Female variants).
         * Painted on a clean near-white base (242, 236, 232) so multiplying by any
         * AvatarSkinTone RGB produces vibrant, lifelike PUBG / Free Fire character portraits
         * across Fair, Warm Tan, Olive, Bronze, and Deep skin tones without muddying!
         * Front of head (+Z) maps to u = 0.25, v = 0.0 (crown) -> 1.0 (chin/neck).
         */
        private fun createHeroFaceBitmap(isFemale: Boolean): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(if (isFemale) 4077 else 2049)

            // 1. Clean neutral tint-ready skin base
            c.drawColor(Color.rgb(242, 236, 233))

            // Subtle anatomical luminance shading (forehead/cheekbone luminosity, side temple contour)
            p.shader = LinearGradient(
                0f, 0f, 0f, s.toFloat(),
                intArrayOf(
                    Color.rgb(218, 212, 208),
                    Color.rgb(248, 244, 241),
                    Color.rgb(244, 238, 235),
                    Color.rgb(232, 224, 220),
                    Color.rgb(204, 194, 190)
                ),
                floatArrayOf(0f, 0.28f, 0.56f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
            p.shader = null

            val cx = s * 0.25f

            // Subtle warm cheek blush & T-zone highlight
            val cheekY = if (isFemale) s * 0.565f else s * 0.575f
            for (side in intArrayOf(-1, 1)) {
                val chx = cx + side * s * 0.056f
                p.shader = RadialGradient(
                    chx, cheekY, s * 0.048f,
                    Color.argb(if (isFemale) 56 else 26, 228, 124, 118),
                    Color.argb(0, 228, 124, 118),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(chx, cheekY, s * 0.048f, p)
                p.shader = null

                // Subtle cheekbone sculpted shadow under malar arch
                p.shader = RadialGradient(
                    cx + side * s * 0.072f, s * 0.625f, s * 0.052f,
                    Color.argb(if (isFemale) 24 else 38, 126, 110, 104),
                    Color.argb(0, 126, 110, 104),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(cx + side * s * 0.072f, s * 0.625f, s * 0.052f, p)
                p.shader = null
            }

            // Soft fine skin pores (very subtle so face looks crisp and hero-grade)
            for (i in 0 until 1800) {
                val px = rng.nextFloat() * s
                val py = s * 0.22f + rng.nextFloat() * s * 0.68f
                p.color = if (rng.nextBoolean()) Color.argb(10, 130, 112, 102) else Color.argb(10, 255, 252, 248)
                c.drawCircle(px, py, 0.8f + rng.nextFloat() * 1.4f, p)
            }

            // 2. Clean short scalp / hairline framing at top & nape (blends under 3D hair meshes)
            p.shader = LinearGradient(
                0f, 0f, 0f, s * 0.30f,
                intArrayOf(Color.rgb(42, 42, 46), Color.rgb(66, 64, 68), Color.argb(0, 120, 116, 114)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, s.toFloat(), s * 0.28f, p)
            p.shader = null

            // Back of head faded hairline wrap
            p.shader = LinearGradient(
                0f, s * 0.16f, 0f, s * 0.72f,
                intArrayOf(Color.rgb(46, 44, 48), Color.rgb(74, 70, 74), Color.argb(0, 160, 152, 148)),
                floatArrayOf(0f, 0.54f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(s * 0.48f, s * 0.16f, s * 1.0f, s * 0.70f, p)
            c.drawRect(0f, s * 0.16f, s * 0.06f, s * 0.68f, p)
            p.shader = null

            // 3. Sculpted Eye Sockets, Expressive Hero Eyes, Fibrous Iris & Lashes
            val eyeY = if (isFemale) s * 0.468f else s * 0.464f
            val eyeSpan = if (isFemale) s * 0.0455f else s * 0.0475f
            val eyeW = if (isFemale) s * 0.0295f else s * 0.0275f
            val eyeH = if (isFemale) s * 0.0155f else s * 0.0132f

            for (side in intArrayOf(-1, 1)) {
                val ex = cx + side * eyeSpan

                // Orbital soft depth shadow
                p.shader = RadialGradient(
                    ex, eyeY - 3f, eyeW * 1.65f,
                    Color.argb(if (isFemale) 58 else 72, 114, 96, 92),
                    Color.argb(0, 114, 96, 92),
                    Shader.TileMode.CLAMP
                )
                c.drawOval(RectF(ex - eyeW * 1.6f, eyeY - eyeH * 2.4f, ex + eyeW * 1.6f, eyeY + eyeH * 2.0f), p)
                p.shader = null

                // Subtle eyeshadow wash for female heroines
                if (isFemale) {
                    p.shader = RadialGradient(
                        ex + side * 4f, eyeY - eyeH * 0.9f, eyeW * 1.35f,
                        Color.argb(66, 96, 76, 88),
                        Color.argb(0, 96, 76, 88),
                        Shader.TileMode.CLAMP
                    )
                    c.drawOval(RectF(ex - eyeW * 1.35f, eyeY - eyeH * 1.9f, ex + eyeW * 1.35f, eyeY + eyeH * 0.7f), p)
                    p.shader = null
                }

                // Almond sclera shape
                val eyePath = Path().apply {
                    moveTo(ex - eyeW, eyeY + 1f)
                    cubicTo(
                        ex - eyeW * 0.48f, eyeY - eyeH * 1.18f,
                        ex + eyeW * 0.48f, eyeY - eyeH * 1.18f,
                        ex + eyeW, eyeY - (if (isFemale) 2.5f else 0.5f)
                    )
                    cubicTo(
                        ex + eyeW * 0.48f, eyeY + eyeH * 0.98f,
                        ex - eyeW * 0.48f, eyeY + eyeH * 0.98f,
                        ex - eyeW, eyeY + 1f
                    )
                    close()
                }
                c.save()
                c.clipPath(eyePath)

                // Clean white sclera with realistic tear-duct pink corner
                p.style = Paint.Style.FILL
                p.color = Color.rgb(245, 243, 240)
                c.drawPath(eyePath, p)
                val innerCornerX = ex - side * eyeW * 0.86f
                p.shader = RadialGradient(
                    innerCornerX, eyeY + 1f, eyeW * 0.34f,
                    Color.argb(140, 212, 132, 128),
                    Color.argb(0, 212, 132, 128),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(innerCornerX, eyeY + 1f, eyeW * 0.34f, p)
                p.shader = null

                // Luminous multi-layered iris (Sapphire-steel for female, Hazel-amber for male)
                val irisR = if (isFemale) eyeH * 0.88f else eyeH * 0.84f
                val irisOuter = if (isFemale) Color.rgb(26, 52, 84) else Color.rgb(54, 42, 24)
                val irisMid = if (isFemale) Color.rgb(66, 132, 186) else Color.rgb(138, 102, 54)
                val irisInner = if (isFemale) Color.rgb(122, 196, 232) else Color.rgb(186, 146, 76)
                p.shader = RadialGradient(
                    ex, eyeY, irisR,
                    intArrayOf(irisInner, irisMid, irisOuter),
                    floatArrayOf(0.24f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(ex, eyeY, irisR, p)
                p.shader = null

                // Crisp radial iris fibers
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.0f
                for (f in 0 until 20) {
                    val ang = f * (Math.PI * 2.0 / 20.0)
                    p.color = Color.argb(85, 224, 238, 250)
                    c.drawLine(
                        ex + (cos(ang) * irisR * 0.34f).toFloat(),
                        eyeY + (sin(ang) * irisR * 0.34f).toFloat(),
                        ex + (cos(ang) * irisR * 0.90f).toFloat(),
                        eyeY + (sin(ang) * irisR * 0.90f).toFloat(),
                        p
                    )
                }

                // Deep dark pupil + crisp studio catchlights (2-point reflection!)
                p.style = Paint.Style.FILL
                p.color = Color.rgb(12, 12, 15)
                c.drawCircle(ex, eyeY, irisR * 0.44f, p)
                p.color = Color.argb(245, 255, 255, 255)
                c.drawCircle(ex + irisR * 0.30f, eyeY - irisR * 0.32f, irisR * 0.24f, p)
                p.color = Color.argb(175, 226, 242, 255)
                c.drawCircle(ex - irisR * 0.28f, eyeY + irisR * 0.24f, irisR * 0.12f, p)

                // Soft upper eyelid cast shadow across top of sclera/iris
                p.shader = LinearGradient(
                    ex, eyeY - eyeH * 1.1f, ex, eyeY - eyeH * 0.1f,
                    Color.argb(110, 26, 22, 28),
                    Color.argb(0, 26, 22, 28),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(ex - eyeW, eyeY - eyeH * 1.2f, ex + eyeW, eyeY, p)
                p.shader = null
                c.restore()

                // Upper lash line (crisp winged liner for female, clean strong lash line for male)
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.color = Color.rgb(22, 20, 24)
                p.strokeWidth = if (isFemale) 4.4f else 3.4f
                val upperLash = Path().apply {
                    moveTo(ex - eyeW * 1.02f, eyeY + 1f)
                    cubicTo(
                        ex - eyeW * 0.48f, eyeY - eyeH * 1.22f,
                        ex + eyeW * 0.50f, eyeY - eyeH * 1.24f,
                        ex + eyeW * (if (isFemale) 1.16f else 1.03f),
                        eyeY - (if (isFemale) 5.5f else 1.0f)
                    )
                }
                c.drawPath(upperLash, p)

                // Soft lower lash border & upper eyelid crease
                p.color = Color.argb(120, 48, 38, 38)
                p.strokeWidth = 1.7f
                val lowerLash = Path().apply {
                    moveTo(ex - eyeW * 0.85f, eyeY + 2f)
                    quadTo(ex, eyeY + eyeH * 1.05f, ex + eyeW * 0.88f, eyeY + 0.5f)
                }
                c.drawPath(lowerLash, p)

                p.color = Color.argb(105, 118, 96, 88)
                p.strokeWidth = 2.0f
                val crease = Path().apply {
                    moveTo(ex - eyeW * 0.92f, eyeY - eyeH * 1.15f)
                    quadTo(ex, eyeY - eyeH * 1.95f, ex + eyeW * 0.98f, eyeY - eyeH * 1.15f)
                }
                c.drawPath(crease, p)

                // Expressive feathered eyebrows (sleek arched for female, bold heroic for male)
                val browBaseY = eyeY - (if (isFemale) s * 0.032f else s * 0.028f)
                p.color = Color.rgb(34, 28, 26)
                p.strokeWidth = if (isFemale) 2.2f else 3.2f
                val browStrands = if (isFemale) 22 else 28
                for (b in 0 until browStrands) {
                    val t = b / (browStrands - 1f)
                    val bx = ex + side * (-eyeW * 1.10f + t * eyeW * 2.38f)
                    val arch = if (isFemale) {
                        -sin(t * Math.PI).toFloat() * 10.5f + (if (t > 0.65f) (t - 0.65f) * 14f else 0f)
                    } else {
                        -sin(t * Math.PI).toFloat() * 5.2f + (1f - t) * 4.5f
                    }
                    val len = (if (isFemale) 6.5f else 10.5f) * (1f - t * 0.46f)
                    c.drawLine(bx, browBaseY + arch, bx + side * 4.5f, browBaseY + arch - len * 0.45f, p)
                }
                p.style = Paint.Style.FILL
            }

            // 4. Sculpted Nose Bridge Highlight, Tip, & Nostrils
            val noseTopY = eyeY + s * 0.008f
            val noseTipY = s * 0.576f
            p.shader = LinearGradient(
                cx - 14f, noseTopY, cx + 14f, noseTopY,
                intArrayOf(Color.argb(46, 130, 114, 108), Color.argb(85, 255, 253, 250), Color.argb(46, 130, 114, 108)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRoundRect(RectF(cx - 11f, noseTopY, cx + 11f, noseTipY), 7f, 7f, p)
            p.shader = null

            // Nose tip highlight & underside shadow
            p.shader = RadialGradient(
                cx, noseTipY - 4f, 14f,
                Color.argb(82, 255, 252, 248),
                Color.argb(0, 255, 252, 248),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, noseTipY - 4f, 14f, p)
            p.shader = null

            p.color = Color.argb(95, 118, 96, 90)
            c.drawOval(RectF(cx - 17f, noseTipY + 1f, cx + 17f, noseTipY + 11f), p)
            p.color = Color.argb(155, 76, 56, 52)
            c.drawOval(RectF(cx - 14f, noseTipY + 3f, cx - 5f, noseTipY + 9f), p)
            c.drawOval(RectF(cx + 5f, noseTipY + 3f, cx + 14f, noseTipY + 9f), p)

            // 5. Expressive Hero Lips (Satin rose-coral for female, natural sculpted neutral for male)
            val mouthY = if (isFemale) s * 0.652f else s * 0.658f
            val lipW = if (isFemale) s * 0.032f else s * 0.035f
            val lipUpperCol = if (isFemale) Color.rgb(186, 98, 106) else Color.rgb(166, 118, 112)
            val lipLowerCol = if (isFemale) Color.rgb(208, 116, 124) else Color.rgb(182, 132, 124)

            p.style = Paint.Style.FILL
            p.color = lipUpperCol
            val upperLip = Path().apply {
                moveTo(cx - lipW, mouthY)
                cubicTo(cx - lipW * 0.42f, mouthY - 12f, cx - lipW * 0.14f, mouthY - 10f, cx, mouthY - 5f)
                cubicTo(cx + lipW * 0.14f, mouthY - 10f, cx + lipW * 0.42f, mouthY - 12f, cx + lipW, mouthY)
                quadTo(cx, mouthY + 2f, cx - lipW, mouthY)
                close()
            }
            c.drawPath(upperLip, p)

            p.color = lipLowerCol
            val lowerLip = Path().apply {
                moveTo(cx - lipW * 0.90f, mouthY + 1f)
                quadTo(cx, mouthY + (if (isFemale) 18f else 15f), cx + lipW * 0.90f, mouthY + 1f)
                close()
            }
            c.drawPath(lowerLip, p)

            // Satin lip specular sheen
            p.color = Color.argb(if (isFemale) 105 else 52, 255, 240, 240)
            c.drawOval(RectF(cx - lipW * 0.34f, mouthY + 4f, cx + lipW * 0.34f, mouthY + 10f), p)

            // Crisp mouth parting line
            p.style = Paint.Style.STROKE
            p.color = Color.argb(175, 84, 52, 52)
            p.strokeWidth = 2.2f
            val lipPart = Path().apply {
                moveTo(cx - lipW * 0.98f, mouthY)
                quadTo(cx, mouthY + 2.5f, cx + lipW * 0.98f, mouthY)
            }
            c.drawPath(lipPart, p)
            p.style = Paint.Style.FILL

            // 6. Subtle Hero Grooming Detail
            if (!isFemale) {
                // Clean, subtle PUBG Victor-style tactical designer stubble (light so it works on all skin tones!)
                p.shader = RadialGradient(
                    cx, s * 0.71f, s * 0.105f,
                    Color.argb(38, 52, 46, 44),
                    Color.argb(0, 52, 46, 44),
                    Shader.TileMode.CLAMP
                )
                c.drawOval(RectF(cx - s * 0.105f, s * 0.615f, cx + s * 0.105f, s * 0.80f), p)
                p.shader = null
                for (i in 0 until 750) {
                    val sx = cx + (rng.nextFloat() * 2f - 1f) * s * 0.088f
                    val sy = s * 0.625f + rng.nextFloat() * s * 0.155f
                    if (sy < mouthY + 13f && sy > mouthY - 11f && kotlin.math.abs(sx - cx) < lipW * 1.1f) continue
                    p.color = Color.argb(46, 42, 36, 34)
                    c.drawCircle(sx, sy, 0.9f + rng.nextFloat() * 0.9f, p)
                }
            } else {
                // Subtle chin highlight & tiny cyber-beauty mark for Free Fire heroine polish
                p.shader = RadialGradient(
                    cx, s * 0.72f, 16f,
                    Color.argb(56, 255, 252, 248),
                    Color.argb(0, 255, 252, 248),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(cx, s * 0.72f, 16f, p)
                p.shader = null
                p.color = Color.argb(155, 62, 44, 42)
                c.drawCircle(cx + s * 0.044f, eyeY + s * 0.042f, 2.2f, p)
            }

            // 7. Subtle Jawline / Chin-Underneath Ambient Occlusion
            p.shader = LinearGradient(
                0f, s * 0.78f, 0f, s * 0.92f,
                Color.argb(0, 88, 76, 72),
                Color.argb(72, 88, 76, 72),
                Shader.TileMode.CLAMP
            )
            c.drawRect(cx - s * 0.13f, s * 0.78f, cx + s * 0.13f, s * 0.92f, p)
            p.shader = null

            return bmp
        }

        /**
         * 1024x1024 Ghost-style Matte Tactical Skull Half-Mask Texture.
         * U = 0.0..1.0 wraps from left cheek (-X) across nose bridge (0.5) to right cheek (+X).
         * V = 0.0 (upper nose bridge) -> 1.0 (chin / neck hem).
         */
        private fun createSkullMaskBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(8801)

            // Matte charcoal neoprene fabric base
            c.drawColor(Color.rgb(24, 26, 30))
            p.strokeWidth = 2f
            for (y in 0 until s step 8) {
                p.color = if ((y / 8) % 2 == 0) Color.argb(18, 255, 255, 255) else Color.argb(24, 0, 0, 0)
                c.drawLine(0f, y.toFloat(), s.toFloat(), y.toFloat(), p)
            }

            val cx = s * 0.50f
            // Distressed chalk-white skeletal maxilla & cheekbones
            p.style = Paint.Style.FILL
            p.color = Color.rgb(232, 232, 226)

            // Cheekbone zygomatic arches sweeping left & right
            for (side in intArrayOf(-1, 1)) {
                val cheek = Path().apply {
                    moveTo(cx + side * s * 0.04f, s * 0.24f)
                    cubicTo(cx + side * s * 0.18f, s * 0.16f, cx + side * s * 0.34f, s * 0.22f, cx + side * s * 0.42f, s * 0.40f)
                    cubicTo(cx + side * s * 0.34f, s * 0.56f, cx + side * s * 0.26f, s * 0.62f, cx + side * s * 0.18f, s * 0.54f)
                    cubicTo(cx + side * s * 0.14f, s * 0.44f, cx + side * s * 0.08f, s * 0.40f, cx + side * s * 0.04f, s * 0.36f)
                    close()
                }
                c.drawPath(cheek, p)

                // Lower jaw mandible ramus
                val jaw = Path().apply {
                    moveTo(cx + side * s * 0.16f, s * 0.68f)
                    cubicTo(cx + side * s * 0.26f, s * 0.72f, cx + side * s * 0.34f, s * 0.62f, cx + side * s * 0.39f, s * 0.52f)
                    lineTo(cx + side * s * 0.41f, s * 0.68f)
                    cubicTo(cx + side * s * 0.32f, s * 0.84f, cx + side * s * 0.18f, s * 0.90f, cx + side * s * 0.04f, s * 0.88f)
                    lineTo(cx + side * s * 0.04f, s * 0.76f)
                    close()
                }
                c.drawPath(jaw, p)
            }

            // Upper & lower skeletal teeth grin
            val toothCount = 8
            val teethSpan = s * 0.30f
            val startX = cx - teethSpan * 0.5f
            val toothW = teethSpan / toothCount
            for (i in 0 until toothCount) {
                val tx = startX + i * toothW + 4f
                val distCenter = kotlin.math.abs((i + 0.5f) / toothCount - 0.5f)
                val upperH = s * (0.14f - distCenter * 0.06f)
                val lowerH = s * (0.12f - distCenter * 0.05f)
                p.color = Color.rgb(236, 234, 224)
                c.drawRoundRect(RectF(tx, s * 0.44f, tx + toothW - 8f, s * 0.44f + upperH), 10f, 10f, p)
                c.drawRoundRect(RectF(tx + 1f, s * 0.61f, tx + toothW - 9f, s * 0.61f + lowerH), 10f, 10f, p)
            }

            // Inverted dark nasal cavity at nose bridge
            p.color = Color.rgb(18, 20, 24)
            val nasal = Path().apply {
                moveTo(cx, s * 0.14f)
                lineTo(cx + s * 0.048f, s * 0.36f)
                lineTo(cx, s * 0.33f)
                lineTo(cx - s * 0.048f, s * 0.36f)
                close()
            }
            c.drawPath(nasal, p)

            // Gritty tactical screen-print wear scratches
            for (i in 0 until 950) {
                val gx = rng.nextFloat() * s
                val gy = rng.nextFloat() * s
                p.color = Color.argb(80, 22, 24, 28)
                c.drawCircle(gx, gy, 1.5f + rng.nextFloat() * 4.5f, p)
            }
            return bmp
        }

        /**
         * 1024x1024 Street-Tactical Jacket / Combat Shirt Atlas:
         * Clean athletic V-taper seam panels, carbon-weave shoulder yoke, matte waterproof center zip,
         * and subtle ripstop weave (neutral light value so any hero jacket color looks vibrant!).
         */
        private fun createShirtBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(3003)

            c.drawColor(Color.rgb(214, 218, 222))

            // Fine athletic ripstop micro-grid
            p.strokeWidth = 1.4f
            for (i in 0 until s step 16) {
                p.color = Color.argb(18, 0, 0, 0)
                c.drawLine(0f, i.toFloat(), s.toFloat(), i.toFloat(), p)
                c.drawLine(i.toFloat(), 0f, i.toFloat(), s.toFloat(), p)
            }

            // Reinforced dark-tech shoulder yoke panel at top
            p.style = Paint.Style.FILL
            p.color = Color.rgb(156, 162, 170)
            c.drawRect(0f, 0f, s.toFloat(), s * 0.22f, p)
            p.strokeWidth = 3f
            p.color = Color.rgb(92, 98, 108)
            c.drawLine(0f, s * 0.22f, s.toFloat(), s * 0.22f, p)

            // Diagonal athletic V-taper tailoring seams on front (u ~ 0.25) & back (u ~ 0.75)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 4f
            p.color = Color.argb(120, 74, 80, 88)
            for (centerU in floatArrayOf(0.25f, 0.75f)) {
                val cx = s * centerU
                c.drawLine(cx - s * 0.14f, s * 0.22f, cx - s * 0.08f, s * 0.96f, p)
                c.drawLine(cx + s * 0.14f, s * 0.22f, cx + s * 0.08f, s * 0.96f, p)
            }

            // Waterproof front center zipper & storm placket
            val frontX = s * 0.25f
            p.style = Paint.Style.FILL
            p.color = Color.rgb(74, 78, 86)
            c.drawRect(frontX - 6f, 0f, frontX + 6f, s.toFloat(), p)
            p.color = Color.rgb(190, 196, 206)
            for (zy in 18 until s step 14) {
                c.drawRect(frontX - 3f, zy.toFloat(), frontX + 3f, zy + 5f, p)
            }

            // Angled chest tech pockets with taped zippers
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            p.color = Color.rgb(66, 70, 78)
            c.drawLine(frontX - 108f, s * 0.36f, frontX - 32f, s * 0.42f, p)
            c.drawLine(frontX + 108f, s * 0.36f, frontX + 32f, s * 0.42f, p)

            // Subtle fabric drape depth along torso sides
            p.style = Paint.Style.FILL
            for (fold in 0 until 14) {
                val fx = rng.nextFloat() * s
                val fy = s * 0.26f + rng.nextFloat() * s * 0.65f
                p.shader = LinearGradient(
                    fx - 18f, fy, fx + 18f, fy + 70f,
                    intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(26, 0, 0, 0), Color.argb(18, 255, 255, 255), Color.argb(0, 0, 0, 0)),
                    floatArrayOf(0f, 0.35f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawOval(RectF(fx - 26f, fy - 12f, fx + 26f, fy + 80f), p)
                p.shader = null
            }
            return bmp
        }

        /**
         * 1024x1024 Sleek Carbon-Cordura Plate Carrier Texture (Laser-cut MOLLE + hex ballistic weave).
         */
        private fun createVestBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)

            c.drawColor(Color.rgb(174, 178, 184))

            // Fine ballistic hex / weave grain
            p.strokeWidth = 2f
            for (y in 0 until s step 10) {
                p.color = if ((y / 10) % 2 == 0) Color.argb(24, 0, 0, 0) else Color.argb(16, 255, 255, 255)
                c.drawLine(0f, y.toFloat(), s.toFloat(), y.toFloat(), p)
            }

            // Laser-cut modern tactical MOLLE slots (clean PUBG/Modern Warfare aesthetic)
            p.style = Paint.Style.FILL
            for (row in 0 until 7) {
                val ry = 180f + row * 102f
                p.color = Color.rgb(148, 152, 158)
                c.drawRect(44f, ry, s - 44f, ry + 48f, p)
                p.color = Color.rgb(52, 56, 62)
                for (col in 0 until 7) {
                    val cx = 76f + col * 126f
                    c.drawRoundRect(RectF(cx, ry + 12f, cx + 82f, ry + 34f), 8f, 8f, p)
                }
            }

            // Upper chest hook-and-loop patch strip + chamfered armor border
            p.color = Color.rgb(92, 96, 104)
            c.drawRoundRect(RectF(260f, 52f, s - 260f, 140f), 10f, 10f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 10f
            p.color = Color.rgb(66, 70, 76)
            c.drawRect(14f, 14f, s - 14f, s - 14f, p)
            return bmp
        }

        /**
         * 1024x1024 Slim Tactical Cargo / Techwear Pants Texture.
         */
        private fun createPantsBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(5005)

            c.drawColor(Color.rgb(200, 204, 210))

            // Fine diagonal twill weave
            p.strokeWidth = 1.6f
            p.color = Color.argb(18, 0, 0, 0)
            for (i in -s until s * 2 step 16) {
                c.drawLine(i.toFloat(), 0f, (i + s).toFloat(), s.toFloat(), p)
            }

            // Sculpted side cargo pocket flaps & articulated knee pleats
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            p.color = Color.rgb(96, 100, 108)
            c.drawRoundRect(RectF(72f, 260f, 380f, 590f), 14f, 14f, p)
            c.drawRoundRect(RectF(s - 380f, 260f, s - 72f, 590f), 14f, 14f, p)

            p.style = Paint.Style.FILL
            p.color = Color.rgb(144, 148, 154)
            c.drawRoundRect(RectF(140f, 650f, s - 140f, 830f), 20f, 20f, p)

            // Crisp tactical knee flex ribs
            p.strokeWidth = 3f
            p.color = Color.rgb(86, 90, 96)
            for (k in 0 until 4) {
                val ky = 685f + k * 34f
                c.drawLine(176f, ky, s - 176f, ky, p)
            }

            // Subtle scuff dust near lower cuff
            for (i in 0 until 260) {
                p.color = Color.argb(20, 118, 110, 96)
                c.drawCircle(rng.nextFloat() * s, s * 0.78f + rng.nextFloat() * s * 0.22f, 6f + rng.nextFloat() * 14f, p)
            }
            return bmp
        }

        /**
         * 1024x1024 Lace-Up Tactical Combat Boot Texture (grain leather, speed-hooks, crisscross laces & lug sole).
         */
        private fun createBootBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(7011)

            // Matte pebble-grain leather base
            c.drawColor(Color.rgb(154, 152, 150))
            for (i in 0 until 2200) {
                val gx = rng.nextFloat() * s
                val gy = rng.nextFloat() * s
                p.color = if (rng.nextBoolean()) Color.argb(26, 0, 0, 0) else Color.argb(20, 255, 255, 255)
                c.drawCircle(gx, gy, 2.2f + rng.nextFloat() * 3.5f, p)
            }

            // Stitched ankle leather collar & double welt seam
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            p.color = Color.rgb(78, 76, 74)
            c.drawLine(0f, s * 0.16f, s.toFloat(), s * 0.16f, p)
            c.drawLine(0f, s * 0.78f, s.toFloat(), s * 0.78f, p)

            // Front lace tongue & crisscross speed-lace system (centered at u = 0.25)
            val laceX = s * 0.25f
            p.style = Paint.Style.FILL
            p.color = Color.rgb(86, 86, 90)
            c.drawRect(laceX - 58f, s * 0.10f, laceX + 58f, s * 0.76f, p)

            p.style = Paint.Style.STROKE
            p.strokeWidth = 10f
            p.strokeCap = Paint.Cap.ROUND
            p.color = Color.rgb(218, 214, 206)
            for (i in 0 until 6) {
                val y0 = s * 0.16f + i * 94f
                val y1 = y0 + 82f
                c.drawLine(laceX - 44f, y0, laceX + 44f, y1, p)
                c.drawLine(laceX + 44f, y0, laceX - 44f, y1, p)
            }

            // Metallic speed-hook eyelets
            p.style = Paint.Style.FILL
            p.color = Color.rgb(210, 216, 224)
            for (i in 0 until 7) {
                val ey = s * 0.16f + i * 94f
                c.drawCircle(laceX - 50f, ey, 9f, p)
                c.drawCircle(laceX + 50f, ey, 9f, p)
            }

            // Heavy rubber lug sole band at bottom
            p.color = Color.rgb(52, 52, 56)
            c.drawRect(0f, s * 0.80f, s.toFloat(), s.toFloat(), p)
            return bmp
        }

        /**
         * 1024x1024 Brushed Gunmetal & Titanium Armor Wear Texture.
         */
        private fun createMetalWearBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(6006)

            c.drawColor(Color.rgb(196, 200, 206))
            p.strokeWidth = 2f
            for (i in 0 until 480) {
                val y = rng.nextFloat() * s
                p.color = if (rng.nextBoolean()) Color.argb(26, 255, 255, 255) else Color.argb(28, 0, 0, 0)
                c.drawLine(0f, y, s.toFloat(), y + (rng.nextFloat() - 0.5f) * 8f, p)
            }
            for (i in 0 until 70) {
                val sx = rng.nextFloat() * s
                val sy = rng.nextFloat() * s
                p.color = Color.argb(90, 240, 246, 255)
                p.strokeWidth = 1.8f
                c.drawLine(sx, sy, sx + (rng.nextFloat() - 0.5f) * 70f, sy + (rng.nextFloat() - 0.5f) * 32f, p)
            }
            return bmp
        }

        /**
         * 1024x1024 Silky Multi-Strand Hero Hair Atlas (neutral bright base for rich HairColor tinting!).
         * Vertical strands run root (v = 0) to feathered tip (v = 1) with natural dark root occlusion
         * and crisp glossy anisotropic sheen variation.
         */
        private fun createHairBitmap(): Bitmap {
            val s = 1024
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val rng = Random(9099)

            // Root-to-tip tonal depth gradient (neutral gray/white so ANY hair color looks vivid)
            p.shader = LinearGradient(
                0f, 0f, 0f, s.toFloat(),
                intArrayOf(
                    Color.rgb(138, 138, 144),
                    Color.rgb(218, 218, 222),
                    Color.rgb(246, 246, 250),
                    Color.rgb(196, 196, 202),
                    Color.rgb(162, 162, 168)
                ),
                floatArrayOf(0f, 0.24f, 0.52f, 0.80f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
            p.shader = null

            // Clumped silky hair locks
            p.style = Paint.Style.STROKE
            for (clump in 0 until 64) {
                val x = (clump + 0.5f) * (s / 64f)
                p.strokeWidth = 10f + rng.nextFloat() * 10f
                p.color = if (clump % 2 == 0) Color.argb(46, 20, 20, 24) else Color.argb(42, 255, 255, 255)
                val wave = (rng.nextFloat() - 0.5f) * 26f
                val path = Path().apply {
                    moveTo(x, 0f)
                    cubicTo(x + wave, s * 0.35f, x - wave * 0.7f, s * 0.70f, x + wave * 0.3f, s.toFloat())
                }
                c.drawPath(path, p)
            }

            // High-frequency crisp individual hair fibers
            for (i in 0 until 1200) {
                val x = rng.nextFloat() * s
                val lean = (rng.nextFloat() - 0.5f) * 22f
                p.strokeWidth = 1.2f + rng.nextFloat() * 2.2f
                p.color = when (i % 3) {
                    0 -> Color.argb(82, 18, 18, 22)
                    1 -> Color.argb(72, 255, 255, 255)
                    else -> Color.argb(48, 86, 86, 92)
                }
                c.drawLine(x, 0f, x + lean, s.toFloat(), p)
            }
            return bmp
        }
    }
}
