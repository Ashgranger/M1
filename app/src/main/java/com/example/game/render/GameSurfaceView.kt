package com.example.game.render

import android.content.Context
import android.opengl.GLSurfaceView
import com.example.game.engine.MatchEngine
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * Selects the highest-fidelity OpenGL ES 3.0 framebuffer supported by the GPU:
 * prefers 4x MSAA + 24-bit depth (eliminates jagged edges and road/terrain Z-fighting),
 * gracefully falling back to 2x MSAA -> 0x MSAA + 24-bit depth -> 16-bit depth.
 */
class MsaaEglConfigChooser : GLSurfaceView.EGLConfigChooser {

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val attempts = arrayOf(
            // 1. 4x MSAA + 24-bit depth
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 4,
                EGL10.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR
                EGL10.EGL_NONE
            ),
            // 2. 2x MSAA + 24-bit depth
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 2,
                EGL10.EGL_RENDERABLE_TYPE, 0x0040,
                EGL10.EGL_NONE
            ),
            // 3. 4x MSAA + 24-bit depth (ES2 bit compat for software/emulator EGL)
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 4,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            ),
            // 4. 24-bit depth, no MSAA
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            ),
            // 5. Guaranteed fallback: 16-bit depth
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            )
        )

        val numConfigs = IntArray(1)
        val configs = arrayOfNulls<EGLConfig>(1)
        for (spec in attempts) {
            if (egl.eglChooseConfig(display, spec, configs, 1, numConfigs) && numConfigs[0] > 0) {
                val cfg = configs[0]
                if (cfg != null) return cfg
            }
        }
        throw IllegalStateException("Unable to find a valid OpenGL ES 3.0 EGLConfig")
    }
}

class GameSurfaceView(
    context: Context,
    engine: MatchEngine,
    onRenderError: (Throwable) -> Unit
) : GLSurfaceView(context) {

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(MsaaEglConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(ZoneZeroRenderer(engine, onRenderError))
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}
