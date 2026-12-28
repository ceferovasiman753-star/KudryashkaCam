package com.asiman.kudryashkacam.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("kudryashka_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val d = AppSettings()
        val aiDefaults = AiSettings()
        val provider = enum(prefs.getString(KEY_AI_PROVIDER, null), aiDefaults.provider)
        val keysJson = prefs.getString(KEY_AI_KEYS, "{}") ?: "{}"
        val keys = runCatching {
            val obj = JSONObject(keysJson)
            buildMap {
                for (name in obj.keys()) {
                    val p = runCatching { AiProvider.valueOf(name) }.getOrNull()
                    if (p != null) put(p, obj.optString(name))
                }
            }
        }.getOrDefault(emptyMap())

        return AppSettings(
            flashMode = enum(prefs.getString(KEY_FLASH, null), d.flashMode),
            livePhoto = prefs.getBoolean(KEY_LIVE, d.livePhoto),
            hdr = prefs.getBoolean(KEY_HDR, d.hdr),
            aspect = enum(prefs.getString(KEY_ASPECT, null), d.aspect),
            filterId = prefs.getString(KEY_FILTER, d.filterId) ?: d.filterId,
            lutId = prefs.getString(KEY_LUT_ID, d.lutId),
            lutStrength = prefs.getInt(KEY_LUT_STRENGTH, d.lutStrength).coerceIn(0, 100),
            glassStyle = enum(prefs.getString(KEY_GLASS, null), d.glassStyle),
            exposureComp = prefs.getFloat(KEY_EV, d.exposureComp),
            guides = enum(prefs.getString(KEY_GUIDES, null), d.guides),
            timerSec = prefs.getInt(KEY_TIMER, d.timerSec).let { if (it in listOf(0, 3, 10)) it else 0 },
            watermarkEnabled = prefs.getBoolean(KEY_WATERMARK, d.watermarkEnabled),
            watermarkCorner = enum(prefs.getString(KEY_WATERMARK_CORNER, null), d.watermarkCorner),
            photoProfile = enum(prefs.getString(KEY_PHOTO_PROFILE, null), d.photoProfile),
            photoFormat = enum(prefs.getString(KEY_PHOTO_FORMAT, null), d.photoFormat),
            photoQuality = prefs.getInt(KEY_PHOTO_QUALITY, d.photoQuality).coerceIn(70, 100),
            videoResolution = enum(prefs.getString(KEY_VIDEO_RES, null), d.videoResolution),
            videoFps = prefs.getInt(KEY_VIDEO_FPS, d.videoFps).let { if (it in listOf(30, 60)) it else 30 },
            videoBitrateMbps = prefs.getInt(KEY_VIDEO_BITRATE, d.videoBitrateMbps).coerceIn(8, 120),
            videoStabilization = prefs.getBoolean(KEY_VIDEO_STAB, d.videoStabilization),
            levelEnabled = prefs.getBoolean(KEY_LEVEL, d.levelEnabled),
            focusPeaking = prefs.getBoolean(KEY_PEAKING, d.focusPeaking),
            nightStack = prefs.getBoolean(KEY_NIGHT_STACK, d.nightStack),
            nightFrames = prefs.getInt(KEY_NIGHT_FRAMES, d.nightFrames).coerceIn(3, 9),
            portraitBokehStrength = prefs.getInt(KEY_BOKEH, d.portraitBokehStrength).coerceIn(0, 100),
            mode = enum(prefs.getString(KEY_MODE, null), d.mode),
            facing = enum(prefs.getString(KEY_FACING, null), d.facing),
            zoom = prefs.getFloat(KEY_ZOOM, d.zoom).coerceIn(0.5f, 150f),
            ai = AiSettings(
                provider = provider,
                baseUrl = prefs.getString(KEY_AI_BASE, provider.defaultBaseUrl) ?: provider.defaultBaseUrl,
                model = prefs.getString(KEY_AI_MODEL, provider.defaultModel) ?: provider.defaultModel,
                mode = enum(prefs.getString(KEY_AI_MODE, null), aiDefaults.mode),
                apiKeys = keys,
                localModelPath = prefs.getString(KEY_AI_LOCAL_PATH, null),
                localModelName = prefs.getString(KEY_AI_LOCAL_NAME, null),
                localEngine = enum(prefs.getString(KEY_AI_LOCAL_ENGINE, null), aiDefaults.localEngine),
                localScale = prefs.getInt(KEY_AI_LOCAL_SCALE, aiDefaults.localScale).let { if (it in listOf(2, 4)) it else 4 },
                localTileSize = prefs.getInt(KEY_AI_TILE, aiDefaults.localTileSize).coerceIn(64, 512),
                localTileOverlap = prefs.getInt(KEY_AI_OVERLAP, aiDefaults.localTileOverlap).coerceIn(0, 64),
                localUseForSuperZoom = prefs.getBoolean(KEY_AI_SUPERZOOM, aiDefaults.localUseForSuperZoom)
            )
        )
    }

    fun save(s: AppSettings) {
        val keysObj = JSONObject()
        s.ai.apiKeys.forEach { (p, k) -> keysObj.put(p.name, k) }
        prefs.edit()
            .putString(KEY_FLASH, s.flashMode.name)
            .putBoolean(KEY_LIVE, s.livePhoto)
            .putBoolean(KEY_HDR, s.hdr)
            .putString(KEY_ASPECT, s.aspect.name)
            .putString(KEY_FILTER, s.filterId)
            .putString(KEY_LUT_ID, s.lutId)
            .putInt(KEY_LUT_STRENGTH, s.lutStrength)
            .putString(KEY_GLASS, s.glassStyle.name)
            .putFloat(KEY_EV, s.exposureComp)
            .putString(KEY_GUIDES, s.guides.name)
            .putInt(KEY_TIMER, s.timerSec)
            .putBoolean(KEY_WATERMARK, s.watermarkEnabled)
            .putString(KEY_WATERMARK_CORNER, s.watermarkCorner.name)
            .putString(KEY_PHOTO_PROFILE, s.photoProfile.name)
            .putString(KEY_PHOTO_FORMAT, s.photoFormat.name)
            .putInt(KEY_PHOTO_QUALITY, s.photoQuality)
            .putString(KEY_VIDEO_RES, s.videoResolution.name)
            .putInt(KEY_VIDEO_FPS, s.videoFps)
            .putInt(KEY_VIDEO_BITRATE, s.videoBitrateMbps)
            .putBoolean(KEY_VIDEO_STAB, s.videoStabilization)
            .putBoolean(KEY_LEVEL, s.levelEnabled)
            .putBoolean(KEY_PEAKING, s.focusPeaking)
            .putBoolean(KEY_NIGHT_STACK, s.nightStack)
            .putInt(KEY_NIGHT_FRAMES, s.nightFrames)
            .putInt(KEY_BOKEH, s.portraitBokehStrength)
            .putString(KEY_MODE, s.mode.name)
            .putString(KEY_FACING, s.facing.name)
            .putFloat(KEY_ZOOM, s.zoom)
            .putString(KEY_AI_PROVIDER, s.ai.provider.name)
            .putString(KEY_AI_BASE, s.ai.baseUrl)
            .putString(KEY_AI_MODEL, s.ai.model)
            .putString(KEY_AI_MODE, s.ai.mode.name)
            .putString(KEY_AI_KEYS, keysObj.toString())
            .putString(KEY_AI_LOCAL_PATH, s.ai.localModelPath)
            .putString(KEY_AI_LOCAL_NAME, s.ai.localModelName)
            .putString(KEY_AI_LOCAL_ENGINE, s.ai.localEngine.name)
            .putInt(KEY_AI_LOCAL_SCALE, s.ai.localScale)
            .putInt(KEY_AI_TILE, s.ai.localTileSize)
            .putInt(KEY_AI_OVERLAP, s.ai.localTileOverlap)
            .putBoolean(KEY_AI_SUPERZOOM, s.ai.localUseForSuperZoom)
            .apply()
    }

    fun loadUserPresets(): List<ShootingPreset> {
        val raw = prefs.getString(KEY_USER_PRESETS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> presetFromJson(arr.getJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    fun saveUserPresets(list: List<ShootingPreset>) {
        val arr = JSONArray()
        list.forEach { arr.put(presetToJson(it)) }
        prefs.edit().putString(KEY_USER_PRESETS, arr.toString()).apply()
    }

    private fun presetToJson(p: ShootingPreset): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("lutId", p.lutId ?: JSONObject.NULL)
        put("lutStrength", p.lutStrength)
        put("aspect", p.aspect.name)
        put("photoProfile", p.photoProfile.name)
        put("photoFormat", p.photoFormat.name)
        put("photoQuality", p.photoQuality)
        put("videoResolution", p.videoResolution.name)
        put("videoFps", p.videoFps)
        put("videoBitrateMbps", p.videoBitrateMbps)
        put("videoStabilization", p.videoStabilization)
        put("glassStyle", p.glassStyle.name)
        put("filterId", p.filterId)
        put("hdr", p.hdr)
        put("livePhoto", p.livePhoto)
        put("nightStack", p.nightStack)
        put("nightFrames", p.nightFrames)
        put("levelEnabled", p.levelEnabled)
        put("focusPeaking", p.focusPeaking)
        put("timerSec", p.timerSec)
        put("watermarkEnabled", p.watermarkEnabled)
        put("portraitBokehStrength", p.portraitBokehStrength)
        put("mode", p.mode.name)
        put("zoom", p.zoom.toDouble())
    }

    private fun presetFromJson(o: JSONObject): ShootingPreset {
        val d = ShootingPreset(id = o.optString("id"), name = o.optString("name", "Пресет"))
        return ShootingPreset(
            id = d.id,
            name = d.name,
            builtIn = false,
            lutId = if (o.isNull("lutId")) null else o.optString("lutId").takeIf { it.isNotBlank() },
            lutStrength = o.optInt("lutStrength", d.lutStrength).coerceIn(0, 100),
            aspect = enum(o.optString("aspect"), d.aspect),
            photoProfile = enum(o.optString("photoProfile"), d.photoProfile),
            photoFormat = enum(o.optString("photoFormat"), d.photoFormat),
            photoQuality = o.optInt("photoQuality", d.photoQuality).coerceIn(70, 100),
            videoResolution = enum(o.optString("videoResolution"), d.videoResolution),
            videoFps = o.optInt("videoFps", d.videoFps),
            videoBitrateMbps = o.optInt("videoBitrateMbps", d.videoBitrateMbps).coerceIn(8, 120),
            videoStabilization = o.optBoolean("videoStabilization", d.videoStabilization),
            glassStyle = enum(o.optString("glassStyle"), d.glassStyle),
            filterId = o.optString("filterId", d.filterId),
            hdr = o.optBoolean("hdr", d.hdr),
            livePhoto = o.optBoolean("livePhoto", d.livePhoto),
            nightStack = o.optBoolean("nightStack", d.nightStack),
            nightFrames = o.optInt("nightFrames", d.nightFrames).coerceIn(3, 9),
            levelEnabled = o.optBoolean("levelEnabled", d.levelEnabled),
            focusPeaking = o.optBoolean("focusPeaking", d.focusPeaking),
            timerSec = o.optInt("timerSec", d.timerSec),
            watermarkEnabled = o.optBoolean("watermarkEnabled", d.watermarkEnabled),
            portraitBokehStrength = o.optInt("portraitBokehStrength", d.portraitBokehStrength).coerceIn(0, 100),
            mode = enum(o.optString("mode"), d.mode),
            zoom = o.optDouble("zoom", d.zoom.toDouble()).toFloat().coerceIn(0.5f, 150f)
        )
    }

    private inline fun <reified T : Enum<T>> enum(name: String?, default: T): T {
        if (name == null) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    companion object {
        const val KEY_FLASH = "flash"
        const val KEY_LIVE = "live"
        const val KEY_HDR = "hdr"
        const val KEY_ASPECT = "aspect"
        const val KEY_FILTER = "filter"
        const val KEY_LUT_ID = "lut_id"
        const val KEY_LUT_STRENGTH = "lut_strength"
        const val KEY_GLASS = "glass"
        const val KEY_EV = "ev"
        const val KEY_GUIDES = "guides"
        const val KEY_TIMER = "timer"
        const val KEY_WATERMARK = "watermark"
        const val KEY_WATERMARK_CORNER = "watermark_corner"
        const val KEY_PHOTO_PROFILE = "photo_profile"
        const val KEY_PHOTO_FORMAT = "photo_format"
        const val KEY_PHOTO_QUALITY = "photo_quality"
        const val KEY_VIDEO_RES = "video_res"
        const val KEY_VIDEO_FPS = "video_fps"
        const val KEY_VIDEO_BITRATE = "video_bitrate"
        const val KEY_VIDEO_STAB = "video_stab"
        const val KEY_LEVEL = "level"
        const val KEY_PEAKING = "peaking"
        const val KEY_NIGHT_STACK = "night_stack"
        const val KEY_NIGHT_FRAMES = "night_frames"
        const val KEY_BOKEH = "bokeh"
        const val KEY_MODE = "mode"
        const val KEY_FACING = "facing"
        const val KEY_ZOOM = "zoom"
        const val KEY_AI_PROVIDER = "ai_provider"
        const val KEY_AI_BASE = "ai_base"
        const val KEY_AI_MODEL = "ai_model"
        const val KEY_AI_MODE = "ai_mode"
        const val KEY_AI_KEYS = "ai_keys"
        const val KEY_AI_LOCAL_PATH = "ai_local_path"
        const val KEY_AI_LOCAL_NAME = "ai_local_name"
        const val KEY_AI_LOCAL_ENGINE = "ai_local_engine"
        const val KEY_AI_LOCAL_SCALE = "ai_local_scale"
        const val KEY_AI_TILE = "ai_tile"
        const val KEY_AI_OVERLAP = "ai_overlap"
        const val KEY_AI_SUPERZOOM = "ai_superzoom"
        const val KEY_USER_PRESETS = "user_presets"
    }
}
