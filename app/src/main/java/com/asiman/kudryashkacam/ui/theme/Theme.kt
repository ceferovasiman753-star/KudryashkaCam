package com.asiman.kudryashkacam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val KudBlack = Color(0xFF050506)
val KudBackground = Color(0xFF08090C)
val KudPanel = Color(0xFF11141B)
val KudPanelSoft = Color(0xFF171B24)
val KudGold = Color(0xFFF6C453)
val KudGoldDeep = Color(0xFFD99A2B)
val KudText = Color(0xFFF5F5F7)
val KudMuted = Color(0xFF9AA1AD)
val KudDim = Color(0xFF666D78)
val KudDanger = Color(0xFFFF5F62)
val KudGreen = Color(0xFF63D28A)

private val KudColors = darkColorScheme(
    primary = KudGold,
    onPrimary = Color(0xFF1B1405),
    primaryContainer = Color(0xFF3B2E12),
    onPrimaryContainer = KudGold,
    secondary = KudGold,
    onSecondary = Color(0xFF1B1405),
    background = KudBlack,
    onBackground = KudText,
    surface = KudPanel,
    onSurface = KudText,
    surfaceVariant = KudPanelSoft,
    onSurfaceVariant = KudMuted,
    outline = Color(0x33FFFFFF),
    error = KudDanger,
    onError = Color.White
)

private val KudTypography = Typography(
    displayLarge = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
)

@Composable
fun KudryashkaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KudColors,
        typography = KudTypography,
        content = content
    )
}
