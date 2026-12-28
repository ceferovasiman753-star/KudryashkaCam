package com.asiman.kudryashkacam.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.asiman.kudryashkacam.data.GlassStyle
import com.asiman.kudryashkacam.ui.theme.KudBlack
import com.asiman.kudryashkacam.ui.theme.KudDanger
import com.asiman.kudryashkacam.ui.theme.KudDim
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudText
import kotlin.math.roundToInt

val LocalGlassStyle = compositionLocalOf { GlassStyle.SOFT }

@Composable
fun ProvideGlass(style: GlassStyle, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassStyle provides style, content = content)
}

@Composable
fun glassModifier(
    modifier: Modifier = Modifier,
    style: GlassStyle = LocalGlassStyle.current,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color(0xFF0C0E13),
    accent: Color = KudGold
): Modifier {
    val topAlpha = (style.panelAlpha * 0.22f).coerceIn(0.08f, 0.22f)
    val midAlpha = style.panelAlpha.coerceIn(0.35f, 0.86f)
    val bottomAlpha = (style.panelAlpha + 0.10f).coerceIn(0.45f, 0.94f)
    val highlight = style.borderAlpha.coerceIn(0.10f, 0.42f)
    return modifier
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = topAlpha),
                    tint.copy(alpha = midAlpha),
                    Color(0xFF06070A).copy(alpha = bottomAlpha)
                )
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = highlight * 1.55f),
                    Color.White.copy(alpha = highlight * 0.42f),
                    accent.copy(alpha = 0.28f + highlight * 0.3f)
                )
            ),
            shape = shape
        )
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    style: GlassStyle = LocalGlassStyle.current,
    shape: Shape = RoundedCornerShape(24.dp),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = glassModifier(modifier, style, shape).padding(contentPadding),
        content = content
    )
}

@Composable
fun GlassChip(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    accent: Color = KudGold,
    compact: Boolean = false
) {
    val shape = RoundedCornerShape(100.dp)
    val bg = when {
        selected -> Brush.horizontalGradient(listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.12f)))
        else -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.085f), Color.White.copy(alpha = 0.035f)))
    }
    val borderColor = if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f)
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 13.dp, vertical = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (selected) accent else KudText.copy(alpha = 0.86f),
                modifier = Modifier.size(if (compact) 13.dp else 15.dp)
            )
        }
        Text(
            text = text,
            color = if (selected) accent else KudText.copy(alpha = 0.90f),
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    tint: Color = KudText,
    active: Boolean = false,
    container: Boolean = true,
    style: GlassStyle = LocalGlassStyle.current
) {
    val bg = if (active) KudGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.055f)
    val border = if (active) KudGold.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.16f)
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .then(if (container) Modifier.background(bg).border(1.dp, border, CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) KudGold else tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text.uppercase(),
            color = KudMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )
        if (trailing != null) {
            Text(text = trailing, color = KudGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, color: Color = KudMuted) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(KudGold)
        )
        Text(text = text, color = color, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    danger: Boolean = false,
    style: GlassStyle = LocalGlassStyle.current
) {
    val shape = RoundedCornerShape(16.dp)
    val base = if (danger) KudDanger else KudGold
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(base, if (danger) Color(0xFFD53B45) else KudGold.copy(alpha = 0.80f)))
    } else {
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f)))
    }
    Row(
        modifier = modifier
            .clip(shape)
            .background(brush)
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.22f else 0.10f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) Color(0xFF1B1405) else KudMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = if (enabled) Color(0xFF1B1405) else KudMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tint: Color = KudText
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.055f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text = text, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun KudSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val offset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = tween(180),
        label = "switchOffset"
    )
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(100.dp))
            .background(if (checked) KudGold.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f))
            .border(1.dp, if (checked) KudGold else Color.White.copy(alpha = 0.20f), RoundedCornerShape(100.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
    ) {
        Box(
            modifier = Modifier
                .offset(x = offset, y = 3.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) Color(0xFF1B1405) else Color.White.copy(alpha = 0.82f))
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = KudText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = KudMuted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        KudSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
fun KudSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true
) {
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        modifier = modifier.alpha(if (enabled) 1f else 0.4f),
        enabled = enabled,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = KudGold,
            activeTrackColor = KudGold,
            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = KudDim,
            disabledActiveTrackColor = KudDim,
            disabledInactiveTrackColor = Color.White.copy(alpha = 0.08f)
        )
    )
}

@Composable
fun KudTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f),
        enabled = enabled,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = if (placeholder != null) ({ Text(placeholder, color = KudDim, fontSize = 13.sp) }) else null,
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(14.dp),
        textStyle = androidx.compose.ui.text.TextStyle(color = KudText, fontSize = 14.sp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = KudText,
            unfocusedTextColor = KudText,
            disabledTextColor = KudMuted,
            cursorColor = KudGold,
            focusedBorderColor = KudGold,
            unfocusedBorderColor = Color.White.copy(alpha = 0.20f),
            disabledBorderColor = Color.White.copy(alpha = 0.12f),
            focusedLabelColor = KudGold,
            unfocusedLabelColor = KudMuted,
            disabledLabelColor = KudDim,
            focusedContainerColor = Color(0x55000000),
            unfocusedContainerColor = Color(0x33000000),
            disabledContainerColor = Color(0x22000000),
            focusedPlaceholderColor = KudDim,
            unfocusedPlaceholderColor = KudDim
        )
    )
}

@Composable
fun OptionRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f)
            .clip(shape)
            .background(if (selected) KudGold.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (selected) KudGold.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leading != null) leading()
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) KudGold else KudText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = KudMuted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        if (trailing != null) trailing()
    }
}

/**
 * Full-screen glass bottom sheet. Content scrolls when it is taller than [maxHeightFraction].
 */
@Composable
fun GlassBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    maxHeightFraction: Float = 0.86f,
    scrimAlpha: Float = 0.34f,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val maxHeight = (LocalConfiguration.current.screenHeightDp * maxHeightFraction).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .clickable(onClick = onDismiss)
        ) {
            GlassPanel(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .padding(horizontal = 8.dp)
                    .navigationBarsPadding()
                    .pointerInput(Unit) { detectTapGestures { } },
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (scrollable) Modifier.verticalScroll(rememberScrollState())
                            else Modifier
                        )
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 22.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp)
                            .size(width = 42.dp, height = 4.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = KudText,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(text = subtitle, color = KudMuted, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = KudMuted, modifier = Modifier.size(22.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    content()
                }
            }
        }
    }
}

@Composable
fun RowScope.EqualChip(text: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    GlassChip(
        text = text,
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f)
    )
}

@Composable
fun SheetDivider() {
    Spacer(Modifier.height(14.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.07f))
    )
    Spacer(Modifier.height(14.dp))
}
