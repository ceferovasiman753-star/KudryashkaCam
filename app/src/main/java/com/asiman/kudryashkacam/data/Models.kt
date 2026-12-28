package com.asiman.kudryashkacam.data

import android.net.Uri
import androidx.camera.video.Quality

enum class FlashMode(val label: String) {
    OFF("Выкл"),
    AUTO("Авто"),
    ON("Вспышка"),
    TORCH("Фонарь")
}

enum class AspectOption(val label: String, val ratio: Float) {
    RATIO_3_4("3:4", 3f / 4f),
    RATIO_1_1("1:1", 1f),
    RATIO_16_9("16:9", 9f / 16f)
}

enum class GuideStyle(val label: String) {
    OFF("Выкл"),
    GRID("Сетка 3×3"),
    CENTER("Центр"),
    GOLDEN("Золотое сечение")
}

enum class GlassStyle(val label: String, val panelAlpha: Float, val borderAlpha: Float, val blurHint: Float) {
    SOFT("Soft", 0.60f, 0.16f, 0.35f),
    FROST("Frost", 0.74f, 0.24f, 0.65f),
    CRYSTAL("Crystal", 0.48f, 0.34f, 0.90f)
}

enum class WatermarkCorner(val label: String) {
    BOTTOM_LEFT("Снизу слева"),
    BOTTOM_RIGHT("Снизу справа")
}

enum class PhotoProfile(val label: String, val description: String) {
    STANDARD("Standard", "≈5 МП · быстрый захват"),
    HIGH("High", "≈12 МП · баланс детализации"),
    MAX("Max", "Максимум сенсора / Ultra HDR"),
    RAW("RAW", "DNG + JPEG, если поддерживает камера")
}

enum class PhotoFormat(val label: String, val extension: String, val mime: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    HEIC("HEIC", "heic", "image/heic")
}

enum class VideoResolution(val label: String, val quality: Quality, val longEdge: Int) {
    HD("720p", Quality.HD, 1280),
    FHD("1080p", Quality.FHD, 1920),
    UHD("4K", Quality.UHD, 3840)
}

enum class CaptureMode(val label: String) {
    VIDEO("VIDEO"),
    PHOTO("PHOTO"),
    PORTRAIT("PORTRAIT")
}

enum class CameraFacing(val label: String) {
    BACK("Задняя"),
    FRONT("Фронтальная")
}

enum class AiProvider(
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val hint: String
) {
    OPENAI_COMPATIBLE(
        "OpenAI-совместимый",
        "https://api.openai.com/v1",
        "gpt-image-1",
        "POST {baseUrl}/images/edits · ключ в Bearer"
    ),
    STABILITY(
        "Stability AI",
        "https://api.stability.ai",
        "sd3.5-large",
        "Upscale: /upscale/fast или /upscale/conservative|creative · иначе SD3 image-to-image"
    ),
    REPLICATE(
        "Replicate",
        "https://api.replicate.com/v1",
        "nightmareai/real-esrgan",
        "Модель: owner/name или owner/name:version · вход image + prompt"
    ),
    CUSTOM_REST(
        "Свой REST",
        "https://example.com/enhance",
        "my-model",
        "POST multipart: image, model, prompt, mode. Ответ: image / b64_json / data[0].b64_json"
    )
}

enum class AiEnhanceMode(val label: String, val prompt: String) {
    UPSCALE(
        "Апскейл",
        "Upscale this photo. Recover fine detail and texture, keep natural sharpness. Preserve composition, identity, colors and lighting. Do not add or remove objects."
    ),
    DENOISE(
        "Денойз",
        "Denoise this photo. Remove sensor noise and chroma speckles while preserving fine texture, edges, faces and composition. Keep colors and lighting unchanged."
    ),
    RELIGHT(
        "Релайт",
        "Relight this photo with soft natural light and balanced exposure. Preserve composition, identity, objects and all details. Do not change the scene."
    ),
    RETOUCH(
        "Ретушь",
        "Retouch this photo gently: clean temporary skin blemishes, improve clarity and color balance. Preserve identity, facial structure, texture, composition and background. Natural result, no plastic skin."
    )
}

enum class LocalEngine(val label: String) {
    AUTO("Авто по расширению"),
    TFLITE("TFLite (.tflite)"),
    ONNX("ONNX (.onnx)")
}

data class AiSettings(
    val provider: AiProvider = AiProvider.OPENAI_COMPATIBLE,
    val baseUrl: String = AiProvider.OPENAI_COMPATIBLE.defaultBaseUrl,
    val model: String = AiProvider.OPENAI_COMPATIBLE.defaultModel,
    val mode: AiEnhanceMode = AiEnhanceMode.UPSCALE,
    val apiKeys: Map<AiProvider, String> = emptyMap(),
    val localModelPath: String? = null,
    val localModelName: String? = null,
    val localEngine: LocalEngine = LocalEngine.AUTO,
    val localScale: Int = 4,
    val localTileSize: Int = 192,
    val localTileOverlap: Int = 16,
    val localUseForSuperZoom: Boolean = true
) {
    fun apiKey(): String = apiKeys[provider].orEmpty()
}

data class AppSettings(
    val flashMode: FlashMode = FlashMode.OFF,
    val livePhoto: Boolean = false,
    val hdr: Boolean = false,
    val aspect: AspectOption = AspectOption.RATIO_3_4,
    val filterId: String = "clean",
    val lutId: String? = null,
    val lutStrength: Int = 100,
    val glassStyle: GlassStyle = GlassStyle.SOFT,
    val exposureComp: Float = 0f,
    val guides: GuideStyle = GuideStyle.OFF,
    val timerSec: Int = 0,
    val watermarkEnabled: Boolean = false,
    val watermarkCorner: WatermarkCorner = WatermarkCorner.BOTTOM_LEFT,
    val photoProfile: PhotoProfile = PhotoProfile.HIGH,
    val photoFormat: PhotoFormat = PhotoFormat.JPEG,
    val photoQuality: Int = 95,
    val videoResolution: VideoResolution = VideoResolution.FHD,
    val videoFps: Int = 30,
    val videoBitrateMbps: Int = 20,
    val videoStabilization: Boolean = true,
    val levelEnabled: Boolean = true,
    val focusPeaking: Boolean = false,
    val nightStack: Boolean = false,
    val nightFrames: Int = 5,
    val portraitBokehStrength: Int = 65,
    val mode: CaptureMode = CaptureMode.PHOTO,
    val facing: CameraFacing = CameraFacing.BACK,
    val zoom: Float = 1f,
    val ai: AiSettings = AiSettings()
) {
    val isSuperZoom: Boolean get() = zoom > 10.01f
}

data class ShootingPreset(
    val id: String,
    val name: String,
    val builtIn: Boolean = false,
    val lutId: String? = null,
    val lutStrength: Int = 100,
    val aspect: AspectOption = AspectOption.RATIO_3_4,
    val photoProfile: PhotoProfile = PhotoProfile.HIGH,
    val photoFormat: PhotoFormat = PhotoFormat.JPEG,
    val photoQuality: Int = 95,
    val videoResolution: VideoResolution = VideoResolution.FHD,
    val videoFps: Int = 30,
    val videoBitrateMbps: Int = 20,
    val videoStabilization: Boolean = true,
    val glassStyle: GlassStyle = GlassStyle.SOFT,
    val filterId: String = "clean",
    val hdr: Boolean = false,
    val livePhoto: Boolean = false,
    val nightStack: Boolean = false,
    val nightFrames: Int = 5,
    val levelEnabled: Boolean = true,
    val focusPeaking: Boolean = false,
    val timerSec: Int = 0,
    val watermarkEnabled: Boolean = false,
    val portraitBokehStrength: Int = 65,
    val mode: CaptureMode = CaptureMode.PHOTO,
    val zoom: Float = 1f
) {
    companion object {
        fun capture(name: String, s: AppSettings): ShootingPreset = ShootingPreset(
            id = "user_${System.currentTimeMillis()}",
            name = name.trim().ifEmpty { "Пресет" },
            builtIn = false,
            lutId = s.lutId,
            lutStrength = s.lutStrength,
            aspect = s.aspect,
            photoProfile = s.photoProfile,
            photoFormat = s.photoFormat,
            photoQuality = s.photoQuality,
            videoResolution = s.videoResolution,
            videoFps = s.videoFps,
            videoBitrateMbps = s.videoBitrateMbps,
            videoStabilization = s.videoStabilization,
            glassStyle = s.glassStyle,
            filterId = s.filterId,
            hdr = s.hdr,
            livePhoto = s.livePhoto,
            nightStack = s.nightStack,
            nightFrames = s.nightFrames,
            levelEnabled = s.levelEnabled,
            focusPeaking = s.focusPeaking,
            timerSec = s.timerSec,
            watermarkEnabled = s.watermarkEnabled,
            portraitBokehStrength = s.portraitBokehStrength,
            mode = s.mode,
            zoom = s.zoom
        )

        fun builtInPresets(): List<ShootingPreset> = listOf(
            ShootingPreset(
                id = "builtin_night_10x",
                name = "Ночь 10x",
                builtIn = true,
                lutId = "builtin_night",
                lutStrength = 82,
                aspect = AspectOption.RATIO_3_4,
                photoProfile = PhotoProfile.HIGH,
                photoFormat = PhotoFormat.JPEG,
                photoQuality = 97,
                videoResolution = VideoResolution.FHD,
                videoFps = 30,
                videoBitrateMbps = 24,
                videoStabilization = true,
                glassStyle = GlassStyle.FROST,
                filterId = "cool",
                hdr = false,
                livePhoto = false,
                nightStack = true,
                nightFrames = 7,
                levelEnabled = true,
                focusPeaking = true,
                timerSec = 0,
                watermarkEnabled = false,
                portraitBokehStrength = 65,
                mode = CaptureMode.PHOTO,
                zoom = 10f
            ),
            ShootingPreset(
                id = "builtin_portrait_lut",
                name = "Портрет LUT",
                builtIn = true,
                lutId = "builtin_portrait",
                lutStrength = 72,
                aspect = AspectOption.RATIO_3_4,
                photoProfile = PhotoProfile.HIGH,
                photoFormat = PhotoFormat.JPEG,
                photoQuality = 96,
                videoResolution = VideoResolution.FHD,
                videoFps = 30,
                videoBitrateMbps = 20,
                videoStabilization = true,
                glassStyle = GlassStyle.CRYSTAL,
                filterId = "warm",
                hdr = false,
                livePhoto = false,
                nightStack = false,
                nightFrames = 5,
                levelEnabled = false,
                focusPeaking = false,
                timerSec = 0,
                watermarkEnabled = false,
                portraitBokehStrength = 72,
                mode = CaptureMode.PORTRAIT,
                zoom = 2f
            ),
            ShootingPreset(
                id = "builtin_live_film",
                name = "LIVE Плёнка",
                builtIn = true,
                lutId = "builtin_film",
                lutStrength = 90,
                aspect = AspectOption.RATIO_3_4,
                photoProfile = PhotoProfile.HIGH,
                photoFormat = PhotoFormat.JPEG,
                photoQuality = 95,
                videoResolution = VideoResolution.FHD,
                videoFps = 30,
                videoBitrateMbps = 20,
                videoStabilization = true,
                glassStyle = GlassStyle.SOFT,
                filterId = "fade",
                hdr = false,
                livePhoto = true,
                nightStack = false,
                nightFrames = 5,
                levelEnabled = true,
                focusPeaking = false,
                timerSec = 0,
                watermarkEnabled = false,
                portraitBokehStrength = 60,
                mode = CaptureMode.PHOTO,
                zoom = 1f
            )
        )
    }
}

enum class GalleryType { IMAGE, VIDEO }

data class GalleryItem(
    val id: Long,
    val uri: Uri,
    val type: GalleryType,
    val displayName: String,
    val dateTaken: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val mimeType: String,
    val relativePath: String,
    val sizeBytes: Long,
    val motionUri: Uri? = null,
    val motionDurationMs: Long = 0L
) {
    val isLive: Boolean get() = motionUri != null
}

data class LiveCompanion(
    val imageName: String,
    val motionUri: Uri,
    val metaUri: Uri?,
    val durationMs: Long,
    val captureAt: Long,
    val width: Int,
    val height: Int
)
