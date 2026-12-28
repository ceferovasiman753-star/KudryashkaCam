package com.asiman.kudryashkacam.ui.sheets

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asiman.kudryashkacam.data.AiProvider
import com.asiman.kudryashkacam.data.AiSettings
import com.asiman.kudryashkacam.data.LocalEngine
import com.asiman.kudryashkacam.ui.components.AccentButton
import com.asiman.kudryashkacam.ui.components.GhostButton
import com.asiman.kudryashkacam.ui.components.GlassChip
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.KudSlider
import com.asiman.kudryashkacam.ui.components.KudTextField
import com.asiman.kudryashkacam.ui.components.SectionLabel
import com.asiman.kudryashkacam.ui.components.SheetDivider
import com.asiman.kudryashkacam.ui.components.SwitchRow
import com.asiman.kudryashkacam.ui.components.glassModifier
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudText
import kotlin.math.roundToInt

/**
 * Shared AI settings editor for the camera tools sheet and the gallery "AI Enhance" sheet.
 * API keys stay in the app's private SharedPreferences and are sent only to the chosen endpoint.
 */
@Composable
fun AiConfigEditor(
    ai: AiSettings,
    onUpdate: (AiSettings) -> Unit,
    onPickLocalModel: () -> Unit,
    modifier: Modifier = Modifier,
    modelImporting: Boolean = false
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Способ A · API по ключу")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiProvider.entries.forEach { p ->
                GlassChip(
                    text = p.label,
                    selected = ai.provider == p,
                    compact = true,
                    onClick = {
                        onUpdate(
                            ai.copy(
                                provider = p,
                                baseUrl = p.defaultBaseUrl,
                                model = p.defaultModel
                            )
                        )
                    }
                )
            }
        }
        KudTextField(
            value = ai.baseUrl,
            onValueChange = { onUpdate(ai.copy(baseUrl = it)) },
            label = if (ai.provider == AiProvider.CUSTOM_REST) "Endpoint (полный URL)" else "Base URL",
            placeholder = ai.provider.defaultBaseUrl
        )
        KudTextField(
            value = ai.model,
            onValueChange = { onUpdate(ai.copy(model = it)) },
            label = "Модель",
            placeholder = ai.provider.defaultModel
        )
        KudTextField(
            value = ai.apiKey(),
            onValueChange = { key ->
                val map = ai.apiKeys.toMutableMap()
                map[ai.provider] = key
                onUpdate(ai.copy(apiKeys = map))
            },
            label = "API-ключ · ${ai.provider.label}",
            placeholder = "Вставьте свой ключ",
            visualTransformation = PasswordVisualTransformation()
        )
        InfoNote(ai.provider.hint)
        Spacer(Modifier.height(2.dp))

        SheetDivider()
        SectionLabel("Способ B · локальный файл модели")
        Row(
            modifier = glassModifier(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = ai.localModelName ?: "Модель не загружена",
                    color = if (ai.localModelName != null) KudGold else KudText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = ai.localModelPath?.let { "Скопирована в приватную папку приложения" } ?: "Нужен файл .tflite или .onnx (image-to-image / super-resolution)",
                    color = KudMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
        AccentButton(
            text = if (modelImporting) "Загрузка модели…" else "Загрузить модель (.tflite / .onnx)",
            onClick = onPickLocalModel,
            enabled = !modelImporting,
            modifier = Modifier.fillMaxWidth()
        )
        SectionLabel("Движок модели")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            LocalEngine.entries.forEach { e ->
                GlassChip(
                    text = e.label,
                    selected = ai.localEngine == e,
                    compact = true,
                    onClick = { onUpdate(ai.copy(localEngine = e)) }
                )
            }
        }
        SectionLabel("Масштаб для апскейла", trailing = "×${ai.localScale}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(text = "×2", selected = ai.localScale == 2, onClick = { onUpdate(ai.copy(localScale = 2)) })
            GlassChip(text = "×4", selected = ai.localScale == 4, onClick = { onUpdate(ai.copy(localScale = 4)) })
            Text(
                text = "Если у модели фиксированный выход, её масштаб имеет приоритет",
                color = KudMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
        }
        SectionLabel("Размер тайла", trailing = "${ai.localTileSize} px")
        KudSlider(
            value = ai.localTileSize.toFloat(),
            onValueChange = { v -> onUpdate(ai.copy(localTileSize = (v / 8f).roundToInt() * 8)) },
            valueRange = 64f..512f,
            modifier = Modifier.fillMaxWidth()
        )
        SectionLabel("Перекрытие тайлов", trailing = "${ai.localTileOverlap} px")
        KudSlider(
            value = ai.localTileOverlap.toFloat(),
            onValueChange = { v -> onUpdate(ai.copy(localTileOverlap = v.roundToInt().coerceIn(0, 48))) },
            valueRange = 0f..48f,
            modifier = Modifier.fillMaxWidth()
        )
        SwitchRow(
            title = "Использовать локальную модель для сверхзума >10×",
            subtitle = "При съёмке 10×–150× центральный кроп уходит в модель. Если модель не загружена или упала — интерполяция + резкость, без выдачи за AI.",
            checked = ai.localUseForSuperZoom,
            onCheckedChange = { onUpdate(ai.copy(localUseForSuperZoom = it)) }
        )
        InfoNote(
            "Локальный движок: TFLite (FLOAT32/UINT8, RGB) и ONNX Runtime (FLOAT32, RGB). Поддерживаются NCHW и NHWC, " +
                "статические и динамические размеры. Выход ограничен 3072 px по длинной стороне, чтобы не переполнить память телефона. " +
                "Проверьте лицензию скачанной модели. API-запросы уходят только по нажатию «Улучшить»."
        )
    }
}
