package com.asiman.kudryashkacam.gl

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import com.asiman.kudryashkacam.data.FilterParams
import com.asiman.kudryashkacam.lut.Lut3DData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

data class ImageRenderRequest(
    val source: Bitmap,
    val cropWidthFraction: Float = 1f,
    val cropHeightFraction: Float = 1f,
    val outputWidth: Int = 0,
    val outputHeight: Int = 0,
    val filter: FilterParams = FilterParams(),
    val lut: Lut3DData? = null,
    val lutStrength: Float = 0f,
    val sharpenBoost: Float = 0f,
    val portraitPreview: Boolean = false
)

/**
 * Off-screen OpenGL ES 3.0 renderer. Renders a still photo through the same GLSL
 * filter/LUT/sharpen pipeline as the viewfinder and returns an ARGB_8888 bitmap.
 * Safe to call from a background thread; every call owns its own EGL context.
 */
object GlImageProcessor {

    fun process(request: ImageRenderRequest): Bitmap {
        val src = if (request.source.config == Bitmap.Config.ARGB_8888) request.source else {
            request.source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val sw = src.width
        val sh = src.height
        if (sw <= 0 || sh <= 0) throw IllegalArgumentException("Пустое изображение")
        val cropW = request.cropWidthFraction.coerceIn(0.005f, 1f)
        val cropH = request.cropHeightFraction.coerceIn(0.005f, 1f)
        val outW = if (request.outputWidth > 0) request.outputWidth else max(1, (sw * cropW).toInt())
        val outH = if (request.outputHeight > 0) request.outputHeight else max(1, (sh * cropH).toInt())

        val egl = EglOffscreen()
        var program = 0
        var vao = 0
        var vbo = 0
        var srcTex = 0
        var lutTex = 0
        var fbo = 0
        var outTex = 0
        try {
            egl.makeCurrent()
            val maxTex = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTex, 0)
            if (outW > maxTex[0] || outH > maxTex[0] || sw > maxTex[0] || sh > maxTex[0]) {
                throw IllegalStateException("Размер ${sw}×$sh → ${outW}×$outH превышает лимит GPU ${maxTex[0]} px")
            }

            program = GlUtils.linkProgram(GlShaders.VERTEX_SHADER, GlShaders.IMAGE_FRAGMENT_SHADER)
            val uniforms = Uniforms(program)

            // Vertex layout: bottom-left, bottom-right, top-left, top-right.
            // Bitmap row 0 is the top row, so texture V is flipped for the image path.
            val vertices = floatArrayOf(
                -1f, -1f, 0f, 1f,
                1f, -1f, 1f, 1f,
                -1f, 1f, 0f, 0f,
                1f, 1f, 1f, 0f
            )
            val ids = IntArray(1)
            GLES30.glGenVertexArrays(1, ids, 0)
            vao = ids[0]
            GLES30.glGenBuffers(1, ids, 0)
            vbo = ids[0]
            GLES30.glBindVertexArray(vao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER, vertices.size * 4,
                GlUtils.createFloatBuffer(vertices), GLES30.GL_STATIC_DRAW
            )
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
            GLES30.glBindVertexArray(0)

            srcTex = uploadBitmapTexture(src)
            lutTex = if (request.lut != null) GlUtils.uploadLutTexture(request.lut) else 0

            GLES30.glGenFramebuffers(1, ids, 0)
            fbo = ids[0]
            GLES30.glGenTextures(1, ids, 0)
            outTex = ids[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, outTex)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, outW, outH, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D, outTex, 0
            )
            val fbStatus = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            if (fbStatus != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                throw IllegalStateException("Framebuffer error: 0x${Integer.toHexString(fbStatus)}")
            }

            GLES30.glViewport(0, 0, outW, outH)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glUseProgram(program)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTex)
            uniforms.i("uTex", 0)
            if (lutTex != 0) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)
            }

            uniforms.v2("uUvScale", cropW, cropH)
            uniforms.v2("uTexel", cropW / sw, cropH / sh)
            uniforms.f("uPeaking", 0f)
            uniforms.f("uMirror", 0f)
            uniforms.f("uPortrait", if (request.portraitPreview) 1f else 0f)
            uniforms.f("uAspect", outW.toFloat() / outH.toFloat())
            uniforms.f("uSeed", 0.37f)
            bindGradeUniforms(
                uniforms, request.filter, request.lut, lutTex,
                request.lutStrength, request.sharpenBoost
            )

            GLES30.glBindVertexArray(vao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glBindVertexArray(0)
            GLES30.glFinish()

            val byteCount = outW * outH * 4
            val buffer = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, outW, outH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
            buffer.position(0)
            val bytes = ByteArray(byteCount)
            buffer.get(bytes)

            val pixels = IntArray(outW * outH)
            for (y in 0 until outH) {
                val srcRow = outH - 1 - y
                val srcBase = srcRow * outW * 4
                val dstBase = y * outW
                for (x in 0 until outW) {
                    val i = srcBase + x * 4
                    val r = bytes[i].toInt() and 0xFF
                    val g = bytes[i + 1].toInt() and 0xFF
                    val b = bytes[i + 2].toInt() and 0xFF
                    val a = bytes[i + 3].toInt() and 0xFF
                    pixels[dstBase + x] = Color.argb(if (a == 0) 255 else a, r, g, b)
                }
            }
            val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            result.setPixels(pixels, 0, outW, 0, 0, outW, outH)
            return result
        } finally {
            runCatching { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0) }
            if (fbo != 0) runCatching { GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0) }
            if (outTex != 0) GlUtils.deleteTexture(outTex)
            if (srcTex != 0) GlUtils.deleteTexture(srcTex)
            if (lutTex != 0) GlUtils.deleteTexture(lutTex)
            if (vbo != 0) runCatching { GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0) }
            if (vao != 0) runCatching { GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0) }
            if (program != 0) runCatching { GLES30.glDeleteProgram(program) }
            egl.release()
        }
    }
}

/** Minimal headless EGL 3.0 context backed by a 1x1 pbuffer. */
private class EglOffscreen {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var config: EGLConfig? = null
    private var initialized = false

    init {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) throw IllegalStateException("EGL display недоступен")
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            throw IllegalStateException("eglInitialize failed 0x${Integer.toHexString(EGL14.eglGetError())}")
        }
        initialized = true
        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, num, 0) || num[0] == 0) {
            throw IllegalStateException("Устройство не поддерживает EGL OpenGL ES 3.0")
        }
        config = configs[0]
        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE
        )
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
        if (context == EGL14.EGL_NO_CONTEXT) {
            throw IllegalStateException("eglCreateContext(ES3) failed 0x${Integer.toHexString(EGL14.eglGetError())}")
        }
        val surfaceAttribs = intArrayOf(
            EGL14.EGL_WIDTH, 1,
            EGL14.EGL_HEIGHT, 1,
            EGL14.EGL_NONE
        )
        surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttribs, 0)
        if (surface == EGL14.EGL_NO_SURFACE) {
            throw IllegalStateException("eglCreatePbufferSurface failed 0x${Integer.toHexString(EGL14.eglGetError())}")
        }
    }

    fun makeCurrent() {
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            throw IllegalStateException("eglMakeCurrent failed 0x${Integer.toHexString(EGL14.eglGetError())}")
        }
    }

    fun release() {
        runCatching {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            if (initialized) EGL14.eglTerminate(display)
        }
        surface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    companion object {
        private const val EGL_OPENGL_ES3_BIT = 0x40
    }
}
