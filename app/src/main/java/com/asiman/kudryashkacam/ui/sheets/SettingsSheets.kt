package com.asiman.kudryashkacam.ui.sheets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asiman.kudryashkacam.BuildConfig
import com.asiman.kudryashkacam.camera.CameraEngine
import com.asiman.kudryashkacam.data.AspectOption
import com.asiman.kudryashkacam.data.AppSettings
import com.asiman.kudryashkacam.data.Filters
import com.asiman.kudryashkacam.data.FlashMode
import com.asiman.kudryashkacam.data.GlassStyle
import com.asiman.kudryashkacam.data.GuideStyle
import com.asiman.kudryashkacam.data.PhotoFormat
import com.asiman.kudryashkacam.data.PhotoProfile
import com.asiman.kudryashkacam.data.ShootingPreset
import com.asiman.kudryashkacam.data.VideoResolution
import com.asiman.kudryashkacam.data.WatermarkCorner
import com.asiman.kudryashkacam.ui.components.AccentButton
import com.asiman.kudryashkacam.ui.components.GhostButton
import com.asiman.kudryashkacam.ui.components.GlassChip
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.KudSlider
import com.asiman.kudryashkacam.ui.components.KudTextField
import com.asiman.kudryashkacam.ui.components.OptionRow
import com.asiman.kudryashkacam.ui.components.SectionLabel
import com.asiman.kudryashkacam.ui.components.SheetDivider
import com.asiman.kudryashkacam.ui.components.SwitchRow
import com.asiman.kudryashkacam.ui.components.glassModifier
import com.asiman.kudryashkacam.ui.theme.KudDanger
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudText
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Simple camera tool sheets
// ---------------------------------------------------------------------------

@Composable
fun FlashSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SectionLabel("Режим вспышки", trailing = settings.flashMode.label)
        FlashMode.entries.forEach { mode ->
            OptionRow(
                title = mode.label,
                subtitle = when (mode) {
                    FlashMode.OFF -> "Вспышка и фонарь выключены"
                    FlashMode.AUTO -> "CameraX включит вспышку при слабом свете"
                    FlashMode.ON -> "Вспышка на каждый кадр (задняя камера)"
                    FlashMode.TORCH -> "Постоянный свет для видео и превью"
                },
                selected = settings.flashMode == mode,
                onClick = { onUpdate(settings.copy(flashMode = mode)) }
            )
        }
        InfoNote("Для серии HDR/ночного стека вспышка может сработать на каждом кадре. Для фронтальной камеры вспышка недоступна — приложение не имитирует её вспышкой экрана.")
    }
}

@Composable
fun LiveSheetContent(
    settings: AppSettings,
    caps: CameraEngine.CameraCapabilities,
    ringRunning: Boolean,
    onUpdate: (AppSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchRow(
            title = "LIVE Photo",
            subtitle = "Полноценное фото + motion-видео + звук вокруг момента спуска",
            checked = settings.livePhoto,
            onCheckedChange = { onUpdate(settings.copy(livePhoto = it)) }
        )
        InfoNote(
            "Как это работает: CameraX Recorder непрерывно пишет короткие MP4-сегменты по 1.5 с в кольцевой буфер " +
                "(720p, звук пишется при разрешении RECORD_AUDIO). В момент спуска запускается обычный полноразмерный кадр, " +
                "а предыдущий, текущий и следующий сегменты копируются и склеиваются MediaExtractor + MediaMuxer без перекодирования."
        )
        InfoNote(
            "Результат: основной JPEG с встроенным MP4 и XMP-разметкой Google Motion Photo / MicroVideo + Container:Directory " +
                "(открывается как motion photo в совместимых галереях), скрытый motion-фрагмент и JSON-метаданные в Pictures/KudryashkaCam/.live, " +
                "плюс связка в приложении для LIVE-воспроизведения в просмотрщике."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(
                text = if (ringRunning) "Буфер пишется" else "Буфер остановлен",
                selected = ringRunning,
                onClick = {},
                compact = true
            )
            GlassChip(
                text = if (caps.liveAvailable) "LIVE поддерживается" else "LIVE недоступен",
                selected = caps.liveAvailable,
                onClick = {},
                compact = true
            )
        }
        InfoNote(
            if (caps.liveAvailable) {
                "Текущая связка Preview + ImageCapture + VideoCapture работает. Если переключить aspect/камеру/LIVE, CameraX пересоздаст сессию и буфер начнёт писать заново."
            } else {
                "На этом устройстве CameraX не смог связать Preview + ImageCapture + VideoCapture одновременно. " +
                    "Приложение не подменяет LIVE ручной записью видео — сохранится обычное фото с честным сообщением."
            }
        )
        InfoNote("LIVE всегда сохраняется как JPEG (требование формата Motion Photo), даже если в качестве фото выбран PNG/HEIC. При выключенном LIVE формат фото применяется как обычно.")
    }
}

@Composable
fun AspectSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SectionLabel("Соотношение сторон", trailing = settings.aspect.label)
        AspectOption.entries.forEach { a ->
            OptionRow(
                title = a.label,
                subtitle = when (a) {
                    AspectOption.RATIO_3_4 -> "Классический портретный кадр, максимум площади сенсора 4:3"
                    AspectOption.RATIO_1_1 -> "Квадрат: кроп по центру в GL-шейдере"
                    AspectOption.RATIO_16_9 -> "Кинематографично: захват 16:9, кроп в превью и сохранении"
                },
                selected = settings.aspect == a,
                onClick = { onUpdate(settings.copy(aspect = a)) }
            )
        }
        InfoNote("Aspect применяется к превью (GL crop-to-fill), к фото при сохранении и к LIVE-кадру. Видео всегда пишется в 16:9 через CameraX Recorder. Смена aspect пересоздаёт сессию камеры.")
    }
}

@Composable
fun HdrSheetContent(settings: AppSettings, caps: CameraEngine.CameraCapabilities, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchRow(
            title = "HDR-брекетинг",
            subtitle = "3 кадра с EV −1.5 / 0 / +1.5, выравнивание и fusion по хорошо экспонированным пикселям до LUT",
            checked = settings.hdr,
            onCheckedChange = { onUpdate(settings.copy(hdr = it)) }
        )
        SwitchRow(
            title = "Ночной стек",
            subtitle = "Несколько кадров в темноте, выравнивание и усреднение для меньшего шума до LUT",
            checked = settings.nightStack,
            onCheckedChange = { onUpdate(settings.copy(nightStack = it)) }
        )
        SectionLabel("Кадров в ночном стеке", trailing = "${settings.nightFrames} (рабочий максимум 7)")
        KudSlider(
            value = settings.nightFrames.toFloat(),
            onValueChange = { v -> onUpdate(settings.copy(nightFrames = v.roundToInt().coerceIn(3, 9))) },
            valueRange = 3f..9f,
            modifier = Modifier.fillMaxWidth()
        )
        InfoNote(
            "Диапазон экспокоррекции камеры: ${String.format(java.util.Locale.US, "%.1f…%.1f EV", caps.evMin, caps.evMax)} с шагом ${caps.evStep} EV. " +
                "HDR + ночной стек вместе: 3 экспозиции + до 3 дополнительных кадров. Ночной стек без HDR: до 7 кадров."
        )
        InfoNote(
            "Слияние выполняется до GL-фильтра и LUT. Для серии используется рабочее разрешение до 2304 px по длинной стороне. " +
                "В профиле RAW серия отключается: снимается один DNG + JPEG. Если устройство не поддерживает экспокоррекцию, HDR вырождается в один кадр."
        )
    }
}

@Composable
fun ExposureSheetContent(
    settings: AppSettings,
    caps: CameraEngine.CameraCapabilities,
    onUpdate: (AppSettings) -> Unit,
    onPersist: () -> Unit
) {
    val hasRange = caps.evMax > caps.evMin + 0.01f
    val lo = if (hasRange) caps.evMin else -2f
    val hi = if (hasRange) caps.evMax else 2f
    val step = caps.evStep.coerceAtLeast(0.1f)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(
            "Экспокоррекция",
            trailing = String.format(java.util.Locale.US, "%+.1f EV", settings.exposureComp.coerceIn(lo, hi))
        )
        KudSlider(
            value = settings.exposureComp.coerceIn(lo, hi),
            onValueChange = { v ->
                val snapped = (v / step).roundToInt() * step
                onUpdate(settings.copy(exposureComp = snapped.coerceIn(lo, hi)))
            },
            onValueChangeFinished = onPersist,
            valueRange = lo..hi,
            enabled = hasRange,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(text = "−1 EV", onClick = { onUpdate(settings.copy(exposureComp = (settings.exposureComp - step).coerceIn(lo, hi))) }, enabled = hasRange)
            GhostButton(text = "0 EV", onClick = { onUpdate(settings.copy(exposureComp = 0f)) }, enabled = hasRange)
            GhostButton(text = "+1 EV", onClick = { onUpdate(settings.copy(exposureComp = (settings.exposureComp + step).coerceIn(lo, hi))) }, enabled = hasRange)
        }
        InfoNote(
            if (hasRange) "Camera2CameraControl · CONTROL_AE_EXPOSURE_COMPENSATION. Диапазон ${String.format(java.util.Locale.US, "%+.1f…%+.1f EV", lo, hi)}. Сброс в 0 — кнопкой."
            else "Камера не сообщила диапазон экспокоррекции. Слайдер заблокирован, чтобы не создавать видимость работы."
        )
        InfoNote("Быстрый замер экспозиции по точке: коснитесь любого места кадра. Запускается AF + AE в этой точке с учётом кропа и цифрового зума; жёлтый квадрат показывает точку замера.")
    }
}

@Composable
fun GuidesSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SectionLabel("Направляющие", trailing = settings.guides.label)
        GuideStyle.entries.forEach { g ->
            OptionRow(
                title = g.label,
                subtitle = when (g) {
                    GuideStyle.OFF -> "Чистый кадр без линий"
                    GuideStyle.GRID -> "Классическая сетка третей 3×3"
                    GuideStyle.CENTER -> "Центральные оси и круг для симметрии"
                    GuideStyle.GOLDEN -> "Линии золотого сечения 0.382 / 0.618"
                },
                selected = settings.guides == g,
                onClick = { onUpdate(settings.copy(guides = g)) }
            )
        }
        InfoNote("Направляющие рисуются поверх превью и никогда не попадают в сохранённый файл.")
    }
}

@Composable
fun TimerSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Таймер спуска", trailing = if (settings.timerSec == 0) "Выкл" else "${settings.timerSec} с")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(0, 3, 10).forEach { sec ->
                GlassChip(
                    text = if (sec == 0) "Выкл" else "$sec с",
                    selected = settings.timerSec == sec,
                    onClick = { onUpdate(settings.copy(timerSec = sec)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        InfoNote("После нажатия спуска идёт обратный отсчёт крупными цифрами. Таймер работает для фото, портрета и LIVE. Для видео он не применяется.")
    }
}

@Composable
fun FilterSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit, onOpenLut: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SectionLabel("Фильтр · цветокоррекция GLSL", trailing = Filters.byId(settings.filterId).name)
        Filters.presets.forEach { f ->
            OptionRow(
                title = f.name,
                subtitle = f.description,
                selected = settings.filterId == f.id,
                onClick = { onUpdate(settings.copy(filterId = f.id)) },
                leading = {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFFF6C453).copy(alpha = 0.75f + f.params.temperature * 0.2f),
                                        Color(0xFF4D7EA8).copy(alpha = 0.8f),
                                        Color(0xFF161A23)
                                    )
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    )
                }
            )
        }
        AccentButton(
            text = "Открыть LUT-движок",
            onClick = onOpenLut,
            modifier = Modifier.fillMaxWidth()
        )
        InfoNote("Фильтр и LUT складываются: сначала цветокоррекция (температура, оттенок, контраст, насыщенность, fade, тени, света, виньетка, зерно, шарп), затем 3D LUT с выбранной силой. Один и тот же шейдер работает в превью и при сохранении.")
    }
}

@Composable
fun GlassSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SectionLabel("Стекло интерфейса", trailing = settings.glassStyle.label)
        GlassStyle.entries.forEach { g ->
            OptionRow(
                title = g.label,
                subtitle = when (g) {
                    GlassStyle.SOFT -> "Мягкие тёмные панели, тонкая светлая обводка · alpha ${g.panelAlpha}"
                    GlassStyle.FROST -> "Плотнее и матовее, сильнее контраст панелей · alpha ${g.panelAlpha}"
                    GlassStyle.CRYSTAL -> "Прозрачнее, ярче блик и золотая кромка · alpha ${g.panelAlpha}"
                },
                selected = settings.glassStyle == g,
                onClick = { onUpdate(settings.copy(glassStyle = g)) }
            )
        }
        InfoNote("GLASS меняет прозрачность, плотность и обводку всех стеклянных панелей приложения в реальном времени. Это оформление интерфейса, а не оптический фильтр кадра. Настройка входит в профили съёмки (Presets).")
    }
}

@Composable
fun WatermarkSheetContent(settings: AppSettings, onUpdate: (AppSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchRow(
            title = "Водяной знак на фото",
            subtitle = "По умолчанию выключен. Добавляется после LUT, боке и до кодирования файла",
            checked = settings.watermarkEnabled,
            onCheckedChange = { onUpdate(settings.copy(watermarkEnabled = it)) }
        )
        SectionLabel("Положение")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            WatermarkCorner.entries.forEach { c ->
                GlassChip(
                    text = c.label,
                    selected = settings.watermarkCorner == c,
                    onClick = { onUpdate(settings.copy(watermarkCorner = c, watermarkEnabled = true)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        InfoNote("Содержимое подписи: KudryashkaCam · @asiman_dev · @asiman_developer · @asiman.dev. Контакты также всегда доступны в разделе ABOUT. Водяной знак не ставится на видео и не встраивается в DNG.")
    }
}

@Composable
fun AboutSheetContent() {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF232A38), Color(0xFF090A0E))))
                    .border(2.dp, KudGold, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(KudGold)
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF08090C))
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("KudryashkaCam", color = KudText, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
            Text("Dark Liquid Glass Camera · версия ${BuildConfig.VERSION_NAME}", color = KudMuted, fontSize = 12.sp)
        }
        SheetDivider()
        SectionLabel("Автор и контакты")
        SocialRow("Telegram", "@asiman_dev", "https://t.me/asiman_dev") { openUrl(context, it) }
        SocialRow("Telegram-канал", "@asiman_developer", "https://t.me/asiman_developer") { openUrl(context, it) }
        SocialRow("TikTok", "@asiman.dev", "https://www.tiktok.com/@asiman.dev") { openUrl(context, it) }
        SocialRow("Instagram", "@asiman.dev", "https://www.instagram.com/asiman.dev/") { openUrl(context, it) }
        SheetDivider()
        SectionLabel("Что важно знать честно")
        InfoNote("Зум 0.5×…10× — физический/логический зум камеры и максимальная детализация доступными средствами (CameraX + GL). Выше 10× до 150× работает цифровой кроп и реконструкция: локальная AI-модель, если она загружена, иначе интерполяция с резкостью. Это не создаёт деталей, которых не увидел сенсор.")
        InfoNote("LIVE Photo — реальный кольцевой буфер коротких видеофрагментов со звуком (при разрешении на микрофон), полноразмерное фото и склейка вокруг спуска. Формат встраивания — Motion Photo JPEG с XMP; совместимость с Apple «Живыми фото» не гарантируется, внутри приложения связка работает как LIVE.")
        InfoNote("LUT и фильтры применяются к превью и к сохраняемым фото/LIVE. Видео в режиме VIDEO записывается CameraX Recorder; цветокоррекция LUT/фильтра в файл видео не запекается (см. экран качества видео).")
        InfoNote("AI-улучшение — только по нажатию кнопки в просмотрщике. API-ключи и модель хранятся локально в приватной памяти приложения и никуда не отправляются, кроме выбранного вами API. Серверная генерация может изменить мелкие детали; локальная модель зависит от её обучения и лицензии.")
        InfoNote("Приложение не содержит аналитики, рекламы и скрытой телеметрии. Разрешения: камера, микрофон (для звука LIVE/видео), чтение медиа для галереи. Файлы сохраняются в Pictures/KudryashkaCam и Movies/KudryashkaCam.")
        InfoNote("Стек: Kotlin, Jetpack Compose Material 3, CameraX 1.5.3 (Preview/ImageCapture/VideoCapture), OpenGL ES 3.0 + GLSL, MediaExtractor/MediaMuxer, ML Kit Selfie Segmentation, TensorFlow Lite, ONNX Runtime, OkHttp. Сборка APK — GitHub Actions, Java 17.")
    }
}

@Composable
private fun SocialRow(label: String, handle: String, url: String, onClick: (String) -> Unit) {
    Row(
        modifier = glassModifier(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
            .clickable { onClick(url) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = KudMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(handle, color = KudGold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Icon(Icons.Rounded.OpenInNew, contentDescription = "Открыть", tint = KudMuted, modifier = Modifier.size(18.dp))
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ---------------------------------------------------------------------------
// Tools hub
// ---------------------------------------------------------------------------

@Composable
fun ToolsHubContent(
    settings: AppSettings,
    caps: CameraEngine.CameraCapabilities,
    onUpdate: (AppSettings) -> Unit,
    onOpen: (CameraSheet) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Помощники кадра")
        SwitchRow(
            title = "Горизонтальный уровень",
            subtitle = "Акселерометр показывает крен; линия золотая при |крен| < 1.5°",
            checked = settings.levelEnabled,
            onCheckedChange = { onUpdate(settings.copy(levelEnabled = it)) }
        )
        SwitchRow(
            title = "Фокус-пикинг",
            subtitle = "GLSL подсвечивает контрастные границы в превью. В файл не попадает",
            checked = settings.focusPeaking,
            onCheckedChange = { onUpdate(settings.copy(focusPeaking = it)) }
        )
        InfoNote("Быстрый замер экспозиции по точке включён всегда: коснитесь кадра в превью. AF+AE сработают в выбранной точке, с учётом кропа и цифрового зума.")
        SheetDivider()
        SectionLabel("Профили и качество")
        OptionRow(
            title = "Профили съёмки (Presets)",
            subtitle = "LUT + Aspect + качество + Glass + Tools в одном пресете",
            selected = false,
            onClick = { onOpen(CameraSheet.PRESETS) },
            leading = { Icon(Icons.Rounded.Save, contentDescription = null, tint = KudGold) },
            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KudMuted) }
        )
        OptionRow(
            title = "Качество фото",
            subtitle = "${settings.photoProfile.label} · ${settings.photoFormat.label} · качество ${settings.photoQuality}",
            selected = false,
            onClick = { onOpen(CameraSheet.PHOTO_QUALITY) },
            leading = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = KudGold) },
            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KudMuted) }
        )
        OptionRow(
            title = "Качество видео",
            subtitle = "${settings.videoResolution.label} · ${settings.videoFps} fps · ${settings.videoBitrateMbps} Мбит/с",
            selected = false,
            onClick = { onOpen(CameraSheet.VIDEO_QUALITY) },
            leading = { Icon(Icons.Rounded.Videocam, contentDescription = null, tint = KudGold) },
            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KudMuted) }
        )
        OptionRow(
            title = "HDR и ночной стек",
            subtitle = if (settings.hdr || settings.nightStack) "HDR ${if (settings.hdr) "вкл" else "выкл"} · ночной стек ${if (settings.nightStack) "${settings.nightFrames} кадров" else "выкл"}" else "Серия кадров до LUT для деталей и меньшего шума",
            selected = false,
            onClick = { onOpen(CameraSheet.HDR) },
            leading = { Icon(Icons.Rounded.NightsStay, contentDescription = null, tint = KudGold) },
            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KudMuted) }
        )
        OptionRow(
            title = "AI-улучшение · настройки",
            subtitle = "API-ключ и провайдер или локальный файл .tflite / .onnx",
            selected = false,
            onClick = { onOpen(CameraSheet.AI_SETTINGS) },
            leading = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = KudGold) },
            trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KudMuted) }
        )
        InfoNote("RAW: ${if (caps.rawSupported) "поддерживается текущей камерой (DNG + JPEG)" else "не поддерживается текущей камерой — профиль RAW будет сохранять JPEG с предупреждением"}.")
    }
}

// ---------------------------------------------------------------------------
// Quality sheets
// ---------------------------------------------------------------------------

@Composable
fun PhotoQualitySheetContent(
    settings: AppSettings,
    caps: CameraEngine.CameraCapabilities,
    onUpdate: (AppSettings) -> Unit,
    onPersist: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Профиль разрешения", trailing = settings.photoProfile.label)
        PhotoProfile.entries.forEach { p ->
            val supported = p != PhotoProfile.RAW || caps.rawSupported
            OptionRow(
                title = p.label + if (p == PhotoProfile.RAW && !caps.rawSupported) " · не поддерживается" else "",
                subtitle = p.description + when (p) {
                    PhotoProfile.RAW -> " · CameraX OUTPUT_FORMAT_RAW_JPEG: DNG в Pictures/KudryashkaCam/RAW + обработанный кадр"
                    PhotoProfile.MAX -> " · CameraX HIGHEST_AVAILABLE; итоговый размер зависит от сенсора"
                    else -> ""
                },
                selected = settings.photoProfile == p,
                enabled = supported,
                onClick = { onUpdate(settings.copy(photoProfile = p)) }
            )
        }
        if (!caps.rawSupported) {
            InfoNote("Текущая камера не заявила поддержку RAW_JPEG. Профиль RAW заблокирован; если он был выбран пресетом, съёмка идёт в JPEG с предупреждением.")
        }
        SectionLabel("Формат файла", trailing = settings.photoFormat.label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PhotoFormat.entries.forEach { f ->
                val heicOk = f != PhotoFormat.HEIC || BitmapUtils.heicSupported()
                GlassChip(
                    text = if (heicOk) f.label else "HEIC · Android 12+",
                    selected = settings.photoFormat == f,
                    enabled = heicOk,
                    compact = true,
                    onClick = { onUpdate(settings.copy(photoFormat = f)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        SectionLabel("Качество сжатия", trailing = "${settings.photoQuality}%")
        KudSlider(
            value = settings.photoQuality.toFloat(),
            onValueChange = { v -> onUpdate(settings.copy(photoQuality = v.roundToInt().coerceIn(70, 100))) },
            onValueChangeFinished = onPersist,
            valueRange = 70f..100f,
            modifier = Modifier.fillMaxWidth()
        )
        InfoNote(
            "CameraX делает захват в JPEG высокого качества, затем GL-конвейер применяет кроп, фильтр, LUT, боке и водяной знак, после чего кадр кодируется в выбранный формат с указанным качеством. " +
                "PNG — без потерь (качество игнорируется). RAW: DNG сохраняется как есть, обработанный кадр — в выбранном формате. LIVE всегда JPEG."
        )
    }
}

@Composable
fun VideoQualitySheetContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onPersist: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Разрешение видео", trailing = settings.videoResolution.label)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VideoResolution.entries.forEach { r ->
                GlassChip(
                    text = r.label,
                    selected = settings.videoResolution == r,
                    onClick = { onUpdate(settings.copy(videoResolution = r)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        SectionLabel("Частота кадров", trailing = "${settings.videoFps} fps")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(30, 60).forEach { fps ->
                GlassChip(
                    text = "$fps fps",
                    selected = settings.videoFps == fps,
                    onClick = { onUpdate(settings.copy(videoFps = fps)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        SectionLabel("Битрейт", trailing = "${settings.videoBitrateMbps} Мбит/с")
        KudSlider(
            value = settings.videoBitrateMbps.toFloat(),
            onValueChange = { v -> onUpdate(settings.copy(videoBitrateMbps = (v / 2f).roundToInt() * 2)) },
            onValueChangeFinished = onPersist,
            valueRange = 8f..120f,
            modifier = Modifier.fillMaxWidth()
        )
        SwitchRow(
            title = "Стабилизация",
            subtitle = "Preview Stabilization (CameraX 1.4+) и Video Stabilization для Recorder, если камера поддерживает",
            checked = settings.videoStabilization,
            onCheckedChange = { onUpdate(settings.copy(videoStabilization = it)) }
        )
        InfoNote(
            "CameraX Recorder: QualitySelector UHD/HD/FHD с откатом к более низкому качеству, целевой битрейт ${settings.videoBitrateMbps} Мбит/с, " +
                "Aspect 16:9, звук AAC при разрешении RECORD_AUDIO. 60 fps запрашивается как Range(60,60); если устройство не поддерживает, приложение автоматически перестроит сессию на 30 fps и покажет предупреждение."
        )
        InfoNote(
            "Важно: запись видео идёт через CameraX Recorder и сохраняется в Movies/KudryashkaCam. LUT и цветной фильтр применяются к превью и к фото/LIVE; в MP4 видео они не запекаются. Зум в видео — оптический/логический средствами камеры и цифровой кроп превью."
        )
    }
}

@Composable
fun AiSettingsSheetContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onPickLocalModel: () -> Unit,
    modelImporting: Boolean
) {
    AiConfigEditor(
        ai = settings.ai,
        onUpdate = { newAi -> onUpdate(settings.copy(ai = newAi)) },
        onPickLocalModel = onPickLocalModel,
        modelImporting = modelImporting
    )
}

// ---------------------------------------------------------------------------
// Presets
// ---------------------------------------------------------------------------

@Composable
fun PresetsSheetContent(
    presets: List<ShootingPreset>,
    lutNames: Map<String, String>,
    onApply: (ShootingPreset) -> Unit,
    onSaveCurrent: (String) -> Unit,
    onDelete: (ShootingPreset) -> Unit
) {
    var name by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Сохранить текущую связку")
        KudTextField(
            value = name,
            onValueChange = { if (it.length <= 32) name = it },
            label = "Имя пресета (например, «Ночь 10x»)",
            placeholder = "Мой пресет"
        )
        AccentButton(
            text = "Сохранить: LUT + Aspect + качество + Glass + Tools",
            onClick = {
                onSaveCurrent(name)
                name = ""
            },
            enabled = name.isNotBlank(),
            icon = Icons.Rounded.Save,
            modifier = Modifier.fillMaxWidth()
        )
        InfoNote("В пресет входят: LUT и его сила, Aspect, профиль/формат/качество фото, разрешение/FPS/битрейт/стабилизация видео, Glass, фильтр, HDR, LIVE, ночной стек и число кадров, уровень, фокус-пикинг, таймер, водяной знак, сила боке, режим и зум. Вспышка, экспокоррекция, камера и AI-настройки не сохраняются — они зависят от сцены и устройства.")
        SheetDivider()
        SectionLabel("Профили", trailing = "${presets.size}")
        presets.forEach { p ->
            val lut = p.lutId?.let { lutNames[it] ?: "LUT удалён" } ?: "без LUT"
            val tools = buildList {
                if (p.hdr) add("HDR")
                if (p.nightStack) add("Ночной стек ${p.nightFrames}")
                if (p.livePhoto) add("LIVE")
                if (p.levelEnabled) add("Уровень")
                if (p.focusPeaking) add("Пикинг")
                if (p.timerSec > 0) add("Таймер ${p.timerSec}с")
                if (p.watermarkEnabled) add("Водяной знак")
            }.joinToString(", ").ifBlank { "базовые инструменты" }
            val summary = "${p.lutId?.let { "$lut ${p.lutStrength}%" } ?: "LUT выкл."} · ${p.aspect.label} · ${p.photoProfile.label}/${p.photoFormat.label} q${p.photoQuality} · " +
                "${p.videoResolution.label}@${p.videoFps} ${p.videoBitrateMbps}Мбит · Glass ${p.glassStyle.label} · ${Filters.byId(p.filterId).name} · " +
                "${p.mode.label} ${String.format(java.util.Locale.US, "%.1f", p.zoom)}× · $tools · нажмите, чтобы применить"
            OptionRow(
                title = p.name + if (p.builtIn) " · встроенный" else "",
                subtitle = summary,
                selected = false,
                onClick = { onApply(p) },
                trailing = if (p.builtIn) null else ({
                    IconButton(onClick = { onDelete(p) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Удалить пресет", tint = KudDanger, modifier = Modifier.size(18.dp))
                    }
                })
            )
        }
    }
}
