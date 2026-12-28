package com.asiman.kudryashkacam

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.asiman.kudryashkacam.camera.CameraEngine
import com.asiman.kudryashkacam.data.AiEnhanceMode
import com.asiman.kudryashkacam.data.AppSettings
import com.asiman.kudryashkacam.data.CameraFacing
import com.asiman.kudryashkacam.data.GalleryItem
import com.asiman.kudryashkacam.data.GalleryType
import com.asiman.kudryashkacam.data.LiveCompanion
import com.asiman.kudryashkacam.data.PhotoFormat
import com.asiman.kudryashkacam.data.ShootingPreset
import com.asiman.kudryashkacam.enhance.AiEnhanceException
import com.asiman.kudryashkacam.enhance.AiEnhanceManager
import com.asiman.kudryashkacam.enhance.LocalEnhanceResult
import com.asiman.kudryashkacam.enhance.LocalModelEnhancer
import com.asiman.kudryashkacam.lut.Lut3DData
import com.asiman.kudryashkacam.lut.LutInfo
import com.asiman.kudryashkacam.lut.LutParseException
import com.asiman.kudryashkacam.lut.LutRepository
import com.asiman.kudryashkacam.media.LivePhotoStore
import com.asiman.kudryashkacam.media.MediaRepository
import com.asiman.kudryashkacam.media.PhotoPipeline
import com.asiman.kudryashkacam.media.SavedMedia
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class EnhancedImage(
    val bitmap: Bitmap,
    val engineLabel: String,
    val note: String
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStoreHolder.store(application)
    private val lutRepo = LutRepository(application)
    private val mediaRepo = MediaRepository(application)
    private val liveStore = LivePhotoStore(application)
    private val aiManager = AiEnhanceManager(application)
    private val pipeline = PhotoPipeline(application, mediaRepo, liveStore)

    private val _settings = MutableStateFlow(settingsStore.load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _luts = MutableStateFlow<List<LutInfo>>(emptyList())
    val luts: StateFlow<List<LutInfo>> = _luts.asStateFlow()

    private val _activeLut = MutableStateFlow<Lut3DData?>(null)
    val activeLut: StateFlow<Lut3DData?> = _activeLut.asStateFlow()

    private val _presets = MutableStateFlow(ShootingPreset.builtInPresets() + settingsStore.loadUserPresets())
    val presets: StateFlow<List<ShootingPreset>> = _presets.asStateFlow()

    private val _gallery = MutableStateFlow<List<GalleryItem>>(emptyList())
    val gallery: StateFlow<List<GalleryItem>> = _gallery.asStateFlow()

    private val _lastShot = MutableStateFlow<GalleryItem?>(null)
    val lastShot: StateFlow<GalleryItem?> = _lastShot.asStateFlow()

    private val _saving = MutableStateFlow<String?>(null)
    val saving: StateFlow<String?> = _saving.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val captureBusy = AtomicBoolean(false)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                lutRepo.markAllForRecheck()
                val list = lutRepo.loadAll()
                withContext(Dispatchers.Main) {
                    _luts.value = list
                }
                loadActiveLutInternal(_settings.value.lutId)
                refreshGalleryInternal()
            }
        }
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    fun update(transform: (AppSettings) -> AppSettings, persist: Boolean = true) {
        val old = _settings.value
        var new = transform(old)
        if (new.facing == CameraFacing.FRONT && new.zoom < 1f) new = new.copy(zoom = 1f)
        if (new == old) return
        _settings.value = new
        if (persist) persistSettings(new)
        if (new.lutId != old.lutId) {
            viewModelScope.launch(Dispatchers.IO) { loadActiveLutInternal(new.lutId) }
        }
    }

    fun persist() {
        persistSettings(_settings.value)
    }

    private fun persistSettings(s: AppSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { settingsStore.save(s) }
        }
    }

    private fun message(text: String) {
        _messages.tryEmit(text)
    }

    // ------------------------------------------------------------------
    // LUT management
    // ------------------------------------------------------------------

    fun refreshLuts(selectId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val list = runCatching { lutRepo.loadAll() }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                _luts.value = list
                if (selectId != null) {
                    _settings.value = _settings.value.copy(lutId = selectId)
                    persistSettings(_settings.value)
                }
                val wanted = selectId ?: _settings.value.lutId
                val info = list.firstOrNull { it.id == wanted }
                if (wanted != null && (info == null || !info.valid)) {
                    _settings.value = _settings.value.copy(lutId = null)
                    _activeLut.value = null
                    persistSettings(_settings.value)
                }
            }
            loadActiveLutInternal(selectId ?: _settings.value.lutId)
        }
    }

    fun importLut(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = lutRepo.importFromUri(uri)
                val list = lutRepo.loadAll()
                withContext(Dispatchers.Main) {
                    _luts.value = list
                    _settings.value = _settings.value.copy(lutId = info.id)
                    persistSettings(_settings.value)
                }
                loadActiveLutInternal(info.id)
                message("LUT «${info.name}» импортирован: ${info.size}³ узлов, ${info.source.label}")
            } catch (e: LutParseException) {
                message("LUT не импортирован: ${e.message}")
            } catch (e: Exception) {
                message("LUT не импортирован: ${e.message ?: "ошибка чтения файла"}")
            }
        }
    }

    fun renameLut(id: String, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = lutRepo.rename(id, newName)
                val list = lutRepo.loadAll()
                withContext(Dispatchers.Main) { _luts.value = list }
                if (_settings.value.lutId == id) loadActiveLutInternal(id)
                message("LUT переименован: «${info.name}»")
            } catch (e: Exception) {
                message("Переименование не удалось: ${e.message}")
            }
        }
    }

    fun deleteLut(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val deleted = lutRepo.delete(id)
                val list = lutRepo.loadAll()
                withContext(Dispatchers.Main) {
                    _luts.value = list
                    if (deleted && _settings.value.lutId == id) {
                        _settings.value = _settings.value.copy(lutId = null)
                        _activeLut.value = null
                        persistSettings(_settings.value)
                    }
                }
                if (deleted) message("LUT удалён")
            } catch (e: Exception) {
                message(e.message ?: "LUT не удалён")
            }
        }
    }

    fun toggleFavoriteLut(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                lutRepo.toggleFavorite(id)
                val list = lutRepo.loadAll()
                withContext(Dispatchers.Main) { _luts.value = list }
            }
        }
    }

    fun selectLut(id: String?, strength: Int? = null) {
        update({ s ->
            s.copy(lutId = id, lutStrength = strength?.coerceIn(0, 100) ?: s.lutStrength)
        })
    }

    private suspend fun loadActiveLutInternal(id: String?) {
        if (id == null) {
            withContext(Dispatchers.Main) { _activeLut.value = null }
            return
        }
        val data = runCatching { lutRepo.loadData(id) }.getOrNull()
        withContext(Dispatchers.Main) {
            if (_settings.value.lutId == id) {
                _activeLut.value = data
                if (data == null) message("LUT повреждён или не найден — выберите другой")
            }
        }
    }

    // ------------------------------------------------------------------
    // Presets
    // ------------------------------------------------------------------

    fun addPreset(name: String) {
        val clean = name.trim().take(32)
        if (clean.isEmpty()) {
            message("Введите имя пресета")
            return
        }
        val preset = ShootingPreset.capture(clean, _settings.value)
        val users = settingsStore.loadUserPresets().filter { it.id != preset.id } + preset
        settingsStore.saveUserPresets(users)
        _presets.value = ShootingPreset.builtInPresets() + users
        message("Пресет «${preset.name}» сохранён: LUT + Aspect + качество + Glass + Tools")
    }

    fun applyPreset(preset: ShootingPreset) {
        update({ s ->
            var n = s.copy(
                lutId = preset.lutId,
                lutStrength = preset.lutStrength,
                aspect = preset.aspect,
                photoProfile = preset.photoProfile,
                photoFormat = if (preset.photoFormat == PhotoFormat.HEIC && !BitmapUtils.heicSupported()) PhotoFormat.JPEG else preset.photoFormat,
                photoQuality = preset.photoQuality,
                videoResolution = preset.videoResolution,
                videoFps = preset.videoFps,
                videoBitrateMbps = preset.videoBitrateMbps,
                videoStabilization = preset.videoStabilization,
                glassStyle = preset.glassStyle,
                filterId = preset.filterId,
                hdr = preset.hdr,
                livePhoto = preset.livePhoto,
                nightStack = preset.nightStack,
                nightFrames = preset.nightFrames,
                levelEnabled = preset.levelEnabled,
                focusPeaking = preset.focusPeaking,
                timerSec = preset.timerSec,
                watermarkEnabled = preset.watermarkEnabled,
                portraitBokehStrength = preset.portraitBokehStrength,
                mode = preset.mode,
                zoom = preset.zoom
            )
            if (n.facing == CameraFacing.FRONT && n.zoom < 1f) n = n.copy(zoom = 1f)
            n
        })
        message("Пресет «${preset.name}» применён")
    }

    fun deletePreset(id: String) {
        val preset = _presets.value.firstOrNull { it.id == id } ?: return
        if (preset.builtIn) {
            message("Встроенный пресет нельзя удалить")
            return
        }
        val users = settingsStore.loadUserPresets().filter { it.id != id }
        settingsStore.saveUserPresets(users)
        _presets.value = ShootingPreset.builtInPresets() + users
        message("Пресет удалён")
    }

    // ------------------------------------------------------------------
    // Gallery and capture
    // ------------------------------------------------------------------

    fun refreshGallery() {
        viewModelScope.launch(Dispatchers.IO) { refreshGalleryInternal() }
    }

    private suspend fun refreshGalleryInternal() {
        val items = runCatching { mediaRepo.loadGallery(liveStore) }.getOrDefault(emptyList())
        withContext(Dispatchers.Main) {
            _gallery.value = items
            val current = _lastShot.value
            if (current == null || items.none { it.uri == current.uri }) {
                _lastShot.value = items.firstOrNull()
            }
        }
    }

    fun liveCompanion(imageName: String): LiveCompanion? = liveStore.get(imageName)

    fun capturePhoto(engine: CameraEngine) {
        if (!captureBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            var workDir: File? = null
            try {
                _saving.value = "Подготовка камеры…"
                val s = _settings.value
                val clipDeferred = if (s.livePhoto) engine.requestLiveClip() else null
                val dir = File(getApplication<Application>().cacheDir, "burst/${System.currentTimeMillis()}").apply { mkdirs() }
                workDir = dir
                _saving.value = if (s.nightStack || s.hdr) "Съёмка серии кадров…" else "Съёмка…"
                val burst = engine.captureBurst(s, dir)
                val digitalAtCapture = engine.caps.value.digitalZoom
                val result = pipeline.process(
                    PhotoPipeline.Request(
                        burst = burst,
                        settings = s,
                        lut = _activeLut.value,
                        digitalZoomAtCapture = digitalAtCapture,
                        liveClip = clipDeferred,
                        liveRequested = s.livePhoto,
                        ai = s.ai
                    ),
                    onStage = { stage -> _saving.value = stage }
                )
                refreshGalleryInternal()
                val savedItem = _gallery.value.firstOrNull { it.displayName == result.saved.displayName }
                if (savedItem != null) _lastShot.value = savedItem
                val prefix = if (result.liveSaved) "LIVE сохранено" else "Сохранено"
                message("$prefix: ${result.saved.displayName} · ${result.note}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message("Ошибка съёмки: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                workDir?.let { runCatching { it.deleteRecursively() } }
                _saving.value = null
                captureBusy.set(false)
            }
        }
    }

    /** Saves a finished CameraX video file (in cache) into Movies/KudryashkaCam. */
    fun ingestRecordedVideo(file: File, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val base = BitmapUtils.timestampName("KUD_VID")
                val saved = mediaRepo.saveVideoFile(file, base)
                runCatching { file.delete() }
                refreshGalleryInternal()
                withContext(Dispatchers.Main) {
                    _gallery.value.firstOrNull { it.displayName == saved.displayName }?.let { _lastShot.value = it }
                    message("Видео сохранено: ${saved.displayName} · ${durationMs / 1000.0} с")
                }
            } catch (e: Exception) {
                message("Не удалось сохранить видео: ${e.message}")
            }
        }
    }

    fun deleteGalleryItem(item: GalleryItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { mediaRepo.deleteItem(item, liveStore) }.getOrDefault(false)
            refreshGalleryInternal()
            withContext(Dispatchers.Main) {
                if (_lastShot.value?.uri == item.uri) _lastShot.value = _gallery.value.firstOrNull()
            }
            message(if (ok) "Удалено: ${item.displayName}" else "Не удалось удалить ${item.displayName}")
        }
    }

    // ------------------------------------------------------------------
    // AI Enhance
    // ------------------------------------------------------------------

    suspend fun importLocalModel(uri: Uri): Boolean {
        return try {
            val imported = withContext(Dispatchers.IO) { aiManager.importLocalModel(uri) }
            update({ s ->
                s.copy(
                    ai = s.ai.copy(
                        localModelPath = imported.file.absolutePath,
                        localModelName = imported.displayName
                    )
                )
            })
            message("Локальная модель загружена: ${imported.displayName} (${imported.sizeBytes / 1024 / 1024} МБ)")
            true
        } catch (e: Exception) {
            message("Модель не загружена: ${e.message}")
            false
        }
    }

    suspend fun enhanceImage(source: Bitmap, useApi: Boolean, mode: AiEnhanceMode, onProgress: (String) -> Unit): EnhancedImage {
        val ai = _settings.value.ai.copy(mode = mode)
        return if (useApi) {
            onProgress("Запрос к ${ai.provider.label}…")
            val result = aiManager.enhanceRemote(source, ai, mode)
            EnhancedImage(result.bitmap, "API ${result.provider.label} · ${result.model}", result.note)
        } else {
            val path = ai.localModelPath
            if (path.isNullOrBlank() || !File(path).isFile) {
                throw AiEnhanceException("Локальная модель не загружена. Нажмите «Загрузить модель» и выберите .tflite или .onnx")
            }
            onProgress("Запуск локальной модели…")
            val result: LocalEnhanceResult = withContext(Dispatchers.Default) {
                LocalModelEnhancer.enhance(
                    source = source,
                    modelPath = path,
                    localEngine = ai.localEngine,
                    mode = mode,
                    requestedScale = ai.localScale,
                    tileSize = ai.localTileSize,
                    overlap = ai.localTileOverlap,
                    onProgress = { p -> onProgress("Локальная модель: ${(p * 100).toInt()}%") }
                )
            }
            EnhancedImage(result.bitmap, "${result.engine} · ${result.modelName}", result.note)
        }
    }

    suspend fun saveEnhancedCopy(item: GalleryItem, bitmap: Bitmap, engineLabel: String?): SavedMedia? {
        return withContext(Dispatchers.IO) {
            try {
                val relative = mediaRepo.relativePathOf(item.uri, item.type)
                val base = item.displayName.substringBeforeLast('.')
                val stamp = System.currentTimeMillis().toString().takeLast(6)
                val nameBase = "${base}_AI_${stamp}"
                val bytes = BitmapUtils.encode(bitmap, PhotoFormat.JPEG, 96)
                val saved = mediaRepo.saveImageBytes(
                    bytes, nameBase, "jpg", "image/jpeg",
                    relativePath = relative ?: item.relativePath.ifBlank { "Pictures/KudryashkaCam" }
                )
                refreshGalleryInternal()
                withContext(Dispatchers.Main) {
                    _lastShot.value = _gallery.value.firstOrNull { it.displayName == saved.displayName } ?: _lastShot.value
                    message("AI-копия сохранена рядом с оригиналом: ${saved.displayName} (${engineLabel ?: "AI"}, ${bitmap.width}×${bitmap.height})")
                }
                saved
            } catch (e: Exception) {
                message("Не удалось сохранить AI-копию: ${e.message}")
                null
            }
        }
    }
}

/** Keeps one SettingsStore instance per process without adding a DI framework. */
private object SettingsStoreHolder {
    @Volatile
    private var instance: com.asiman.kudryashkacam.data.SettingsStore? = null

    fun store(app: Application): com.asiman.kudryashkacam.data.SettingsStore =
        instance ?: synchronized(this) {
            instance ?: com.asiman.kudryashkacam.data.SettingsStore(app).also { instance = it }
        }
}
