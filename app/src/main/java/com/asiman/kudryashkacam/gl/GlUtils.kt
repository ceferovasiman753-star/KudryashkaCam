package com.asiman.kudryashkacam.gl

import android.opengl.GLES30
import android.opengl.GLUtils as AndroidGlUtils
import com.asiman.kudryashkacam.data.FilterParams
import com.asiman.kudryashkacam.lut.Lut3DData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

object GlUtils {
    fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) throw RuntimeException("glCreateShader failed")
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw RuntimeException("GLSL compile error: $log")
        }
        return shader
    }

    fun linkProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw RuntimeException("GLSL link error: $log")
        }
        return program
    }

    /**
     * Uploads a 3D LUT as an 8-bit RGB texture. Channel values are clamped to [0,1].
     * Data order must be red fastest, then green, then blue.
     */
    fun uploadLutTexture(lut: Lut3DData): Int {
        val size = lut.size
        val expected = size * size * size * 3
        if (lut.data.size < expected) throw IllegalArgumentException("LUT data is smaller than ${size}^3 x 3")
        val bytes = ByteArray(expected)
        val scale = size.toFloat() // only for readability of the conversion below
        for (i in 0 until expected) {
            val v = (lut.data[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            bytes[i] = v.toByte()
        }
        val buffer = ByteBuffer.allocateDirect(expected).order(ByteOrder.nativeOrder())
        buffer.put(bytes).position(0)
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, id)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8,
            size, size, size, 0,
            GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, buffer
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
        if (scale < 0f) throw IllegalStateException()
        return id
    }

    fun deleteTexture(id: Int) {
        if (id != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(id), 0)
        }
    }

    fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(data)
            position(0)
        }
}

/** Cached uniform locations for one linked GLSL program. */
class Uniforms(private val program: Int) {
    private val cache = HashMap<String, Int>()

    private fun loc(name: String): Int = cache.getOrPut(name) { GLES30.glGetUniformLocation(program, name) }

    fun f(name: String, value: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform1f(l, value)
    }

    fun i(name: String, value: Int) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform1i(l, value)
    }

    fun v2(name: String, x: Float, y: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform2f(l, x, y)
    }

    fun v3(name: String, x: Float, y: Float, z: Float) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniform3f(l, x, y, z)
    }

    fun mat4(name: String, value: FloatArray) {
        val l = loc(name)
        if (l >= 0) GLES30.glUniformMatrix4fv(l, 1, false, value, 0)
    }
}

/**
 * Uploads a 2D texture from a bitmap. No mipmaps are generated.
 */
fun uploadBitmapTexture(bitmap: android.graphics.Bitmap): Int {
    val ids = IntArray(1)
    GLES30.glGenTextures(1, ids, 0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    AndroidGlUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    return ids[0]
}

/** Applies filter and LUT uniforms shared by both shader variants. */
fun bindGradeUniforms(u: Uniforms, filter: FilterParams, lut: Lut3DData?, lutTexture: Int, lutStrength: Float, sharpenBoost: Float) {
    u.v3("uFilterTone", filter.temperature, filter.tint, filter.saturation)
    u.v3("uFilterContrast", filter.contrast, filter.fade, (filter.sharpen + sharpenBoost).coerceIn(0f, 1.5f))
    u.v3("uFilterShadow", filter.shadowsLift, filter.highlightsRoll, filter.vignette)
    u.f("uGrain", filter.grain)
    if (lut != null && lutTexture != 0 && lutStrength > 0.001f) {
        u.f("uHasLut", 1f)
        u.f("uLutStrength", lutStrength.coerceIn(0f, 1f))
        u.f("uLutSize", lut.size.toFloat())
        u.v3("uLutDomainMin", lut.domainMin[0], lut.domainMin[1], lut.domainMin[2])
        u.v3("uLutDomainMax", lut.domainMax[0], lut.domainMax[1], lut.domainMax[2])
        u.i("uLut", 1)
    } else {
        u.f("uHasLut", 0f)
        u.f("uLutStrength", 0f)
        u.f("uLutSize", 2f)
        u.v3("uLutDomainMin", 0f, 0f, 0f)
        u.v3("uLutDomainMax", 1f, 1f, 1f)
        u.i("uLut", 1)
    }
}
