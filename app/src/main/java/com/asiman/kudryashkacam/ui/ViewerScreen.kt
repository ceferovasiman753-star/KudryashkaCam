package com.asiman.kudryashkacam.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asiman.kudryashkacam.AppViewModel
import com.asiman.kudryashkacam.data.AiEnhanceMode
import com.asiman.kudryashkacam.data.GalleryItem
import com.asiman.kudryashkacam.data.GalleryType
import com.asiman.kudryashkacam.ui.components.AccentButton
import com.asiman.kudryashkacam.ui.components.GhostButton
import com.asiman.kudryashkacam.ui.components.GlassBottomSheet
import com.asiman.kudryashkacam.ui.components.GlassChip
import com.asiman.kudryashkacam.ui.components.GlassIconButton
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.ProvideGlass
import com.asiman.kudryashkacam.ui.components.SectionLabel
import com.asiman.kudryashkacam.ui.components.SwitchRow
import com.asiman.kudryashkacam.ui.sheets.AiConfigEditor
import com.asiman.kudryashkacam.ui.theme.KudBlack
import com.asiman.kudryashkacam.ui.theme.KudDanger
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudPanel
import com.asiman.kudryashkacam.ui.theme.KudText
import com.asiman.kudryashkacam.util.BitmapUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ViewerScreen(
    vm: AppViewModel,
    item: GalleryItem,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val gallery by vm.gallery.collectAsStateWithLifecycle()

    // If the item is removed (or the gallery refreshes after AI copy), keep showing the same URI.
    val liveItem = remember(item.uri) { item }

    var photoBitmap by remember(liveItem.uri) { mutableStateOf<Bitmap?>(null) }
    var photoLoading by remember(liveItem.uri) { mutableStateOf(true) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var modelImporting by remember { mutableStateOf(false) }

    // AI state
    var aiUseApi by remember { mutableStateOf(true) }
    var aiMode by remember { mutableStateOf(AiEnhanceMode.UPSCALE) }
    var aiBusy by remember { mutableStateOf(false) }
    var aiProgress by remember { mutableStateOf("") }
    var aiError by remember { mutableStateOf<String?>(null) }
    var enhancedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var enhancedLabel by remember { mutableStateOf("") }
    var enhancedNote by remember { mutableStateOf("") }
    var saveBusy by remember { mutableStateOf(false) }

    // LIVE playback
    var livePlaying by remember { mutableStateOf(false) }

    // Image zoom/pan
    var scale by remember(liveItem.uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(liveItem.uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(liveItem.uri) { mutableFloatStateOf(0f) }

    val modelLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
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

    BackHandler(onBack = onBack)

    // Load still image once.
    LaunchedEffect(liveItem.uri, liveItem.type) {
        if (liveItem.type == GalleryType.IMAGE) {
            photoLoading = true
            val bmp = withContext(Dispatchers.IO) { BitmapUtils.decodeUpright(context, liveItem.uri, 2400) }
            photoBitmap = bmp
            photoLoading = false
        } else {
            photoLoading = false
        }
    }

    // Shared helper for the AI call.
    fun runEnhance() {
        if (aiBusy) return
        val source = photoBitmap
        if (source == null) {
            aiError = "Изображение ещё не загружено"
            return
        }
        aiBusy = true
        aiError = null
        aiProgress = "Подготовка…"
        scope.launch {
            try {
                val res = vm.enhanceImage(source, aiUseApi, aiMode) { stage -> aiProgress = stage }
                enhancedBitmap = res.bitmap
                enhancedLabel = res.engineLabel
                enhancedNote = res.note
                aiProgress = ""
            } catch (e: Exception) {
                aiError = e.message ?: "Ошибка AI-улучшения"
            } finally {
                aiBusy = false
            }
        }
    }

    ProvideGlass(settings.glassStyle) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KudBlack)
        ) {
            // Media area
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    liveItem.type == GalleryType.VIDEO -> {
                        VideoPlayerView(
                            uri = liveItem.uri,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    liveItem.isLive && livePlaying && liveItem.motionUri != null -> {
                        VideoPlayerView(
                            uri = liveItem.motionUri,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    photoBitmap != null -> {
                        Image(
                            bitmap = photoBitmap!!.asImageBitmap(),
                            contentDescription = liveItem.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(liveItem.uri) {
                                    detectTransformGestures { _, pan, zoomChange, _ ->
                                        val newScale = (scale * zoomChange).coerceIn(1f, 6f)
                                        scale = newScale
                                        if (newScale > 1f) {
                                            offsetX += pan.x
                                            offsetY += pan.y
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                        )
                    }
                    photoLoading -> {
                        Text("Загрузка…", color = KudMuted, fontSize = 13.sp)
                    }
                    else -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = KudMuted, modifier = Modifier.size(46.dp))
                            Text("Не удалось открыть файл", color = KudMuted, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Top bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassIconButton(
                        icon = Icons.Rounded.ArrowBack,
                        contentDescription = "Назад",
                        onClick = onBack,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = liveItem.displayName,
                            color = KudText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        val meta = buildString {
                            append(formatDate(liveItem.dateTaken))
                            if (liveItem.width > 0 && liveItem.height > 0) append(" · ${liveItem.width}×${liveItem.height}")
                            if (liveItem.sizeBytes > 0) append(" · ${formatBytes(liveItem.sizeBytes)}")
                            if (liveItem.type == GalleryType.VIDEO) append(" · ${formatDuration(liveItem.durationMs)}")
                        }
                        Text(meta, color = KudMuted, fontSize = 10.sp, maxLines = 1)
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.CloudUpload,
                        contentDescription = "Поделиться",
                        onClick = { shareItem(context, liveItem) },
                        size = 40.dp,
                        iconSize = 19.dp
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.Delete,
                        contentDescription = "Удалить",
                        onClick = { showDeleteDialog = true },
                        size = 40.dp,
                        iconSize = 19.dp,
                        tint = KudDanger
                    )
                }

                if (liveItem.isLive) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        GlassChip(
                            text = if (livePlaying) "LIVE · играет" else "LIVE · фото",
                            selected = livePlaying,
                            compact = true,
                            onClick = { livePlaying = !livePlaying }
                        )
                    }
                }

                if (enhancedBitmap != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        GlassChip(
                            text = "До / После",
                            selected = true,
                            compact = true,
                            onClick = { }
                        )
                    }
                }
            }

            // Bottom bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (liveItem.type == GalleryType.IMAGE) {
                    val canEnhance = photoBitmap != null
                    AccentButton(
                        text = when {
                            aiBusy -> aiProgress.ifBlank { "AI работает…" }
                            !canEnhance -> "AI Enhance · загрузка…"
                            else -> "AI Enhance · Улучшить"
                        },
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = canEnhance && !aiBusy,
                        onClick = { showAiSheet = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    InfoNote("AI-улучшение доступно для фото. Для видео оно не поддерживается: откройте кадр или видеофайл в другом приложении.")
                }
                if (aiError != null) {
                    InfoNote("Ошибка AI: ${aiError}", color = KudDanger)
                }
            }
        }

        // AI sheet
        if (showAiSheet) {
            GlassBottomSheet(
                title = "AI Enhance",
                subtitle = "Улучшение существующего фото по кнопке",
                onDismiss = { if (!aiBusy) showAiSheet = false },
                scrimAlpha = 0.24f,
                maxHeightFraction = 0.92f
            ) {
                if (liveItem.type != GalleryType.IMAGE) {
                    InfoNote("AI-улучшение работает только с фото.")
                    return@GlassBottomSheet
                }
                SectionLabel("Режим улучшения", trailing = aiMode.label)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Transparent)
                    ) {}
                }
                // Modes as chips in two rows of two.
                AiEnhanceMode.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { m ->
                            GlassChip(
                                text = m.label,
                                selected = aiMode == m,
                                enabled = !aiBusy,
                                onClick = { aiMode = m },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = "Способ A · API по ключу",
                    subtitle = if (aiUseApi) "Запрос уходит на выбранный вами API" else "Включено: локальная модель ниже",
                    checked = aiUseApi,
                    onCheckedChange = { if (!aiBusy) aiUseApi = it }
                )
                if (aiUseApi) {
                    AiConfigEditor(
                        ai = settings.ai,
                        onUpdate = { newAi -> vm.update({ it.copy(ai = newAi) }) },
                        onPickLocalModel = { modelLauncher.launch(arrayOf("*/*")) },
                        modelImporting = modelImporting
                    )
                } else {
                    AiConfigEditor(
                        ai = settings.ai,
                        onUpdate = { newAi -> vm.update({ it.copy(ai = newAi) }) },
                        onPickLocalModel = { modelLauncher.launch(arrayOf("*/*")) },
                        modelImporting = modelImporting
                    )
                }

                Spacer(Modifier.height(10.dp))
                if (aiBusy) {
                    InfoNote(aiProgress.ifBlank { "AI работает…" }, color = KudGold)
                }
                if (aiError != null) {
                    InfoNote("Ошибка: $aiError", color = KudDanger)
                }
                AccentButton(
                    text = when {
                        aiBusy -> aiProgress.ifBlank { "Обработка…" }
                        enhancedBitmap != null -> "Улучшить ещё раз"
                        else -> "Улучшить"
                    },
                    icon = Icons.Rounded.AutoAwesome,
                    enabled = !aiBusy && photoBitmap != null,
                    onClick = { runEnhance() },
                    modifier = Modifier.fillMaxWidth()
                )
                InfoNote(
                    "Исходник не изменяется. После сравнения «До/После» нажмите «Сохранить копию», " +
                        "чтобы записать улучшенный JPEG рядом с оригиналом (имя …_AI_XXXXXX.jpg)."
                )
            }
        }

        // Before / After result overlay
        val enhanced = enhancedBitmap
        if (enhanced != null) {
            BeforeAfterOverlay(
                original = photoBitmap,
                enhanced = enhanced,
                engineLabel = enhancedLabel,
                note = enhancedNote,
                saveBusy = saveBusy,
                onClose = { enhancedBitmap = null },
                onRetry = {
                    enhancedBitmap = null
                    if (!aiBusy) showAiSheet = true
                },
                onSave = {
                    if (saveBusy) return@BeforeAfterOverlay
                    saveBusy = true
                    scope.launch {
                        try {
                            vm.saveEnhancedCopy(liveItem, enhanced, enhancedLabel)
                        } finally {
                            saveBusy = false
                        }
                    }
                }
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = KudPanel,
            title = { Text("Удалить файл?", color = KudText) },
            text = {
                Text(
                    "Будет удалён «${liveItem.displayName}»${if (liveItem.isLive) " вместе со скрытым motion-фрагментом LIVE" else ""}. Это действие нельзя отменить.",
                    color = KudMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    vm.deleteGalleryItem(liveItem)
                    onBack()
                }) {
                    Text("Удалить", color = KudDanger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Отмена", color = KudText)
                }
            }
        )
    }
}

@Composable
private fun VideoPlayerView(uri: android.net.Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        modifier = modifier
    )
}

@Composable
private fun BeforeAfterOverlay(
    original: Bitmap?,
    enhanced: Bitmap,
    engineLabel: String,
    note: String,
    saveBusy: Boolean,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit
) {
    var fraction by remember { mutableFloatStateOf(0.5f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f))
        ) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("До / После · AI", color = KudGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(engineLabel, color = KudMuted, fontSize = 11.sp, maxLines = 1)
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Закрыть сравнение",
                        onClick = onClose,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                }

                // Comparison image
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .onSizeChanged { boxSize = it }
                        .pointerInput(original, enhanced) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val w = size.width.coerceAtLeast(1)
                                fraction = (change.position.x / w).coerceIn(0.02f, 0.98f)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (original != null) {
                        Image(
                            bitmap = original.asImageBitmap(),
                            contentDescription = "До",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    // After image clipped to the right of the divider.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { clip = true }
                    ) {
                        if (original != null) {
                            // Clip the enhanced bitmap to [fraction, 1].
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(ClipRightFraction(fraction))
                            ) {
                                Image(
                                    bitmap = enhanced.asImageBitmap(),
                                    contentDescription = "После",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            Image(
                                bitmap = enhanced.asImageBitmap(),
                                contentDescription = "После",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    if (original != null) {
                        val x = (boxSize.width * fraction).roundToInt()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(boxSize) { }
                        ) {
                            // Divider line + handle
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawDividerAt(x)
                            )
                        }
                        Text(
                            "ДО",
                            color = KudText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                        Text(
                            "ПОСЛЕ",
                            color = KudGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                // Info + actions
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${if (original != null) "Сдвигайте разделитель, чтобы сравнить кадры" else "Улучшенный кадр"} · ${enhanced.width}×${enhanced.height}",
                        color = KudMuted,
                        fontSize = 11.sp
                    )
                    if (note.isNotBlank()) {
                        InfoNote(note)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GhostButton(
                            text = "Ещё раз",
                            onClick = onRetry,
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.AutoAwesome
                        )
                        AccentButton(
                            text = if (saveBusy) "Сохранение…" else "Сохранить копию",
                            icon = Icons.Rounded.Save,
                            enabled = !saveBusy,
                            onClick = onSave,
                            modifier = Modifier.weight(1.4f)
                        )
                    }
                    InfoNote("Копия сохраняется рядом с оригиналом с суффиксом _AI_ и не заменяет исходный файл.")
                }
            }
        }
    }
}

/** Clip shape that keeps only the part of a composable to the right of [fraction]. */
private fun ClipRightFraction(fraction: Float) = object : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val left = size.width * fraction.coerceIn(0f, 1f)
        return androidx.compose.ui.graphics.Outline.Rectangle(
            androidx.compose.ui.geometry.Rect(left = left, top = 0f, right = size.width, bottom = size.height)
        )
    }
}

private fun Modifier.drawDividerAt(x: Int): Modifier = this.then(
    Modifier.drawBehind {
        drawLine(
            color = Color.White,
            start = Offset(x.toFloat(), 0f),
            end = Offset(x.toFloat(), size.height),
            strokeWidth = 2.dp.toPx()
        )
        drawCircle(
            color = Color.White,
            radius = 11.dp.toPx(),
            center = Offset(x.toFloat(), size.height / 2f)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = 11.dp.toPx(),
            center = Offset(x.toFloat(), size.height / 2f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
        )
    }
)

private fun shareItem(context: Context, item: GalleryItem) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { if (item.type == GalleryType.VIDEO) "video/mp4" else "image/jpeg" }
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться ${item.displayName}"))
    }.onFailure {
        Toast.makeText(context, "Не удалось открыть меню «Поделиться»: ${it.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun formatDate(ms: Long): String {
    if (ms <= 0) return "—"
    return runCatching {
        val fmt = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
        fmt.format(java.util.Date(ms))
    }.getOrDefault("—")
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 Б"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.0f КБ", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f МБ", mb)
}
