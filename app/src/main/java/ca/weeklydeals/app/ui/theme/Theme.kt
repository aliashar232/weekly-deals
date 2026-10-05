package ca.weeklydeals.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val DealsGreen = Color(0xFF23664C)
val DealsText = Color(0xFF1D2521)
val DealsMuted = Color(0xFF65716A)
val DealsBorder = Color(0xFFD5DCD7)
val DealsSoftGreen = Color(0xFFF0F6F2)

private val DealsColors = lightColorScheme(
    primary = DealsGreen,
    onPrimary = Color.White,
    primaryContainer = DealsSoftGreen,
    onPrimaryContainer = DealsGreen,
    secondary = DealsGreen,
    onSecondary = Color.White,
    background = Color.White,
    onBackground = DealsText,
    surface = Color.White,
    onSurface = DealsText,
    surfaceVariant = DealsSoftGreen,
    onSurfaceVariant = DealsMuted,
    outline = DealsBorder,
    outlineVariant = DealsBorder,
)

private val DealsTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

@Composable
fun WeeklyDealsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DealsColors,
        typography = DealsTypography,
        content = content,
    )
}
