package com.asiman.kudryashkacam.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.Surface
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.core.content.ContextCompat
import com.asiman.kudryashkacam.data.FilterParams
import com.asiman.kudryashkacam.gl.GlUtils.deleteTexture
import com.asiman.kudryashkacam.gl.GlUtils.linkProgram
import com.asiman.kudryashkacam.lut.Lut3DData
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max

data class PreviewRenderState(
    val filter: FilterParams = FilterParams(),
    val lut: Lut3DData? = null,
    val lutStrength: Float = 0f,
    val digitalZoom: Float = 1f,
    val focusPeaking: Boolean = false,
    val portraitPreview: Boolean = false,
    val frameSeed: Float = 0.37f
)

/**
 * CameraX Preview surface backed by GLSurfaceView.
 * The camera frame arrives as an external OES texture, is cropped to the selected
 * aspect, digitally zoomed (for superzoom), graded by GLSL, mapped through a 3D LUT,
 * and finally drawn to the screen with optional focus peaking.
 */
class GlCameraPreview(context: Context) : GLSurfaceView(context), GLSurfaceView.Renderer, Preview.SurfaceProvider {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val glReady = AtomicBoolean(false)
    private val shuttingDown = AtomicBoolean(false)

    private var surfaceTexture: SurfaceTexture? = null
    private var providedSurface: Surface? = null
    private var inputTexId = 0
    private var program = 0
    private var uniforms: Uniforms? = null
    private var vao = 0
    private var vbo = 0
    private val texMatrix = FloatArray(16)
    private val stMatrix = FloatArray(16)

    private var frameAvailable = false
    private var hasFrame = false
    private var viewW = 1
    private var viewH = 1

    private var lutTexture = 0
    private var lutKey = "__none__"
    private var uploadedLutId: String? = null

    @Volatile
    private var renderState = PreviewRenderState()

    @Volatile
    private var sourceNaturalW = 1080

    @Volatile
    private var sourceNaturalH = 1920

    @Volatile
    private var sourceAspect = 9f / 16f

    @Volatile
    private var mirror = false

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
        setZOrderMediaOverlay(false)
    }

    fun updateRenderState(state: PreviewRenderState) {
        renderState = state
        requestRender()
    }

    override fun onSurfaceRequested(request: SurfaceRequest) {
        if (shuttingDown.get()) {
            request.willNotProvideSurface()
            return
        }
        val listener = SurfaceRequest.TransformationInfoListener { info ->
            mirror = info.isMirroring
            val res = request.resolution
            val rotated = info.rotationDegrees % 180 != 0
            sourceNaturalW = if (rotated) res.height else res.width
            sourceNaturalH = if (rotated) res.width else res.height
            sourceAspect = sourceNaturalW.toFloat() / sourceNaturalH.toFloat()
            requestRender()
        }
        request.setTransformationInfoListener(mainExecutor, listener)
        queueEvent { provideSurfaceOnGlThread(request) }
    }

    private fun provideSurfaceOnGlThread(request: SurfaceRequest) {
        if (shuttingDown.get()) {
            request.clearTransformationInfoListener()
            request.willNotProvideSurface()
            return
        }
        val res = request.resolution
        runCatching {
            surfaceTexture?.setOnFrameAvailableListener(null)
            surfaceTexture?.release()
        }
        if (inputTexId != 0) {
            deleteTexture(inputTexId)
            inputTexId = 0
        }
        hasFrame = false
        frameAvailable = false

        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        inputTexId = ids[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, inputTexId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        val st = SurfaceTexture(inputTexId)
        st.setDefaultBufferSize(res.width, res.height)
        st.setOnFrameAvailableListener {
            frameAvailable = true
            requestRender()
        }
        surfaceTexture = st
        val surface = Surface(st)
        providedSurface = surface
        request.provideSurface(surface, mainExecutor) {
            runCatching { request.clearTransformationInfoListener() }
            runCatching { surface.release() }
            if (providedSurface === surface) providedSurface = null
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        try {
            program = linkProgram(GlShaders.VERTEX_SHADER, GlShaders.EXTERNAL_FRAGMENT_SHADER)
            uniforms = Uniforms(program)
            val vertices = floatArrayOf(
                -1f, -1f, 0f, 0f,
                1f, -1f, 1f, 0f,
                -1f, 1f, 0f, 1f,
                1f, 1f, 1f, 1f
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
            glReady.set(true)
            lutKey = "__reset__"
        } catch (e: Exception) {
            glReady.set(false)
            android.util.Log.e("KudryashkaGl", "Preview shader setup failed", e)
        }
        requestRender()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = max(1, width)
        viewH = max(1, height)
        GLES30.glViewport(0, 0, viewW, viewH)
        requestRender()
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        if (!glReady.get() || program == 0 || inputTexId == 0 || surfaceTexture == null) return

        if (frameAvailable) {
            try {
                surfaceTexture?.updateTexImage()
                surfaceTexture?.getTransformMatrix(stMatrix)
                System.arraycopy(stMatrix, 0, texMatrix, 0, 16)
                frameAvailable = false
                hasFrame = true
            } catch (_: Exception) {
                // The camera may replace the surface between frames; wait for the next one.
            }
        }
        if (!hasFrame) return

        val state = renderState
        val u = uniforms ?: return
        val key = state.lut?.let { "${it.id}|${it.name}|${it.size}" } ?: "__none__"
        if (state.lut?.id != uploadedLutId) {
            if (lutTexture != 0) deleteTexture(lutTexture)
            lutTexture = 0
            uploadedLutId = state.lut?.id
            if (state.lut != null) {
                lutTexture = runCatching { GlUtils.uploadLutTexture(state.lut) }.getOrDefault(0)
            }
        }
        if (key != lutKey) lutKey = key

        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(program)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, inputTexId)
        u.i("uTex", 0)
        if (lutTexture != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture)
        }

        val viewAspect = viewW.toFloat() / viewH.toFloat()
        val srcAspect = sourceAspect.coerceAtLeast(0.01f)
        var uvScaleX: Float
        var uvScaleY: Float
        if (srcAspect > viewAspect) {
            uvScaleX = viewAspect / srcAspect
            uvScaleY = 1f
        } else {
            uvScaleX = 1f
            uvScaleY = srcAspect / viewAspect
        }
        val dz = state.digitalZoom.coerceAtLeast(1f)
        uvScaleX /= dz
        uvScaleY /= dz

        u.mat4("uTexMatrix", texMatrix)
        u.v2("uUvScale", uvScaleX, uvScaleY)
        u.v2(
            "uTexel",
            uvScaleX / sourceNaturalW.coerceAtLeast(1),
            uvScaleY / sourceNaturalH.coerceAtLeast(1)
        )
        u.f("uPeaking", if (state.focusPeaking) 1f else 0f)
        u.f("uMirror", if (mirror) 1f else 0f)
        u.f("uPortrait", if (state.portraitPreview) 1f else 0f)
        u.f("uAspect", viewAspect)
        u.f("uSeed", state.frameSeed)
        bindGradeUniforms(u, state.filter, state.lut, lutTexture, state.lutStrength, 0f)

        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    /** Stops accepting camera surfaces. Call from the main thread when the screen leaves composition. */
    fun shutdown() {
        if (!shuttingDown.compareAndSet(false, true)) return
        queueEvent {
            runCatching {
                surfaceTexture?.setOnFrameAvailableListener(null)
                surfaceTexture?.release()
            }
            surfaceTexture = null
            runCatching { providedSurface?.release() }
            providedSurface = null
            if (inputTexId != 0) deleteTexture(inputTexId)
            inputTexId = 0
            if (lutTexture != 0) deleteTexture(lutTexture)
            lutTexture = 0
            if (vbo != 0) runCatching { GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0) }
            if (vao != 0) runCatching { GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0) }
            if (program != 0) runCatching { GLES30.glDeleteProgram(program) }
            program = 0
            vao = 0
            vbo = 0
            glReady.set(false)
        }
    }
}
