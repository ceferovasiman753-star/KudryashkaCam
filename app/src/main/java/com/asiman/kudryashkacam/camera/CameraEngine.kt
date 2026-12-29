package com.asiman.kudryashkacam.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.PointF
import android.hardware.camera2.CameraCharacteristics
import android.os.SystemClock
import android.util.Rational
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MeteringPointFactory
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import android.util.Range
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.asiman.kudryashkacam.data.AppSettings
import com.asiman.kudryashkacam.data.AspectOption
import com.asiman.kudryashkacam.data.CameraFacing
import com.asiman.kudryashkacam.data.CaptureMode
import com.asiman.kudryashkacam.data.Filters
import com.asiman.kudryashkacam.data.FlashMode
import com.asiman.kudryashkacam.data.PhotoProfile
import com.asiman.kudryashkacam.gl.GlCameraPreview
import com.asiman.kudryashkacam.gl.PreviewRenderState
import com.asiman.kudryashkacam.lut.Lut3DData
import com.asiman.kudryashkacam.media.LiveClip
import com.asiman.kudryashkacam.media.LivePhotoExporter
import com.asiman.kudryashkacam.media.LivePhotoRingBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalCamera2Interop::class)
class CameraEngine(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    val glPreview: GlCameraPreview
) {
    enum class LensChoice { WIDE, ULTRAWIDE }

    data class CameraCapabilities(
        val bound: Boolean = false,
        val rawSupported: Boolean = false,
        val ultraWideAvailable: Boolean = false,
        val supportsHalfX: Boolean = false,
        val minZoom: Float = 1f,
        val maxZoom: Float = 1f,
        val maxPhysicalZoom: Float = 1f,
        val evMin: Float = 0f,
        val evMax: Float = 0f,
        val evStep: Float = 0.5f,
        val liveAvailable: Boolean = false,
        val selectedLens: LensChoice = LensChoice.WIDE,
        val displayZoom: Float = 1f,
        val digitalZoom: Float = 1f,
        val videoFpsFallback: Boolean = false,
        val note: String? = null
    )

    data class ZoomMapping(val cameraZoom: Float, val digitalZoom: Float, val displayZoom: Float)

    data class BurstCaptureResult(
        val jpegFiles: List<File>,
        val rawFiles: List<File>,
        val usedHdr: Boolean,
        val usedNightStack: Boolean,
        val exposuresEv: List<Float>
    )

    sealed interface VideoEvent {
        data class Saved(val file: File, val durationMs: Long) : VideoEvent
        data class Failed(val message: String) : VideoEvent
    }

    private data class BindKey(
        val mode: CaptureMode,
        val facing: CameraFacing,
        val aspect: AspectOption,
        val photoProfile: PhotoProfile,
        val videoResolution: com.asiman.kudryashkacam.data.VideoResolution,
        val videoFps: Int,
        val videoBitrateMbps: Int,
        val videoStabilization: Boolean,
        val liveRequested: Boolean,
        val lens: LensChoice
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val ring = LivePhotoRingBuffer(context, scope)
    private val bindMutex = Mutex()

    private val _caps = MutableStateFlow(CameraCapabilities(supportsHalfX = true))
    val caps: StateFlow<CameraCapabilities> = _caps
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording
    private val _recordingStartedAt = MutableStateFlow(0L)
    val recordingStartedAt: StateFlow<Long> = _recordingStartedAt
    val videoEvents = MutableSharedFlow<VideoEvent>(extraBufferCapacity = 8)

    private var latestSettings = AppSettings()
    private var latestLutData: Lut3DData? = null
    private var latestLutId: String? = null

    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var liveVideoCapture: VideoCapture<Recorder>? = null
    private var camera: Camera? = null
    private var camera2Control: Camera2CameraControl? = null
    private var zoomObserver: Observer<ZoomState>? = null

    private var defaultBackInfo: androidx.camera.core.CameraInfo? = null
    private var defaultFrontInfo: androidx.camera.core.CameraInfo? = null
    private var ultraWideInfo: androidx.camera.core.CameraInfo? = null
    private var ultraWideSelector: CameraSelector? = null
    private var wideMinHint = 1f
    private var wideSupportsHalf = false
    private var ultraWideAvailable = false

    private var isStarted = false
    private var isBound = false
    private var boundKey: BindKey? = null
    private var boundLens: LensChoice = LensChoice.WIDE
    private var bindJob: Job? = null
    private var bindRequestId = 0
    private var zoomAnimJob: Job? = null

    private var currentDigitalZoom = 1f
    private var currentCameraZoom = 1f
    private var cameraZoomApplied = false
    private var lastExposureIndex: Int? = null
    private var pendingKey: BindKey? = null

    private var recordingObj: Recording? = null
    private var videoOutFile: File? = null

    // ---------------------------------------------------------------------
    // Public lifecycle / configuration
    // ---------------------------------------------------------------------

    fun start(settings: AppSettings, lutData: Lut3DData?) {
        isStarted = true
        configure(settings, lutData, force = true)
    }

    fun stop() {
        isStarted = false
        bindRequestId++
        bindJob?.cancel()
        bindJob = null
        pendingKey = null
        cameraZoomApplied = false
        lastExposureIndex = null
        zoomAnimJob?.cancel()
        ring.stop()
        stopVideoRecording()
        detachZoomObserver()
        runCatching { provider?.unbindAll() }
        imageCapture = null
        preview = null
        videoCapture = null
        liveVideoCapture = null
        camera = null
        camera2Control = null
        isBound = false
        boundKey = null
        _caps.value = _caps.value.copy(bound = false, liveAvailable = false)
    }

    fun release() {
        stop()
        scope.cancel()
        glPreview.shutdown()
    }

    fun configure(settings: AppSettings, lutData: Lut3DData?, force: Boolean = false) {
        latestSettings = settings
        latestLutId = settings.lutId
        latestLutData = if (lutData != null && lutData.id == settings.lutId) lutData else null
        if (!isStarted) return

        val requestedLens = desiredLens(settings)
        val key = BindKey(
            mode = settings.mode,
            facing = settings.facing,
            aspect = settings.aspect,
            photoProfile = settings.photoProfile,
            videoResolution = settings.videoResolution,
            videoFps = settings.videoFps,
            videoBitrateMbps = settings.videoBitrateMbps,
            videoStabilization = settings.videoStabilization,
            liveRequested = settings.livePhoto && settings.mode != CaptureMode.VIDEO,
            lens = requestedLens
        )
        if (force || !isBound || key != boundKey) {
            // Never restart a bind that is already running for the same configuration.
            // Each restart unbinds and reopens the camera, which stalls the preview.
            val inFlight = !force && bindJob?.isActive == true && pendingKey == key
            if (!inFlight) scheduleBind(settings, requestedLens, key)
        } else {
            applyControls(settings)
            applyZoom(settings.zoom, animate = false)
            syncRing(settings)
            pushRenderState(settings)
        }
    }

    // ---------------------------------------------------------------------
    // Camera discovery / binding
    // ---------------------------------------------------------------------

    private suspend fun ensureProvider(): ProcessCameraProvider {
        provider?.let { return it }
        val p = ProcessCameraProvider.getInstance(context).await()
        provider = p
        discoverCameras(p)
        return p
    }

    private fun discoverCameras(p: ProcessCameraProvider) {
        val infos = p.availableCameraInfos
        defaultBackInfo = runCatching { CameraSelector.DEFAULT_BACK_CAMERA.filter(infos).firstOrNull() }.getOrNull()
        defaultFrontInfo = runCatching { CameraSelector.DEFAULT_FRONT_CAMERA.filter(infos).firstOrNull() }.getOrNull()
        wideMinHint = defaultBackInfo?.zoomState?.value?.minZoomRatio ?: 1f
        wideSupportsHalf = wideMinHint <= 0.55f

        val back = defaultBackInfo
        if (back == null) {
            ultraWideInfo = null
            ultraWideSelector = null
            ultraWideAvailable = false
            return
        }
        val wideId = cameraIdOf(back)
        val wideFocal = focalMin(back)
        val candidates = infos.filter { info ->
            info.lensFacing == CameraSelector.LENS_FACING_BACK && cameraIdOf(info) != wideId
        }
        ultraWideInfo = candidates
            .filter { info ->
                val f = focalMin(info)
                f > 0f && (wideFocal <= 0f || f < wideFocal * 0.78f)
            }
            .minByOrNull { focalMin(it).takeIf { f -> f > 0f } ?: Float.MAX_VALUE }
        val uw = ultraWideInfo
        if (uw != null) {
            val uwId = cameraIdOf(uw)
            ultraWideSelector = CameraSelector.Builder().addCameraFilter { list ->
                list.filter { cameraIdOf(it) == uwId }
            }.build()
            ultraWideAvailable = true
        } else {
            ultraWideSelector = null
            ultraWideAvailable = false
        }
    }

    private fun cameraIdOf(info: androidx.camera.core.CameraInfo): String =
        runCatching { Camera2CameraInfo.from(info).cameraId }.getOrDefault("")

    private fun focalMin(info: androidx.camera.core.CameraInfo): Float =
        runCatching {
            Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.minOrNull() ?: 0f
        }.getOrDefault(0f)

    private fun exposureRange(info: androidx.camera.core.CameraInfo): Triple<Float, Float, Float> {
        val range = runCatching {
            Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        }.getOrNull() ?: return Triple(0f, 0f, 0.5f)
        val step = runCatching {
            Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
                ?.toFloat() ?: 0f
        }.getOrNull()?.takeIf { it > 0.001f } ?: 0.5f
        return Triple(range.lower * step, range.upper * step, step)
    }

    private fun rawSupported(info: androidx.camera.core.CameraInfo): Boolean {
        return runCatching {
            ImageCapture.getImageCaptureCapabilities(info)
                .supportedOutputFormats
                .contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
        }.getOrDefault(false)
    }

    private fun desiredLens(settings: AppSettings): LensChoice {
        if (settings.facing != CameraFacing.BACK) return LensChoice.WIDE
        return if (settings.zoom < 0.999f && !wideSupportsHalf && ultraWideAvailable) LensChoice.ULTRAWIDE else LensChoice.WIDE
    }

    private fun scheduleBind(settings: AppSettings, lens: LensChoice, key: BindKey) {
        pendingKey = key
        bindRequestId++
        val request = bindRequestId
        bindJob?.cancel()
        bindJob = scope.launch {
            bindMutex.withLock {
                if (request != bindRequestId) return@withLock
                try {
                    bindInternal(request, settings, lens)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (request == bindRequestId) pendingKey = null
                    isBound = false
                    boundKey = null
                    camera = null
                    camera2Control = null
                    imageCapture = null
                    videoCapture = null
                    liveVideoCapture = null
                    ring.stop()
                    _caps.value = _caps.value.copy(
                        bound = false,
                        liveAvailable = false,
                        note = "Камера недоступна: ${e.message ?: e.javaClass.simpleName}"
                    )
                }
            }
        }
    }

    private suspend fun bindInternal(request: Int, settingsAtRequest: AppSettings, requestedLens: LensChoice) {
        val p = ensureProvider()
        if (request != bindRequestId) return
        val settings = latestSettings
        val facing = settings.facing

        if (recordingObj != null) {
            runCatching { recordingObj?.stop() }
            recordingObj = null
            videoOutFile = null
            _isRecording.value = false
            _recordingStartedAt.value = 0L
        }
        ring.stop()
        detachZoomObserver()
        runCatching { p.unbindAll() }
        isBound = false
        cameraZoomApplied = false
        lastExposureIndex = null
        currentCameraZoom = 1f
        preview = null
        imageCapture = null
        videoCapture = null
        liveVideoCapture = null
        camera = null
        camera2Control = null

        val baseInfo = when (facing) {
            CameraFacing.BACK -> defaultBackInfo ?: throw IllegalStateException("Задняя камера не найдена")
            CameraFacing.FRONT -> defaultFrontInfo ?: throw IllegalStateException("Фронтальная камера не найдена")
        }
        var lens = requestedLens
        if (lens == LensChoice.ULTRAWIDE && (ultraWideSelector == null || ultraWideInfo == null)) lens = LensChoice.WIDE
        val selectedInfo = if (lens == LensChoice.ULTRAWIDE) ultraWideInfo!! else baseInfo
        val selector: CameraSelector = when {
            facing == CameraFacing.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
            lens == LensChoice.ULTRAWIDE -> ultraWideSelector ?: CameraSelector.DEFAULT_BACK_CAMERA
            else -> CameraSelector.DEFAULT_BACK_CAMERA
        }

        val rawOk = rawSupported(selectedInfo)
        val previewStabSupported = runCatching { Preview.getPreviewCapabilities(selectedInfo).isStabilizationSupported }.getOrDefault(false)
        val previewBuilder = Preview.Builder()
            .setTargetRotation(Surface.ROTATION_0)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(Size(1440, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .build()
            )
        if (settings.videoStabilization && previewStabSupported) {
            previewBuilder.setPreviewStabilizationEnabled(true)
        }
        val prev = previewBuilder.build()
        prev.setSurfaceProvider(mainExecutor, glPreview)

        val imgBuilder = ImageCapture.Builder()
            .setTargetRotation(Surface.ROTATION_0)
            .setCaptureMode(if (settings.photoProfile == PhotoProfile.STANDARD) ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY else ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(98)
            .setResolutionSelector(captureResolutionSelector(settings.photoProfile, settings.aspect))
        if (settings.photoProfile == PhotoProfile.RAW && rawOk) {
            imgBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
        }
        val img = imgBuilder.build()

        val videoMode = settings.mode == CaptureMode.VIDEO
        val liveRequested = settings.livePhoto && !videoMode
        var liveCapture: VideoCapture<Recorder>? = null
        var liveAvailable = false
        var fpsFallback = false
        var boundCamera: Camera

        if (videoMode) {
            fun buildVideo(fps: Int): VideoCapture<Recorder> {
                val qualitySelector = QualitySelector.from(
                    settings.videoResolution.quality,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)
                )
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .setTargetVideoEncodingBitRate((settings.videoBitrateMbps * 1_000_000).coerceAtLeast(1_000_000))
                    .setAspectRatio(AspectRatio.RATIO_16_9)
                    .build()
                val vb = VideoCapture.Builder(recorder)
                    .setTargetRotation(Surface.ROTATION_0)
                if (settings.videoStabilization) {
                    runCatching { vb.setVideoStabilizationEnabled(true) }
                }
                if (fps > 30) {
                    vb.setTargetFrameRate(Range(fps, fps))
                }
                return vb.build()
            }

            var vc = buildVideo(settings.videoFps)
            boundCamera = try {
                p.bindToLifecycle(lifecycleOwner, selector, prev, vc)
            } catch (e: Exception) {
                if (settings.videoFps > 30) {
                    fpsFallback = true
                    runCatching { p.unbindAll() }
                    vc = buildVideo(30)
                    p.bindToLifecycle(lifecycleOwner, selector, prev, vc)
                } else {
                    throw e
                }
            }
            videoCapture = vc
        } else if (liveRequested) {
            val lq = QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
            val lr = Recorder.Builder()
                .setQualitySelector(lq)
                .setAspectRatio(AspectRatio.RATIO_16_9)
                .build()
            val lvc = VideoCapture.Builder(lr)
                .setTargetRotation(Surface.ROTATION_0)
                .build()
            val cam3 = runCatching {
                p.bindToLifecycle(lifecycleOwner, selector, prev, img, lvc)
            }.getOrNull()
            if (cam3 != null) {
                boundCamera = cam3
                liveCapture = lvc
                liveAvailable = true
            } else {
                runCatching { p.unbindAll() }
                boundCamera = p.bindToLifecycle(lifecycleOwner, selector, prev, img)
                liveAvailable = false
            }
        } else {
            boundCamera = p.bindToLifecycle(lifecycleOwner, selector, prev, img)
        }

        if (request != bindRequestId) {
            runCatching { p.unbindAll() }
            return
        }

        camera = boundCamera
        preview = prev
        imageCapture = img
        liveVideoCapture = liveCapture
        camera2Control = runCatching { Camera2CameraControl.from(boundCamera.cameraControl) }.getOrNull()
        boundKey = BindKey(
            mode = settings.mode,
            facing = settings.facing,
            aspect = settings.aspect,
            photoProfile = settings.photoProfile,
            videoResolution = settings.videoResolution,
            videoFps = settings.videoFps,
            videoBitrateMbps = settings.videoBitrateMbps,
            videoStabilization = settings.videoStabilization,
            liveRequested = liveRequested,
            lens = lens
        )
        boundLens = lens
        isBound = true
        pendingKey = null

        val zs0 = runCatching { boundCamera.cameraInfo.zoomState.value }.getOrNull()
        val ev = exposureRange(selectedInfo)
        val visibleFacing = facing
        val supportsHalf = visibleFacing == CameraFacing.BACK && (wideSupportsHalf || ultraWideAvailable)
        _caps.value = CameraCapabilities(
            bound = true,
            rawSupported = rawOk,
            ultraWideAvailable = ultraWideAvailable,
            supportsHalfX = supportsHalf,
            minZoom = zs0?.minZoomRatio ?: 1f,
            maxZoom = zs0?.maxZoomRatio ?: 1f,
            maxPhysicalZoom = min(10f, zs0?.maxZoomRatio ?: 1f),
            evMin = ev.first,
            evMax = ev.second,
            evStep = ev.third,
            liveAvailable = liveAvailable,
            selectedLens = lens,
            displayZoom = settings.zoom,
            digitalZoom = 1f,
            videoFpsFallback = fpsFallback,
            note = when {
                settings.photoProfile == PhotoProfile.RAW && !rawOk -> "RAW не поддерживается этой камерой — сохранение в JPEG"
                liveRequested && !liveAvailable -> "LIVE недоступен в связке Preview+ImageCapture+VideoCapture на этом устройстве"
                fpsFallback -> "60 fps не поддерживается — выбрано 30 fps"
                else -> null
            }
        )

        val observer = Observer<ZoomState> { state ->
            if (state == null || !isBound) return@Observer
            if (latestSettings.facing == CameraFacing.BACK && boundLens == LensChoice.WIDE && state.minZoomRatio <= 0.55f) {
                wideSupportsHalf = true
            }
            val cap = _caps.value
            val rangeChanged = abs(state.minZoomRatio - cap.minZoom) > 1e-4f ||
                abs(state.maxZoomRatio - cap.maxZoom) > 1e-4f
            // A zoom change caused by our own setZoomRatio() call must not send another
            // camera request; otherwise the observer and the camera spin in a loop that
            // floods the main thread and stalls the preview stream.
            if (!rangeChanged) return@Observer
            val half = latestSettings.facing == CameraFacing.BACK && (wideSupportsHalf || ultraWideAvailable || state.minZoomRatio <= 0.55f)
            val updated = cap.copy(
                minZoom = state.minZoomRatio,
                maxZoom = state.maxZoomRatio,
                maxPhysicalZoom = min(10f, state.maxZoomRatio),
                supportsHalfX = half
            )
            _caps.value = updated
            applyZoom(latestSettings.zoom, animate = false)
            pushRenderState(latestSettings)
        }
        zoomObserver = observer
        runCatching { boundCamera.cameraInfo.zoomState.observeForever(observer) }

        applyControls(latestSettings)
        applyZoom(latestSettings.zoom, animate = false)
        syncRing(latestSettings)
        pushRenderState(latestSettings)
        // Camera info might have arrived through the observer; update once more with fresh hints.
        refreshCapsHint()
    }

    private fun refreshCapsHint() {
        if (!isBound) return
        val cap = _caps.value
        val lens = boundLens
        val supportsHalf = latestSettings.facing == CameraFacing.BACK && (wideSupportsHalf || ultraWideAvailable)
        _caps.value = cap.copy(supportsHalfX = supportsHalf, selectedLens = lens, bound = true)
    }

    private fun captureResolutionSelector(profile: PhotoProfile, aspect: AspectOption): ResolutionSelector {
        val aspectStrategy = if (aspect == AspectOption.RATIO_16_9) {
            AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        } else {
            AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        }
        val strategy = when (profile) {
            PhotoProfile.STANDARD -> ResolutionStrategy(
                Size(1920, 2560),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
            )
            PhotoProfile.HIGH, PhotoProfile.RAW -> ResolutionStrategy(
                if (aspect == AspectOption.RATIO_16_9) Size(2160, 3840) else Size(3000, 4000),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
            )
            PhotoProfile.MAX -> ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
        }
        val allowed = if (profile == PhotoProfile.STANDARD) {
            ResolutionSelector.PREFER_CAPTURE_RATE_OVER_HIGHER_RESOLUTION
        } else {
            ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE
        }
        return ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .setResolutionStrategy(strategy)
            .setAllowedResolutionMode(allowed)
            .build()
    }

    private fun detachZoomObserver() {
        val obs = zoomObserver ?: return
        runCatching { camera?.cameraInfo?.zoomState?.removeObserver(obs) }
        zoomObserver = null
    }

    // ---------------------------------------------------------------------
    // Zoom 0.5x … 150x
    // ---------------------------------------------------------------------

    fun computeZoomMapping(target: Float, cap: CameraCapabilities, lens: LensChoice): ZoomMapping {
        val t = target.coerceIn(0.5f, 150f)
        if (latestSettings.facing == CameraFacing.FRONT || !cap.supportsHalfX) {
            val tt = t.coerceAtLeast(1f)
            val camMax = cap.maxPhysicalZoom.coerceAtLeast(1f)
            val camMin = cap.minZoom.coerceAtLeast(1f).coerceAtMost(camMax)
            val camZ = tt.coerceIn(camMin, camMax)
            return ZoomMapping(camZ, if (tt > camZ) tt / camZ else 1f, tt)
        }
        if (lens == LensChoice.ULTRAWIDE) {
            val camMax = min(2f, cap.maxPhysicalZoom.coerceAtLeast(1f))
            val camMin = cap.minZoom.coerceIn(1f, camMax)
            val camZ = (t / 0.5f).coerceIn(camMin, camMax)
            return ZoomMapping(camZ, 1f, (camZ * 0.5f).coerceIn(0.5f, 1f))
        }
        val camMax = cap.maxPhysicalZoom.coerceAtLeast(1f)
        val lowerMin = if (cap.minZoom < 0.999f && t < 1f) cap.minZoom.coerceAtLeast(0.5f) else 1f
        val camZ = t.coerceIn(lowerMin.coerceAtMost(camMax), camMax)
        val dig = if (t > camZ) t / camZ else 1f
        return ZoomMapping(camZ, dig, if (t < 1f) camZ else t)
    }

    private fun applyZoom(target: Float, animate: Boolean) {
        if (!isBound) {
            val cap = _caps.value
            val adj = adjustedDisplayZoom(target, cap)
            currentDigitalZoom = if (adj > cap.maxPhysicalZoom.coerceAtLeast(1f)) adj / cap.maxPhysicalZoom.coerceAtLeast(1f) else 1f
            _caps.value = cap.copy(displayZoom = adj, digitalZoom = currentDigitalZoom)
            return
        }
        val cap = _caps.value
        val map = computeZoomMapping(target, cap, boundLens)
        val cam = camera ?: return
        val zoomDelta = abs(map.cameraZoom - currentCameraZoom)
        if (!cameraZoomApplied || zoomDelta > 0.002f * maxOf(1f, currentCameraZoom)) {
            cameraZoomApplied = true
            currentCameraZoom = map.cameraZoom
            runCatching { cam.cameraControl.setZoomRatio(map.cameraZoom) }
        }
        zoomAnimJob?.cancel()
        val fromDigital = currentDigitalZoom
        val toDigital = map.digitalZoom.coerceAtLeast(1f)
        val displayTo = map.displayZoom
        if (animate && abs(toDigital - fromDigital) > 0.015f) {
            zoomAnimJob = scope.launch {
                val start = SystemClock.uptimeMillis()
                val duration = 240f
                val ratio = toDigital / fromDigital
                while (isActive) {
                    val t = ((SystemClock.uptimeMillis() - start) / duration).coerceIn(0f, 1f)
                    val eased = t * t * (3f - 2f * t)
                    currentDigitalZoom = fromDigital * ratio.pow(eased)
                    pushRenderState(latestSettings)
                    if (t >= 1f) break
                    delay(16L)
                }
                currentDigitalZoom = toDigital
                _caps.value = _caps.value.copy(displayZoom = displayTo, digitalZoom = toDigital)
                pushRenderState(latestSettings)
            }
        } else {
            currentDigitalZoom = toDigital
            _caps.value = _caps.value.copy(displayZoom = displayTo, digitalZoom = toDigital)
            pushRenderState(latestSettings)
        }
    }

    /** Immediate smooth zoom for interactive gestures. Lens switches are handled by [configure]. */
    fun setZoom(target: Float) {
        val clamped = target.coerceIn(0.5f, 150f)
        latestSettings = latestSettings.copy(zoom = clamped)
        applyZoom(clamped, animate = true)
    }

    private fun adjustedDisplayZoom(target: Float, cap: CameraCapabilities): Float {
        val minAllowed = if (latestSettings.facing == CameraFacing.BACK && cap.supportsHalfX) 0.5f else 1f
        return target.coerceIn(minAllowed, 150f)
    }

    // ---------------------------------------------------------------------
    // Controls: flash, exposure, focus
    // ---------------------------------------------------------------------

    private fun applyControls(settings: AppSettings) {
        val cam = camera ?: return
        val ic = imageCapture
        if (settings.flashMode == FlashMode.TORCH && settings.facing == CameraFacing.BACK) {
            runCatching { cam.cameraControl.enableTorch(true) }
            runCatching { ic?.flashMode = ImageCapture.FLASH_MODE_OFF }
        } else {
            runCatching { cam.cameraControl.enableTorch(false) }
            val mode = when (settings.flashMode) {
                FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
                FlashMode.ON -> if (settings.facing == CameraFacing.BACK) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                else -> ImageCapture.FLASH_MODE_OFF
            }
            runCatching { ic?.flashMode = mode }
        }
        val c2 = camera2Control
        if (c2 != null) {
            val cap = _caps.value
            val idx = exposureIndex(settings.exposureComp, cap)
            // Send the AE compensation only when it really changes. A repeated session
            // update makes CameraX repost its zoom state on every configure() call.
            if (lastExposureIndex != idx) {
                lastExposureIndex = idx
                scope.launch {
                    runCatching {
                        c2.setCaptureRequestOptions(
                            CaptureRequestOptions.Builder()
                                .setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, idx)
                                .build()
                        ).await()
                    }
                }
            }
        }
    }

    private fun exposureIndex(ev: Float, cap: CameraCapabilities): Int {
        val step = cap.evStep.coerceAtLeast(0.05f)
        val minIdx = (cap.evMin / step).roundToInt()
        val maxIdx = (cap.evMax / step).roundToInt()
        return (ev / step).roundToInt().coerceIn(minIdx, maxIdx)
    }

    private suspend fun applyExposureIndex(index: Int) {
        val c2 = camera2Control ?: return
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, index)
            .build()
        lastExposureIndex = index
        runCatching { c2.setCaptureRequestOptions(options).await() }
    }

    /**
     * Tap-to-focus and tap-to-meter. [nx]/[ny] are normalized coordinates inside the
     * visible preview (0..1). The method maps them through aspect crop and digital zoom
     * back to the camera frame, then starts AF+AE metering at that point.
     */
    fun focusAt(nx: Float, ny: Float, viewAspect: Float): Boolean {
        val cam = camera ?: return false
        val srcAspect = 3f / 4f // Preview is bound with a 4:3 selector.
        val cropX: Float
        val cropY: Float
        if (srcAspect > viewAspect) {
            cropX = viewAspect / srcAspect
            cropY = 1f
        } else {
            cropX = 1f
            cropY = srcAspect / viewAspect
        }
        val dz = currentDigitalZoom.coerceAtLeast(1f)
        val sx = (0.5f + (nx.coerceIn(0f, 1f) - 0.5f) * cropX / dz).coerceIn(0f, 1f)
        val sy = (0.5f + (ny.coerceIn(0f, 1f) - 0.5f) * cropY / dz).coerceIn(0f, 1f)
        return runCatching {
            val factory = NormalizedMeteringPointFactory()
            val point = factory.createPoint(sx, sy, 0.12f)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
            true
        }.getOrDefault(false)
    }

    // ---------------------------------------------------------------------
    // Still capture (single, HDR bracket, night stack, RAW+JPEG)
    // ---------------------------------------------------------------------

    /**
     * Captures one or more frames into [workDir]. All frames finish before this returns.
     * The caller owns the returned files and must delete them after processing.
     */
    suspend fun captureBurst(settings: AppSettings, workDir: File): BurstCaptureResult {
        val ic = imageCapture ?: throw IllegalStateException("Камера ещё не готова")
        if (!isBound) throw IllegalStateException("Камера ещё не готова")
        workDir.mkdirs()
        val cap = _caps.value
        val rawMode = settings.photoProfile == PhotoProfile.RAW && cap.rawSupported
        val baseIndex = exposureIndex(settings.exposureComp, cap)
        val step = cap.evStep.coerceAtLeast(0.05f)

        val indexes = ArrayList<Int>()
        val evs = ArrayList<Float>()
        if (!rawMode && (settings.hdr || settings.nightStack)) {
            if (settings.hdr) {
                val lo = exposureIndex(-1.5f, cap)
                val mid = baseIndex
                val hi = exposureIndex(1.5f, cap)
                indexes.add(lo); evs.add(lo * step)
                indexes.add(mid); evs.add(mid * step)
                indexes.add(hi); evs.add(hi * step)
                if (settings.nightStack) {
                    val extra = (settings.nightFrames - 3).coerceIn(0, 3)
                    repeat(extra) {
                        indexes.add(mid); evs.add(mid * step)
                    }
                }
                if (indexes.distinct().size == 1) {
                    indexes.clear(); evs.clear()
                    indexes.add(mid); evs.add(mid * step)
                }
            } else {
                val n = settings.nightFrames.coerceIn(3, 7)
                repeat(n) {
                    indexes.add(baseIndex); evs.add(baseIndex * step)
                }
            }
        } else {
            indexes.add(baseIndex); evs.add(baseIndex * step)
        }

        val jpegFiles = ArrayList<File>()
        val rawFiles = ArrayList<File>()
        val stamp = System.currentTimeMillis()
        var previous = -999
        try {
            for ((i, exposureIdx) in indexes.withIndex()) {
                if (exposureIdx != previous) {
                    applyExposureIndex(exposureIdx)
                    if (previous != -999) delay(140L)
                    previous = exposureIdx
                } else {
                    delay(70L)
                }
                val jpeg = File(workDir, "frame_${stamp}_${i}.jpg")
                val raw = if (rawMode) File(workDir, "frame_${stamp}_${i}.dng") else null
                try {
                    takePictureToFile(ic, jpeg, raw)
                    if (jpeg.isFile && jpeg.length() > 0L) {
                        jpegFiles.add(jpeg)
                        if (raw != null && raw.isFile && raw.length() > 0L) rawFiles.add(raw)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    jpeg.delete()
                    raw?.delete()
                    if (jpegFiles.isEmpty()) throw e
                    // Burst partially failed: use frames already captured.
                    break
                }
            }
        } finally {
            if (previous != -999 && previous != baseIndex) {
                applyExposureIndex(baseIndex)
            }
        }
        if (jpegFiles.isEmpty()) throw IllegalStateException("Не удалось получить ни одного кадра")
        val usedHdr = settings.hdr && !rawMode && indexes.distinct().size > 1
        val usedNight = settings.nightStack && !rawMode && indexes.size > 1
        return BurstCaptureResult(jpegFiles, rawFiles, usedHdr, usedNight, evs)
    }

    private suspend fun takePictureToFile(ic: ImageCapture, jpegFile: File, rawFile: File?) {
        runCatching { jpegFile.delete() }
        rawFile?.let { runCatching { it.delete() } }
        suspendCancellableCoroutine<Unit> { cont ->
            if (rawFile != null) {
                val rawOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()
                val jpegOptions = ImageCapture.OutputFileOptions.Builder(jpegFile).build()
                val callback = object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (cont.isActive && jpegFile.isFile && jpegFile.length() > 0L && rawFile.isFile && rawFile.length() > 0L) {
                            cont.resume(Unit)
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resumeWithException(exception)
                    }
                }
                runCatching { ic.takePicture(rawOptions, jpegOptions, mainExecutor, callback) }
                    .onFailure { if (cont.isActive) cont.resumeWithException(it) }
            } else {
                val options = ImageCapture.OutputFileOptions.Builder(jpegFile).build()
                val callback = object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resumeWithException(exception)
                    }
                }
                runCatching { ic.takePicture(options, mainExecutor, callback) }
                    .onFailure { if (cont.isActive) cont.resumeWithException(it) }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Live Photo
    // ---------------------------------------------------------------------

    private fun syncRing(settings: AppSettings) {
        val shouldRun = isBound && settings.mode != CaptureMode.VIDEO && settings.livePhoto && liveVideoCapture != null
        val live = liveVideoCapture
        if (shouldRun && live != null) {
            if (!ring.isRunning) {
                ring.startCapture(live)
            }
        } else {
            ring.stop()
        }
    }

    fun requestLiveClip(): CompletableDeferred<LiveClip?>? {
        if (!ring.isRunning) return null
        return ring.requestClip()
    }

    fun isLiveRingRunning(): Boolean = ring.isRunning

    // ---------------------------------------------------------------------
    // Video recording
    // ---------------------------------------------------------------------

    fun startVideoRecording() {
        if (recordingObj != null) return
        val vc = videoCapture
        if (vc == null) {
            videoEvents.tryEmit(VideoEvent.Failed("Видеозапись не готова: камера ещё не настроена"))
            return
        }
        val dir = File(context.cacheDir, "video_capture").apply { mkdirs() }
        val file = File(dir, "VID_${System.currentTimeMillis()}.mp4")
        val options = FileOutputOptions.Builder(file).build()
        val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        runCatching {
            val pending = vc.output.prepareRecording(context, options).apply {
                if (hasAudio) withAudioEnabled()
            }
            pending.start(mainExecutor) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    onVideoFinalized(event, file)
                }
            }
        }.onSuccess { rec ->
            recordingObj = rec
            videoOutFile = file
            _recordingStartedAt.value = SystemClock.elapsedRealtime()
            _isRecording.value = true
        }.onFailure { e ->
            file.delete()
            videoEvents.tryEmit(VideoEvent.Failed("Не удалось начать запись: ${e.message ?: "ошибка"}"))
        }
    }

    fun stopVideoRecording() {
        val rec = recordingObj ?: return
        // Keep recordingObj until Finalize arrives; block duplicate stop calls with null.
        recordingObj = null
        runCatching { rec.stop() }
    }

    private fun onVideoFinalized(event: VideoRecordEvent.Finalize, file: File) {
        recordingObj = null
        _isRecording.value = false
        _recordingStartedAt.value = 0L
        if (event.hasError() || !file.isFile || file.length() < 1024L) {
            file.delete()
            val cause = event.cause?.message ?: "код ${event.error}"
            videoEvents.tryEmit(VideoEvent.Failed("Запись видео не удалась: $cause"))
        } else {
            videoEvents.tryEmit(VideoEvent.Saved(file, LivePhotoExporter.probeDurationMs(file)))
        }
    }

    // ---------------------------------------------------------------------
    // Renderer state
    // ---------------------------------------------------------------------

    private fun pushRenderState(settings: AppSettings) {
        val activeLut = latestLutData?.takeIf { it.id == settings.lutId }
        val filter = Filters.byId(settings.filterId).params
        glPreview.updateRenderState(
            PreviewRenderState(
                filter = filter,
                lut = activeLut,
                lutStrength = settings.lutStrength / 100f,
                digitalZoom = currentDigitalZoom.coerceAtLeast(1f),
                focusPeaking = settings.focusPeaking,
                portraitPreview = settings.mode == CaptureMode.PORTRAIT,
                frameSeed = 0.37f
            )
        )
    }

    @SuppressLint("RestrictedApi")
    private class NormalizedMeteringPointFactory : MeteringPointFactory() {
        public override fun convertPoint(x: Float, y: Float): PointF = PointF(x, y)
    }
}
