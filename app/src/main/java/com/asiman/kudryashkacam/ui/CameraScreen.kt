package com.asiman.kudryashkacam.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asiman.kudryashkacam.AppViewModel
import com.asiman.kudryashkacam.camera.CameraEngine
import com.asiman.kudryashkacam.data.AspectOption
import com.asiman.kudryashkacam.data.CaptureMode
import com.asiman.kudryashkacam.data.CameraFacing
import com.asiman.kudryashkacam.data.Filters
import com.asiman.kudryashkacam.data.GalleryItem
import com.asiman.kudryashkacam.data.GalleryType
import com.asiman.kudryashkacam.data.GuideStyle
import com.asiman.kudryashkacam.ui.components.AccentButton
import com.asiman.kudryashkacam.ui.components.GlassBottomSheet
import com.asiman.kudryashkacam.ui.components.GlassChip
import com.asiman.kudryashkacam.ui.components.GlassIconButton
import com.asiman.kudryashkacam.ui.components.GlassPanel
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.KudSlider
import com.asiman.kudryashkacam.ui.components.ProvideGlass
import com.asiman.kudryashkacam.ui.components.glassModifier
import com.asiman.kudryashkacam.ui.sheets.AboutSheetContent
import com.asiman.kudryashkacam.ui.sheets.AiSettingsSheetContent
import com.asiman.kudryashkacam.ui.sheets.AspectSheetContent
import com.asiman.kudryashkacam.ui.sheets.CameraSheet
import com.asiman.kudryashkacam.ui.sheets.ExposureSheetContent
import com.asiman.kudryashkacam.ui.sheets.FilterSheetContent
import com.asiman.kudryashkacam.ui.sheets.FlashSheetContent
import com.asiman.kudryashkacam.ui.sheets.GlassSheetContent
import com.asiman.kudryashkacam.ui.sheets.GuidesSheetContent
import com.asiman.kudryashkacam.ui.sheets.HdrSheetContent
import com.asiman.kudryashkacam.ui.sheets.LiveSheetContent
import com.asiman.kudryashkacam.ui.sheets.LutSheetContent
import com.asiman.kudryashkacam.ui.sheets.PhotoQualitySheetContent
import com.asiman.kudryashkacam.ui.sheets.PresetsSheetContent
import com.asiman.kudryashkacam.ui.sheets.TimerSheetContent
import com.asiman.kudryashkacam.ui.sheets.ToolsHubContent
import com.asiman.kudryashkacam.ui.sheets.VideoQualitySheetContent
import com.asiman.kudryashkacam.ui.sheets.WatermarkSheetContent
import com.asiman.kudryashkacam.ui.theme.KudBlack
import com.asiman.kudryashkacam.ui.theme.KudDanger
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudText
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    vm: AppViewModel,
    engine: CameraEngine,
    onOpenGallery: () -> Unit,
    onOpenItem: (GalleryItem) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val luts by vm.luts.collectAsStateWithLifecycle()
    val activeLut by vm.activeLut.collectAsStateWithLifecycle()
    val caps by engine.caps.collectAsStateWithLifecycle()
    val recording by engine.isRecording.collectAsStateWithLifecycle()
    val recordingStartedAt by engine.recordingStartedAt.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val lastShot by vm.lastShot.collectAsStateWithLifecycle()
    val presets by vm.presets.collectAsStateWithLifecycle()
    val gallery by vm.gallery.collectAsStateWithLifecycle()

    var sheet by remember { mutableStateOf<CameraSheet?>(null) }
    var lutBypass by remember { mutableStateOf(false) }
    var countdown by remember { mutableStateOf(0) }
    var modelImporting by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusToken by remember { mutableStateOf(0) }
    var rollDeg by remember { mutableFloatStateOf(0f) }

    val lutLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLut(uri)
    }
    val modelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            modelImporting = true
            scope.launch {
                try {
                    vm.importLocalModel(uri)
                } finally {
                    modelImporting = false
                }
            }
        }
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            runCatching { engine.startVideoRecording() }
        } else {
            Toast.makeText(context, "Без разрешения на микрофон видео запишется без звука", Toast.LENGTH_LONG).show()
            runCatching { engine.startVideoRecording() }
        }
    }

    // Engine lifecycle: start when the camera screen is visible, stop when it leaves.
    DisposableEffect(lifecycleOwner, engine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> engine.start(vm.settings.value, vm.activeLut.value)
                Lifecycle.Event.ON_STOP -> engine.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            engine.start(vm.settings.value, vm.activeLut.value)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            engine.stop()
        }
    }

    // Configuration is pushed to the engine whenever settings or the active LUT change.
    LaunchedEffect(settings) {
        engine.configure(settings, activeLut, force = false)
    }
    LaunchedEffect(activeLut, settings.lutId) {
        engine.configure(vm.settings.value, activeLut, force = false)
    }

    // Video recording events.
    LaunchedEffect(engine) {
        engine.videoEvents.collect { event ->
            when (event) {
                is CameraEngine.VideoEvent.Saved -> vm.ingestRecordedVideo(event.file, event.durationMs)
                is CameraEngine.VideoEvent.Failed -> Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    // Capability notes (for example, LIVE fallback or missing RAW) are shown once per change.
    LaunchedEffect(caps.note) {
        caps.note?.takeIf { it.isNotBlank() }?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    // Accelerometer level indicator.
    DisposableEffect(settings.levelEnabled) {
        if (!settings.levelEnabled) {
            rollDeg = 0f
            onDispose { }
        } else {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val x = event.values[0]
                    val y = event.values[1]
                    // Portrait-locked screen: roll of the gravity vector around the view axis.
                    rollDeg = Math.toDegrees(atan2(x.toDouble(), -y.toDouble())).toFloat()
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (accel != null) {
                sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
                onDispose { sm.unregisterListener(listener) }
            } else {
                onDispose { }
            }
        }
    }

    // Focus square hide timer.
    LaunchedEffect(focusToken) {
        if (focusPoint != null) {
            delay(650)
            focusPoint = null
        }
    }

    // Countdown cancellation safety.
    BackHandler(enabled = sheet != null) { sheet = null }

    fun setZoom(target: Float, persist: Boolean) {
        val min = if (settings.facing == CameraFacing.FRONT) 1f else maxOf(0.5f, caps.minZoom.coerceAtLeast(0.5f))
        val max = maxOf(10f, caps.maxZoom.coerceAtMost(150f))
        val z = target.coerceIn(min, max)
        engine.setZoom(z)
        vm.update({ it.copy(zoom = z) }, persist = persist)
    }

    fun onShutter() {
        if (saving != null || countdown > 0) return
        if (settings.mode == CaptureMode.VIDEO) {
            if (recording) {
                runCatching { engine.stopVideoRecording() }
            } else {
                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    runCatching { engine.startVideoRecording() }
                        .onFailure { Toast.makeText(context, "Видео не запущено: ${it.message}", Toast.LENGTH_LONG).show() }
                } else {
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            return
        }
        if (settings.mode == CaptureMode.PHOTO && settings.livePhoto && caps.bound && !caps.liveAvailable) {
            Toast.makeText(context, "LIVE сейчас недоступен — будет сохранён обычный кадр", Toast.LENGTH_SHORT).show()
        }
        val delaySec = settings.timerSec
        scope.launch {
            if (delaySec > 0) {
                for (i in delaySec downTo 1) {
                    countdown = i
                    delay(1000)
                }
                countdown = 0
            }
            vm.capturePhoto(engine)
        }
    }

    ProvideGlass(settings.glassStyle) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KudBlack)
        ) {
            // Viewfinder with selected aspect ratio.
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val aspect = settings.aspect.ratio
                val availableW = maxWidth
                val availableH = maxHeight
                val previewW = if (availableW / availableH > aspect) availableH * aspect else availableW
                val previewH = if (availableW / availableH > aspect) availableH else availableW / aspect
                val previewModifier = if (availableW / availableH > aspect) {
                    Modifier.height(availableH).aspectRatio(aspect)
                } else {
                    Modifier.width(availableW).aspectRatio(aspect)
                }
                Box(
                    modifier = Modifier
                        .then(previewModifier)
                        .clip(RoundedCornerShape(2.dp))
                        .pointerInput(settings.facing, settings.aspect, settings.zoom, settings.mode) {
                            detectTapGestures { pos ->
                                val nx = (pos.x / size.width).coerceIn(0f, 1f)
                                val ny = (pos.y / size.height).coerceIn(0f, 1f)
                                focusPoint = Offset(pos.x / size.width, pos.y / size.height)
                                focusToken++
                                engine.focusAt(nx, ny, aspect)
                            }
                        }
                        .pointerInput(settings.facing, caps.minZoom, caps.maxZoom) {
                            detectTransformGestures { _, _, zoomChange, _ ->
                                if (!recording) {
                                    val current = vm.settings.value.zoom
                                    setZoom(current * zoomChange, persist = false)
                                }
                            }
                        }
                ) {
                    AndroidView(
                        factory = { engine.glPreview },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Guides overlay (never written to the file).
                    if (settings.guides != GuideStyle.OFF) {
                        GuideOverlay(settings.guides, Modifier.fillMaxSize())
                    }

                    // Horizontal level.
                    if (settings.levelEnabled) {
                        LevelOverlay(rollDeg, Modifier.fillMaxSize())
                    }

                    // Focus / exposure square.
                    focusPoint?.let { fp ->
                        val density = LocalDensity.current
                        val side = with(density) { 64.dp.toPx() }
                        Box(
                            modifier = Modifier
                                .padding(
                                    start = with(density) { (fp.x * previewW.toPx() - side / 2).coerceAtLeast(0f).toDp() },
                                    top = with(density) { (fp.y * previewH.toPx() - side / 2).coerceAtLeast(0f).toDp() }
                                )
                                .size(64.dp)
                                .border(2.dp, KudGold, RoundedCornerShape(6.dp))
                        )
                    }
                }

                // Top bar
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val filterName = Filters.byId(settings.filterId).name
                    val lutName = luts.firstOrNull { it.id == settings.lutId }?.name
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GlassIconButton(
                            icon = Icons.Rounded.Edit,
                            contentDescription = "Открыть последний кадр",
                            onClick = {
                                val item = lastShot
                                if (item != null) onOpenItem(item)
                                else Toast.makeText(context, "Пока нет снимков", Toast.LENGTH_SHORT).show()
                            },
                            size = 38.dp,
                            iconSize = 18.dp
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScrollableRow(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TopChip("Flash", settings.flashMode.label) { sheet = CameraSheet.FLASH }
                            TopChip("LIVE", if (settings.livePhoto) "ON" else "OFF", accent = settings.livePhoto) { sheet = CameraSheet.LIVE }
                            TopChip("HDR", if (settings.hdr) "ON" else "OFF", accent = settings.hdr) { sheet = CameraSheet.HDR }
                            TopChip("Aspect", settings.aspect.label) { sheet = CameraSheet.ASPECT }
                            TopChip("Filter", filterName) { sheet = CameraSheet.FILTER }
                            TopChip("LUT", lutName ?: "Выкл", accent = settings.lutId != null) { sheet = CameraSheet.LUT }
                        }
                    }

                    if (settings.mode == CaptureMode.PHOTO && settings.livePhoto && caps.bound && !caps.liveAvailable) {
                        GlassPanel(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Text(
                                text = caps.note ?: "LIVE недоступен на этой камере/конфигурации",
                                color = KudText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Bottom controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (settings.isSuperZoom) {
                        GlassPanel(shape = RoundedCornerShape(14.dp)) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Сверхзум ${formatZoom(settings.zoom)} · AI-реконструкция",
                                    color = KudGold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Цифровой кроп + локальная модель или интерполяция. Детали не создаются.",
                                    color = KudText.copy(alpha = 0.75f),
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }

                    // Zoom slider (logarithmic feel between 0.5 and 150).
                    val minZ = if (settings.facing == CameraFacing.FRONT) 1f else if (caps.supportsHalfX || caps.minZoom < 1f) 0.5f else 1f
                    val maxZ = 150f
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(formatZoom(settings.zoom), color = KudGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        KudSlider(
                            value = zoomToSlider(settings.zoom, minZ, maxZ),
                            onValueChange = { v ->
                                if (!recording) setZoom(sliderToZoom(v, minZ, maxZ), persist = false)
                            },
                            onValueChangeFinished = { vm.persist() },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                        )
                    }

                    // Zoom preset buttons.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScrollableRow(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        val presets = buildList {
                            if (settings.facing == CameraFacing.BACK) add(0.5f)
                            add(1f); add(2f); add(5f); add(10f); add(50f); add(150f)
                        }
                        presets.forEach { z ->
                            val enabled = when {
                                z < 1f -> settings.facing == CameraFacing.BACK && (caps.supportsHalfX || caps.minZoom <= 0.55f)
                                z > 10f -> true
                                else -> z <= maxZ
                            }
                            val selected = abs(settings.zoom - z) < 0.06f
                            GlassChip(
                                text = "${formatZoom(z)}x",
                                selected = selected,
                                enabled = enabled && !recording,
                                compact = true,
                                onClick = {
                                    if (z < 1f) {
                                        // 0.5x must go through configure() so the engine can switch to the ultra-wide lens.
                                        vm.update({ s ->
                                            val f = s.facing
                                            s.copy(zoom = if (f == CameraFacing.FRONT) 1f else z)
                                        })
                                    } else {
                                        setZoom(z, persist = true)
                                    }
                                }
                            )
                        }
                    }

                    // Mode switch + shutter row.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Last shot thumbnail
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                                .clickable { onOpenGallery() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (lastShot != null) {
                                ShotThumbnail(lastShot!!.uri, lastShot!!.type)
                            } else {
                                Icon(
                                    Icons.Rounded.PhotoLibrary,
                                    contentDescription = "Галерея",
                                    tint = KudText.copy(alpha = 0.8f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            if (lastShot?.isLive == true) {
                                Text(
                                    "LIVE",
                                    color = KudGold,
                                    fontSize = 7.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(3.dp)
                                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                )
                            }
                        }

                        // Mode labels above the shutter are drawn in a separate column.
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            ShutterButton(
                                mode = settings.mode,
                                recording = recording,
                                recordingStartedAt = recordingStartedAt,
                                enabled = saving == null && countdown == 0,
                                onClick = { onShutter() }
                            )
                        }

                        // Camera flip
                        GlassIconButton(
                            icon = Icons.Rounded.FlipCameraAndroid,
                            contentDescription = "Сменить камеру",
                            onClick = {
                                if (recording) {
                                    Toast.makeText(context, "Во время записи камеру менять нельзя", Toast.LENGTH_SHORT).show()
                                } else {
                                    val next = if (settings.facing == CameraFacing.BACK) CameraFacing.FRONT else CameraFacing.BACK
                                    vm.update({ s ->
                                        s.copy(facing = next, zoom = if (next == CameraFacing.FRONT) 1f else s.zoom.coerceAtLeast(0.5f))
                                    })
                                }
                            },
                            enabled = !recording,
                            size = 52.dp,
                            iconSize = 22.dp
                        )
                    }

                    // Modes row + quick menu button.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(Modifier.size(38.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            CaptureMode.entries.forEach { m ->
                                val selected = settings.mode == m
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !recording) {
                                            vm.update({ it.copy(mode = m) })
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = m.label,
                                        color = if (selected) KudGold else KudText.copy(alpha = 0.62f),
                                        fontSize = if (selected) 13.sp else 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        GlassIconButton(
                            icon = Icons.Rounded.Apps,
                            contentDescription = "Быстрое меню",
                            onClick = { sheet = CameraSheet.TOOL_GRID },
                            size = 38.dp,
                            iconSize = 18.dp
                        )
                    }
                }
            }

            // Countdown overlay
            if (countdown > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = countdown.toString(),
                        color = KudGold,
                        fontSize = 140.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Saving overlay
            saving?.let { stage ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    GlassPanel(shape = RoundedCornerShape(22.dp)) {
                        Column(
                            modifier = Modifier.padding(horizontal = 26.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Обработка…", color = KudGold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(stage, color = KudText, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bottom sheets
        val current = sheet
        if (current != null) {
            val title: String
            val subtitle: String?
            when (current) {
                CameraSheet.TOOL_GRID -> { title = "Инструменты"; subtitle = "Все настройки камеры" }
                CameraSheet.FLASH -> { title = "Вспышка"; subtitle = "Flash · ${settings.flashMode.label}" }
                CameraSheet.LIVE -> { title = "LIVE Photo"; subtitle = "Кольцевой буфер + фото + звук" }
                CameraSheet.ASPECT -> { title = "Соотношение сторон"; subtitle = settings.aspect.label }
                CameraSheet.HDR -> { title = "HDR и ночной стек"; subtitle = "Серия кадров с разной экспозицией" }
                CameraSheet.EXPOSURE -> { title = "Экспозиция"; subtitle = "Компенсация EV" }
                CameraSheet.GUIDES -> { title = "Гид-линии"; subtitle = settings.guides.label }
                CameraSheet.TIMER -> { title = "Таймер"; subtitle = if (settings.timerSec == 0) "Выкл" else "${settings.timerSec} с" }
                CameraSheet.FILTER -> { title = "Фильтры"; subtitle = Filters.byId(settings.filterId).name }
                CameraSheet.GLASS -> { title = "Стекло интерфейса"; subtitle = settings.glassStyle.label }
                CameraSheet.WATERMARK -> { title = "Водяной знак"; subtitle = if (settings.watermarkEnabled) settings.watermarkCorner.label else "Выкл" }
                CameraSheet.ABOUT -> { title = "О приложении"; subtitle = "KudryashkaCam" }
                CameraSheet.LUT -> { title = "LUT-профили"; subtitle = "3D .cube · PNG Hald CLUT · превью и фото" }
                CameraSheet.PHOTO_QUALITY -> { title = "Качество фото"; subtitle = "${settings.photoProfile.label} · ${settings.photoFormat.label} · ${settings.photoQuality}%" }
                CameraSheet.VIDEO_QUALITY -> { title = "Качество видео"; subtitle = "${settings.videoResolution.label} · ${settings.videoFps} fps · ${settings.videoBitrateMbps} Мбит/с" }
                CameraSheet.AI_SETTINGS -> { title = "AI-улучшение"; subtitle = "API по ключу или локальная модель" }
                CameraSheet.PRESETS -> { title = "Профили съёмки"; subtitle = "LUT + Aspect + Качество + Glass + Tools" }
                CameraSheet.TOOLS -> { title = "Помощники и качество"; subtitle = "Уровень, фокус-пикинг, брекетинг, AI" }
            }
            GlassBottomSheet(
                title = title,
                subtitle = subtitle,
                onDismiss = {
                    sheet = null
                    lutBypass = false
                },
                scrimAlpha = if (current == CameraSheet.LUT) 0.18f else 0.34f,
                maxHeightFraction = if (current == CameraSheet.LUT) 0.90f else 0.86f
            ) {
                when (current) {
                    CameraSheet.TOOL_GRID -> ToolGridContent(onOpen = { sheet = it })
                    CameraSheet.FLASH -> FlashSheetContent(settings) { s -> vm.update({ s }) }
                    CameraSheet.LIVE -> LiveSheetContent(settings, caps, engine.isLiveRingRunning()) { s -> vm.update({ s }) }
                    CameraSheet.ASPECT -> AspectSheetContent(settings) { s -> vm.update({ s }) }
                    CameraSheet.HDR -> HdrSheetContent(settings, caps) { s -> vm.update({ s }) }
                    CameraSheet.EXPOSURE -> ExposureSheetContent(settings, caps, { s -> vm.update({ s }) }, { vm.persist() })
                    CameraSheet.GUIDES -> GuidesSheetContent(settings) { s -> vm.update({ s }) }
                    CameraSheet.TIMER -> TimerSheetContent(settings) { s -> vm.update({ s }) }
                    CameraSheet.FILTER -> FilterSheetContent(settings, { s -> vm.update({ s }) }, onOpenLut = { sheet = CameraSheet.LUT })
                    CameraSheet.GLASS -> GlassSheetContent(settings) { s -> vm.update({ s }) }
                    CameraSheet.WATERMARK -> WatermarkSheetContent(settings) { s -> vm.update({ s }) }
                    CameraSheet.ABOUT -> AboutSheetContent()
                    CameraSheet.LUT -> LutSheetContent(
                        luts = luts,
                        settings = settings,
                        activeLut = activeLut,
                        bypass = lutBypass,
                        onBypassChange = { lutBypass = it },
                        onSelect = { id -> vm.selectLut(id) },
                        onStrength = { v -> vm.update({ it.copy(lutStrength = v) }, persist = false) },
                        onStrengthFinished = { vm.persist() },
                        onImport = { lutLauncher.launch(arrayOf("application/octet-stream", "text/plain", "image/png", "*/*")) },
                        onRename = { id, name -> vm.renameLut(id, name) },
                        onDelete = { id -> vm.deleteLut(id) },
                        onFavorite = { id -> vm.toggleFavoriteLut(id) }
                    )
                    CameraSheet.PHOTO_QUALITY -> PhotoQualitySheetContent(settings, caps, { s -> vm.update({ s }) }, { vm.persist() })
                    CameraSheet.VIDEO_QUALITY -> VideoQualitySheetContent(settings, { s -> vm.update({ s }) }, { vm.persist() })
                    CameraSheet.AI_SETTINGS -> AiSettingsSheetContent(
                        settings = settings,
                        onUpdate = { s -> vm.update({ s }) },
                        onPickLocalModel = { modelLauncher.launch(arrayOf("*/*")) },
                        modelImporting = modelImporting
                    )
                    CameraSheet.PRESETS -> PresetsSheetContent(
                        presets = presets,
                        lutNames = luts.associate { it.id to it.name },
                        onApply = { p -> vm.applyPreset(p); sheet = null },
                        onSaveCurrent = { name -> vm.addPreset(name) },
                        onDelete = { p -> vm.deletePreset(p.id) }
                    )
                    CameraSheet.TOOLS -> ToolsHubContent(settings, caps, { s -> vm.update({ s }) }, onOpen = { sheet = it })
                }
            }
        }
    }
}

@Composable
private fun TopChip(label: String, value: String, accent: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .clip(shape)
            .background(if (accent) KudGold.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.42f))
            .border(1.dp, if (accent) KudGold.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.18f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = if (accent) KudGold else KudText.copy(alpha = 0.72f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = if (accent) KudGold else KudText, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ShotThumbnail(uri: android.net.Uri, type: GalleryType) {
    val context = LocalContext.current
    val bmp = remember(uri) {
        if (type == GalleryType.IMAGE) BitmapUtils.decodeUpright(context, uri, 160) else null
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Последний кадр",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Icon(
            Icons.Rounded.PhotoLibrary,
            contentDescription = "Галерея",
            tint = KudText.copy(alpha = 0.8f),
            modifier = Modifier.size(22.dp)
        )
    }
    if (type == GalleryType.VIDEO) {
        Icon(
            Icons.Rounded.Movie,
            contentDescription = null,
            tint = KudText,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun ShutterButton(
    mode: CaptureMode,
    recording: Boolean,
    recordingStartedAt: Long,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val isVideo = mode == CaptureMode.VIDEO
    val outer = if (isVideo && recording) KudDanger else Color.White
    var recordSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(recording, recordingStartedAt) {
        if (recording && recordingStartedAt > 0) {
            while (true) {
                recordSeconds = ((System.currentTimeMillis() - recordingStartedAt) / 1000L).coerceAtLeast(0L)
                delay(250)
            }
        } else {
            recordSeconds = 0L
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (isVideo && recording) {
            Text(
                text = String.format(Locale.US, "%02d:%02d", recordSeconds / 60, recordSeconds % 60),
                color = KudDanger,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Box(
            modifier = Modifier
                .size(74.dp)
                .clip(CircleShape)
                .border(3.dp, outer.copy(alpha = if (enabled) 0.95f else 0.4f), CircleShape)
                .padding(6.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> Color.White.copy(alpha = 0.35f)
                        isVideo && recording -> KudDanger
                        mode == CaptureMode.PORTRAIT -> KudGold.copy(alpha = 0.92f)
                        isVideo -> KudDanger.copy(alpha = 0.92f)
                        else -> Color.White
                    }
                )
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (isVideo && recording) {
                Icon(
                    Icons.Rounded.PhotoCamera,
                    contentDescription = "Стоп",
                    tint = Color.Black.copy(alpha = 0f),
                    modifier = Modifier.size(1.dp)
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.White)
                )
            } else if (isVideo) {
                Icon(
                    Icons.Rounded.PhotoCamera,
                    contentDescription = "Запись",
                    tint = Color.White.copy(alpha = 0f),
                    modifier = Modifier.size(1.dp)
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            } else if (mode == CaptureMode.PORTRAIT) {
                Icon(
                    Icons.Rounded.BlurOn,
                    contentDescription = "Портрет",
                    tint = Color.Black,
                    modifier = Modifier.size(26.dp)
                )
            } else {
                Icon(
                    Icons.Rounded.PhotoCamera,
                    contentDescription = "Снять",
                    tint = Color.Black,
                    modifier = Modifier.size(1.dp)
                )
            }
        }
    }
}

@Composable
private fun GuideOverlay(style: GuideStyle, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val line = Color.White.copy(alpha = 0.42f)
        val stroke = 1.dp.toPx()
        when (style) {
            GuideStyle.GRID -> {
                for (i in 1..2) {
                    val x = size.width * i / 3f
                    val y = size.height * i / 3f
                    drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
                    drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
                }
            }
            GuideStyle.CENTER -> {
                drawLine(line, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), stroke)
                drawLine(line, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), stroke)
                drawCircle(line, radius = size.minDimension * 0.18f, style = Stroke(stroke * 1.4f))
            }
            GuideStyle.GOLDEN -> {
                for (f in listOf(0.382f, 0.618f)) {
                    drawLine(line, Offset(size.width * f, 0f), Offset(size.width * f, size.height), stroke)
                    drawLine(line, Offset(0f, size.height * f), Offset(size.width, size.height * f), stroke)
                }
            }
            GuideStyle.OFF -> Unit
        }
    }
}

@Composable
private fun LevelOverlay(rollDeg: Float, modifier: Modifier = Modifier) {
    val aligned = abs(rollDeg) < 1.5f
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val len = size.minDimension * 0.22f
        val rad = Math.toRadians(rollDeg.toDouble())
        val dx = (Math.cos(rad) * len).toFloat()
        val dy = (Math.sin(rad) * len).toFloat()
        val color = if (aligned) KudGold else Color.White.copy(alpha = 0.72f)
        drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color, radius = 3.dp.toPx(), center = Offset(cx, cy))
        // Fixed center reference ticks.
        val tick = 10.dp.toPx()
        drawLine(color.copy(alpha = 0.55f), Offset(cx - tick, cy), Offset(cx - tick * 0.35f, cy), 2.dp.toPx())
        drawLine(color.copy(alpha = 0.55f), Offset(cx + tick * 0.35f, cy), Offset(cx + tick, cy), 2.dp.toPx())
    }
}

@Composable
private fun ToolGridContent(onOpen: (CameraSheet) -> Unit) {
    val tiles: List<Triple<String, ImageVector, CameraSheet>> = listOf(
        Triple("FLASH", Icons.Rounded.FlashOn, CameraSheet.FLASH),
        Triple("LIVE", Icons.Rounded.Movie, CameraSheet.LIVE),
        Triple("ASPECT", Icons.Rounded.AspectRatio, CameraSheet.ASPECT),
        Triple("HDR", Icons.Rounded.HdrOn, CameraSheet.HDR),
        Triple("EXPOSURE", Icons.Rounded.Exposure, CameraSheet.EXPOSURE),
        Triple("GUIDES", Icons.Rounded.GridOn, CameraSheet.GUIDES),
        Triple("TIMER", Icons.Rounded.Timer, CameraSheet.TIMER),
        Triple("FILTER", Icons.Rounded.FilterVintage, CameraSheet.FILTER),
        Triple("GLASS", Icons.Rounded.Gradient, CameraSheet.GLASS),
        Triple("TOOLS", Icons.Rounded.Tune, CameraSheet.TOOLS),
        Triple("WATERMARK", Icons.Rounded.BrandingWatermark, CameraSheet.WATERMARK),
        Triple("ABOUT", Icons.Rounded.Info, CameraSheet.ABOUT)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { (label, icon, target) ->
                    Column(
                        modifier = glassModifier(
                            Modifier
                                .weight(1f)
                                .clickable { onOpen(target) },
                            shape = RoundedCornerShape(16.dp)
                        ).padding(vertical = 12.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(icon, contentDescription = label, tint = KudGold, modifier = Modifier.size(22.dp))
                        Text(label, color = KudText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        InfoNote("Сетка 3×4 быстрого доступа: все 12 инструментов камеры в одном месте.")
    }
}

@Composable
private fun Modifier.horizontalScrollableRow(): Modifier =
    this.then(Modifier.horizontalScroll(rememberScrollState()))

private fun formatZoom(z: Float): String {
    return when {
        z >= 100f -> z.roundToInt().toString()
        z >= 10f -> String.format(Locale.US, "%.0f", z)
        z == z.roundToInt().toFloat() -> z.roundToInt().toString()
        else -> String.format(Locale.US, "%.1f", z)
    }
}

/** Slider 0..1 maps logarithmically from minZ to maxZ so 0.5-10x is easy to fine-tune. */
private fun zoomToSlider(zoom: Float, minZ: Float, maxZ: Float): Float {
    val z = zoom.coerceIn(minZ, maxZ)
    return (kotlin.math.ln(z / minZ) / kotlin.math.ln(maxZ / minZ)).coerceIn(0f, 1f)
}

private fun sliderToZoom(v: Float, minZ: Float, maxZ: Float): Float {
    val z = minZ * Math.pow((maxZ / minZ).toDouble(), v.toDouble()).toFloat()
    return if (z < 1f) (z * 10f).roundToInt() / 10f else if (z < 10f) (z * 10f).roundToInt() / 10f else z.roundToInt().toFloat()
}
