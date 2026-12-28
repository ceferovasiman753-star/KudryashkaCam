package com.asiman.kudryashkacam.media

import android.content.Context
import android.graphics.Bitmap
import com.asiman.kudryashkacam.camera.CameraEngine
import com.asiman.kudryashkacam.data.AiEnhanceMode
import com.asiman.kudryashkacam.data.AiSettings
import com.asiman.kudryashkacam.data.AppSettings
import com.asiman.kudryashkacam.data.CaptureMode
import com.asiman.kudryashkacam.data.Filters
import com.asiman.kudryashkacam.data.LiveCompanion
import com.asiman.kudryashkacam.data.PhotoFormat
import com.asiman.kudryashkacam.enhance.LocalModelEnhancer
import com.asiman.kudryashkacam.enhance.MultiFrameEnhancer
import com.asiman.kudryashkacam.enhance.PortraitProcessor
import com.asiman.kudryashkacam.gl.GlImageProcessor
import com.asiman.kudryashkacam.gl.ImageRenderRequest
import com.asiman.kudryashkacam.lut.Lut3DData
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Everything that happens between the shutter and a saved file:
 *  - HDR bracket / night stack merge (before LUT)
 *  - superzoom digital crop + local AI model or interpolation
 *  - GLSL filter + 3D LUT + sharpening (same shader as preview)
 *  - portrait bokeh via ML Kit, optional watermark
 *  - format encoding / RAW DNG sidecar
 *  - Live Photo muxing, XMP embedding, hidden motion + metadata + in-app pairing
 */
class PhotoPipeline(
    private val context: Context,
    private val mediaRepo: MediaRepository,
    private val liveStore: LivePhotoStore
) {
    data class Request(
        val burst: CameraEngine.BurstCaptureResult,
        val settings: AppSettings,
        val lut: Lut3DData?,
        val digitalZoomAtCapture: Float,
        val liveClip: CompletableDeferred<LiveClip?>?,
        val liveRequested: Boolean,
        val ai: AiSettings
    )

    data class Result(
        val saved: SavedMedia,
        val liveSaved: Boolean,
        val rawSaved: SavedMedia?,
        val note: String
    )

    suspend fun process(request: Request, onStage: (String) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "capture_work/${System.currentTimeMillis()}").apply { mkdirs() }
        var clip: LiveClip? = null
        try {
            val notes = ArrayList<String>()
            val s = request.settings
            val targetAspect = s.aspect.ratio
            val glInput: Bitmap
            var cropW: Float
            var cropH: Float
            var sharpenBoost = 0f
            var superZoom = false
            var mergedFrames = 0

            onStage("Обработка кадров…")
            val source: Bitmap
            if (request.burst.jpegFiles.size > 1) {
                val mergeHdr = request.burst.usedHdr
                val merged = MultiFrameEnhancer.mergeFiles(request.burst.jpegFiles.map { it.absolutePath }, mergeHdr)
                source = merged.bitmap
                mergedFrames = merged.framesUsed
                notes.add(
                    if (mergeHdr) "HDR-брекетинг: ${merged.framesUsed} кадров, выравнивание по краям"
                    else "Ночной стек: ${merged.framesUsed} кадров, шумоподавление усреднением"
                )
            } else {
                source = BitmapUtils.decodeUpright(request.burst.jpegFiles.first().absolutePath)
                    ?: throw IllegalStateException("Не удалось декодировать снимок")
            }

            val srcAspect = source.width.toFloat() / source.height.toFloat()
            cropW = if (srcAspect > targetAspect) targetAspect / srcAspect else 1f
            cropH = if (srcAspect > targetAspect) 1f else srcAspect / targetAspect
            val digital = request.digitalZoomAtCapture.coerceAtLeast(1f)
            cropW = (cropW / digital).coerceIn(0.004f, 1f)
            cropH = (cropH / digital).coerceIn(0.004f, 1f)

            superZoom = s.zoom > 10.01f
            var interpolatedSuperZoom = false
            if (superZoom) {
                onStage("Сверхзум ${s.zoom.roundToInt()}×: реконструкция…")
                val cw = max(1, (source.width * cropW).roundToInt())
                val ch = max(1, (source.height * cropH).roundToInt())
                val left = ((source.width - cw) / 2).coerceAtLeast(0)
                val top = ((source.height - ch) / 2).coerceAtLeast(0)
                val crop = Bitmap.createBitmap(source, left, top, cw, ch)

                var reconstructed: Bitmap? = null
                val ai = request.ai
                if (ai.localUseForSuperZoom && !ai.localModelPath.isNullOrBlank()) {
                    try {
                        val res = LocalModelEnhancer.enhance(
                            source = crop,
                            modelPath = ai.localModelPath,
                            localEngine = ai.localEngine,
                            mode = AiEnhanceMode.UPSCALE,
                            requestedScale = ai.localScale,
                            tileSize = ai.localTileSize,
                            overlap = ai.localTileOverlap,
                            onProgress = { p -> onStage("AI-реконструкция: ${(p * 100).toInt()}%") }
                        )
                        reconstructed = res.bitmap
                        sharpenBoost = 0.12f
                        notes.add(
                            "Сверхзум ${s.zoom.roundToInt()}×: локальная AI-модель ${res.modelName} (${res.engine}), " +
                                "тайлов ${res.tiles}, выход ${res.outputWidth}×${res.outputHeight}"
                        )
                    } catch (e: Exception) {
                        notes.add("Сверхзум: локальная AI-модель не сработала (${e.message ?: "ошибка"}) — применена интерполяция + резкость")
                    }
                } else {
                    notes.add("Сверхзум >10×: цифровая реконструкция (интерполяция + резкость), локальная AI-модель не выбрана. Физически новые детали не создаются.")
                }
                if (reconstructed == null) {
                    val longEdge = max(crop.width, crop.height)
                    val targetLong = 2048
                    reconstructed = if (longEdge < targetLong) {
                        interpolatedSuperZoom = true
                        val f = targetLong.toFloat() / longEdge
                        BitmapUtils.resample(crop, max(1, (crop.width * f).roundToInt()), max(1, (crop.height * f).roundToInt()))
                    } else {
                        crop.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    sharpenBoost = 0.38f
                }
                if (mergedFrames > 1) {
                    notes.add("Сверхзум: мультикадровый стек обработан на рабочем разрешении до ${max(source.width, source.height)} px")
                }
                glInput = reconstructed
                cropW = 1f
                cropH = 1f
                if (!interpolatedSuperZoom && sharpenBoost > 0.3f) sharpenBoost = 0.18f
            } else {
                glInput = source
            }

            onStage("Фильтр и LUT…")
            val filter = Filters.byId(s.filterId).params
            val activeLut = request.lut?.takeIf { it.id == s.lutId && s.lutStrength > 0 }
            val outW = (glInput.width * cropW).roundToInt().coerceAtLeast(1)
            val outH = (glInput.height * cropH).roundToInt().coerceAtLeast(1)
            var current: Bitmap = GlImageProcessor.process(
                ImageRenderRequest(
                    source = glInput,
                    cropWidthFraction = cropW,
                    cropHeightFraction = cropH,
                    outputWidth = outW,
                    outputHeight = outH,
                    filter = filter,
                    lut = activeLut,
                    lutStrength = s.lutStrength / 100f,
                    sharpenBoost = sharpenBoost,
                    portraitPreview = false
                )
            )
            notes.add(
                when {
                    activeLut != null -> "LUT «${activeLut.name}» ${s.lutStrength}%"
                    else -> "LUT выключен"
                } + " · фильтр ${Filters.byId(s.filterId).name}"
            )

            if (s.mode == CaptureMode.PORTRAIT && s.portraitBokehStrength > 0) {
                onStage("Портретный боке…")
                try {
                    current = PortraitProcessor.applyBokeh(current, s.portraitBokehStrength)
                    notes.add("Портрет: боке ML Kit ${s.portraitBokehStrength}%")
                } catch (e: Exception) {
                    notes.add("Портрет: боке не применено (${e.message ?: "нет субъекта или модель недоступна"})")
                }
            }

            if (s.watermarkEnabled) {
                current = BitmapUtils.applyWatermark(current, s.watermarkCorner)
                notes.add("Водяной знак KudryashkaCam включён")
            }

            if (request.liveRequested && request.liveClip != null) {
                onStage("LIVE: сборка motion-фрагмента…")
                clip = withTimeoutOrNull(8500L) { request.liveClip.await() }
            }

            if (clip != null) {
                val jpeg = BitmapUtils.encode(current, PhotoFormat.JPEG, s.photoQuality)
                val stillFile = File(workDir, "still.jpg").apply { writeBytes(jpeg) }
                val segments = clip.files.sortedBy { it.name }
                val motionFile = File(workDir, "motion.mp4")
                val mux = LivePhotoExporter.concatSegments(segments, motionFile)
                val embeddedFile = File(workDir, "embedded.jpg")
                LivePhotoExporter.buildMotionPhoto(stillFile, motionFile, embeddedFile)

                val stamp = BitmapUtils.timestampName("KUD_LIVE")
                val imageName = "$stamp.jpg"
                val embeddedBytes = embeddedFile.readBytes()
                val saved = mediaRepo.saveImageBytes(embeddedBytes, stamp, "jpg", "image/jpeg")
                val motionUri = mediaRepo.saveHiddenMotion(motionFile, stamp)
                val rawNames = ArrayList<String>()
                request.burst.rawFiles.forEachIndexed { idx, rawFile ->
                    if (rawFile.isFile) {
                        val suffix = if (idx == 0) "" else "_$idx"
                        val rawMedia = mediaRepo.saveImageBytes(rawFile.readBytes(), "$stamp$suffix", "dng", "image/x-adobe-dng", subFolder = "RAW")
                        rawNames.add(rawMedia.displayName)
                    }
                }
                val meta = buildLiveMetadata(stamp, imageName, current.width, current.height, mux, s, activeLut, notes, rawNames, request.burst)
                val metaUri = mediaRepo.saveHiddenMetadata(meta.toString(2).toByteArray(Charsets.UTF_8), stamp)
                liveStore.put(
                    LiveCompanion(
                        imageName = imageName,
                        motionUri = motionUri,
                        metaUri = metaUri,
                        durationMs = mux.durationMs,
                        captureAt = clip.captureAt,
                        width = current.width,
                        height = current.height
                    )
                )
                notes.add(
                    "LIVE: Motion Photo JPEG ${current.width}×${current.height} + motion ${mux.durationMs} мс " +
                        "(${mux.videoSegments} сегм., ${mux.fileSize / 1024} КБ) + JSON-метаданные"
                )
                notes.add("Формат LIVE всегда JPEG (требование Motion Photo); motion и метаданные лежат в скрытой папке .live")
                return@withContext Result(saved, liveSaved = true, rawSaved = null, note = notes.joinToString(" · "))
            }

            if (request.liveRequested) {
                notes.add("LIVE-фрагмент не успел собраться — сохранено обычное фото")
            }

            val base = BitmapUtils.timestampName("KUD")
            var usedFormat = s.photoFormat
            val bytes: ByteArray = try {
                BitmapUtils.encode(current, usedFormat, s.photoQuality)
            } catch (e: Exception) {
                if (usedFormat == PhotoFormat.HEIC) {
                    usedFormat = PhotoFormat.JPEG
                    notes.add("HEIC недоступен — сохранён JPEG")
                    BitmapUtils.encode(current, usedFormat, s.photoQuality)
                } else {
                    throw e
                }
            }
            val saved = mediaRepo.saveImageBytes(bytes, base, usedFormat.extension, usedFormat.mime)
            var rawSaved: SavedMedia? = null
            request.burst.rawFiles.forEachIndexed { idx, rawFile ->
                if (rawFile.isFile) {
                    val suffix = if (idx == 0) "" else "_$idx"
                    val rawMedia = mediaRepo.saveImageBytes(rawFile.readBytes(), "$base$suffix", "dng", "image/x-adobe-dng", subFolder = "RAW")
                    if (idx == 0) rawSaved = rawMedia
                }
            }
            if (rawSaved != null) notes.add("DNG сохранён: ${rawSaved.displayName}")
            notes.add("Сохранено: ${saved.displayName} · ${usedFormat.label} · ${current.width}×${current.height}")
            Result(saved, liveSaved = false, rawSaved = rawSaved, note = notes.joinToString(" · "))
        } finally {
            clip?.cleanup()
            runCatching { workDir.deleteRecursively() }
        }
    }

    private fun buildLiveMetadata(
        stamp: String,
        imageName: String,
        width: Int,
        height: Int,
        mux: LivePhotoExporter.MuxResult,
        s: AppSettings,
        lut: Lut3DData?,
        notes: List<String>,
        rawNames: List<String>,
        burst: CameraEngine.BurstCaptureResult
    ): JSONObject = JSONObject().apply {
        put("schema", "kudryashka.live.v1")
        put("id", stamp)
        put("createdAt", System.currentTimeMillis())
        put("image", imageName)
        put("mime", "image/jpeg")
        put("width", width)
        put("height", height)
        put("embeddedMotionPhoto", true)
        put("motionFile", ".${stamp}_motion.mp4")
        put("motionDurationMs", mux.durationMs)
        put("motionSizeBytes", mux.fileSize)
        put("motionSegments", mux.videoSegments)
        put("motionRotation", mux.videoRotation)
        put("zoom", s.zoom.toDouble())
        put("aspect", s.aspect.label)
        put("filter", s.filterId)
        put("lutId", s.lutId ?: JSONObject.NULL)
        put("lutName", lut?.name ?: JSONObject.NULL)
        put("lutStrength", s.lutStrength)
        put("photoQuality", s.photoQuality)
        put("nightStack", s.nightStack)
        put("hdrBracket", burst.usedHdr)
        put("framesCaptured", burst.jpegFiles.size)
        put("rawSidecars", org.json.JSONArray(rawNames))
        put("notes", notes.joinToString(" · "))
        put("xmp", "GCamera:MicroVideo=1; GCamera:MotionPhoto=1; Container:Directory -> video/mp4 MotionPhoto")
        put("app", "KudryashkaCam")
    }
}
