package com.asiman.kudryashkacam.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asiman.kudryashkacam.data.AppSettings
import com.asiman.kudryashkacam.lut.Lut3DData
import com.asiman.kudryashkacam.lut.LutInfo
import com.asiman.kudryashkacam.ui.components.AccentButton
import com.asiman.kudryashkacam.ui.components.GhostButton
import com.asiman.kudryashkacam.ui.components.GlassChip
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.KudSlider
import com.asiman.kudryashkacam.ui.components.KudTextField
import com.asiman.kudryashkacam.ui.components.SectionLabel
import com.asiman.kudryashkacam.ui.components.SheetDivider
import com.asiman.kudryashkacam.ui.theme.KudDanger
import com.asiman.kudryashkacam.ui.theme.KudDim
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudPanel
import com.asiman.kudryashkacam.ui.theme.KudText
import kotlin.math.roundToInt

@Composable
fun LutSheetContent(
    luts: List<LutInfo>,
    settings: AppSettings,
    activeLut: Lut3DData?,
    bypass: Boolean,
    onBypassChange: (Boolean) -> Unit,
    onSelect: (String?) -> Unit,
    onStrength: (Int) -> Unit,
    onStrengthFinished: () -> Unit,
    onImport: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onFavorite: (String) -> Unit
) {
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LutInfo?>(null) }
    var renameText by remember { mutableStateOf("") }

    val shown = remember(luts, onlyFavorites) {
        if (onlyFavorites) luts.filter { it.favorite } else luts
    }
    val activeInfo = luts.firstOrNull { it.id == settings.lutId }
    val canBypass = settings.lutId != null && activeLut != null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(
            "Активный LUT",
            trailing = when {
                settings.lutId == null -> "Выключен"
                activeLut == null -> "Загрузка…"
                else -> activeLut.name
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val holdModifier = if (canBypass) {
                Modifier.pointerInput(settings.lutId, activeLut?.id) {
                    detectTapGestures(
                        onPress = {
                            onBypassChange(true)
                            tryAwaitRelease()
                            onBypassChange(false)
                        }
                    )
                }
            } else Modifier
            Box(
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (canBypass) 1f else 0.4f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (bypass) KudGold.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                    .border(1.dp, if (bypass) KudGold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                    .then(holdModifier)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Compare, contentDescription = null, tint = if (bypass) KudGold else KudText, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bypass) "Показано: ДО (без LUT)" else "Удерживайте: До / После",
                        color = if (bypass) KudGold else KudText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            GhostButton(
                text = if (settings.lutId == null) "Вкл. LUT" else "Выкл. LUT",
                onClick = { onSelect(if (settings.lutId == null) (luts.firstOrNull { it.valid }?.id) else null) },
                enabled = settings.lutId != null || luts.any { it.valid }
            )
        }

        SectionLabel("Сила LUT", trailing = "${settings.lutStrength}%")
        KudSlider(
            value = settings.lutStrength.toFloat(),
            onValueChange = { onStrength(it.roundToInt().coerceIn(0, 100)) },
            onValueChangeFinished = onStrengthFinished,
            valueRange = 0f..100f,
            enabled = canBypass,
            modifier = Modifier.fillMaxWidth()
        )
        InfoNote(
            "Превью и сохранение фото/LIVE используют один и тот же GLSL-шейдер и 3D-текстуру LUT. " +
                "Удерживайте кнопку «До/После», чтобы временно отключить LUT в превью. Сохранение всегда идёт с LUT."
        )

        AccentButton(
            text = "Импортировать .cube или PNG Hald CLUT",
            onClick = onImport,
            icon = Icons.Rounded.UploadFile,
            modifier = Modifier.fillMaxWidth()
        )

        SheetDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(text = "Все · ${luts.size}", selected = !onlyFavorites, compact = true, onClick = { onlyFavorites = false })
                GlassChip(
                    text = "Избранное · ${luts.count { it.favorite }}",
                    selected = onlyFavorites,
                    compact = true,
                    onClick = { onlyFavorites = true }
                )
            }
            if (activeInfo == null && settings.lutId != null) {
                Text("LUT не найден", color = KudDanger, fontSize = 11.sp)
            }
        }

        // "No LUT" entry.
        LutRow(
            name = "Без LUT",
            subtitle = "Только фильтр, цветокоррекция и шарп из шейдера",
            selected = settings.lutId == null,
            valid = true,
            builtIn = true,
            favorite = false,
            sourceTag = "OFF",
            onClick = { onSelect(null) },
            onFavorite = null,
            onRename = null,
            onDelete = null
        )

        if (shown.isEmpty()) {
            InfoNote(if (onlyFavorites) "В избранном пока пусто. Нажмите ☆ у любого LUT." else "Список LUT пуст. Импортируйте .cube или PNG Hald.")
        }

        shown.forEach { info ->
            LutRow(
                name = info.name,
                subtitle = if (!info.valid) {
                    "Ошибка: ${info.error ?: "файл повреждён"}"
                } else {
                    buildString {
                        append("${info.size}³ узлов · ${info.source.label}")
                        if (info.memoryBytes > 0) append(" · ${"%.1f".format(java.util.Locale.US, info.memoryBytes / 1048576f)} МБ GPU")
                    }
                },
                selected = settings.lutId == info.id,
                valid = info.valid,
                builtIn = info.builtIn,
                favorite = info.favorite,
                sourceTag = when (info.source) {
                    com.asiman.kudryashkacam.lut.LutSource.BUILTIN -> "IN"
                    com.asiman.kudryashkacam.lut.LutSource.CUBE -> "CUBE"
                    com.asiman.kudryashkacam.lut.LutSource.HALD_PNG -> "HALD"
                },
                onClick = { if (info.valid) onSelect(info.id) },
                onFavorite = { onFavorite(info.id) },
                onRename = {
                    renameTarget = info
                    renameText = info.name
                },
                onDelete = if (info.builtIn) null else ({ onDelete(info.id) })
            )
        }
        InfoNote(
            "Импорт проверяет файл до сохранения: .cube — 3D LUT (2…128 узлов, строк ровно size³, без NaN), " +
                "PNG — квадратная Hald-сетка (level 2…12, стороны 8…1728 px). Битые и 1D LUT отклоняются с понятной ошибкой. " +
                "Встроенные пресеты: Кино, Чистый контраст, Ночь, Портрет, Плёнка — их можно переименовать и добавить в избранное, но нельзя удалить."
        )
    }

    val target = renameTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = KudPanel,
            titleContentColor = KudText,
            textContentColor = KudText,
            title = { Text("Переименовать LUT", fontWeight = FontWeight.Bold) },
            text = {
                KudTextField(
                    value = renameText,
                    onValueChange = { if (it.length <= 32) renameText = it },
                    label = "Новое имя (до 32 символов)"
                )
            },
            confirmButton = {
                AccentButton(
                    text = "Сохранить",
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRename(target.id, renameText)
                        renameTarget = null
                    }
                )
            },
            dismissButton = {
                GhostButton(text = "Отмена", onClick = { renameTarget = null })
            }
        )
    }
}

@Composable
private fun LutRow(
    name: String,
    subtitle: String,
    selected: Boolean,
    valid: Boolean,
    builtIn: Boolean,
    favorite: Boolean,
    sourceTag: String,
    onClick: () -> Unit,
    onFavorite: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (valid) 1f else 0.72f)
            .clip(shape)
            .background(if (selected) KudGold.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (selected) KudGold.copy(alpha = 0.66f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable(enabled = valid, onClick = onClick)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            if (selected) KudGold.copy(alpha = 0.85f) else Color(0xFF3C4658),
                            Color(0xFF151922),
                            if (valid) Color(0xFF6A5222) else KudDanger.copy(alpha = 0.5f)
                        )
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (valid) sourceTag.take(2) else "!",
                color = if (selected) Color(0xFF1B1405) else KudText.copy(alpha = 0.85f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = name,
                    color = if (selected) KudGold else if (valid) KudText else KudDanger,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (builtIn && valid) {
                    Text("ВСТРОЕННЫЙ", color = KudDim, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = if (valid) KudMuted else KudDanger,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onFavorite != null) {
            IconButton(onClick = onFavorite, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (favorite) "Убрать из избранного" else "В избранное",
                    tint = if (favorite) KudGold else KudMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (onRename != null) {
            IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "Переименовать", tint = KudMuted, modifier = Modifier.size(18.dp))
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "Удалить", tint = KudDanger, modifier = Modifier.size(18.dp))
            }
        }
    }
}
