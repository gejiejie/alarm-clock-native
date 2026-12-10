package com.example.alarmclock.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// 深色主题 + 青绿强调色
val BgColor = Color(0xFF0D1117)
val SurfaceColor = Color(0xFF161B22)
val SurfaceHigh = Color(0xFF21262D)
val AccentColor = Color(0xFF00D4AA)
val TextPrimaryColor = Color(0xFFE6EDF3)
val TextSecondaryColor = Color(0xFF8B949E)
val DangerColor = Color(0xFFF85149)
val WarningColor = Color(0xFFD29922)

private val AlarmColorScheme = darkColorScheme(
    primary = AccentColor,
    onPrimary = Color(0xFF00201A),
    secondary = AccentColor,
    onSecondary = Color(0xFF00201A),
    background = BgColor,
    onBackground = TextPrimaryColor,
    surface = SurfaceColor,
    onSurface = TextPrimaryColor,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = TextSecondaryColor,
    error = DangerColor,
    onError = Color.White
)

private val AlarmTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 72.sp,
        fontWeight = FontWeight.Light,
        letterSpacing = (-2).sp
    ),
    headlineMedium = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontSize = 12.sp)
)

@Composable
fun AlarmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AlarmColorScheme,
        typography = AlarmTypography,
        content = content
    )
}
