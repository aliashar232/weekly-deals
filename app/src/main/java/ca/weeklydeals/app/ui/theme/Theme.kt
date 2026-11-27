package ca.weeklydeals.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LightGreen = Color(0xFF23664C)
private val LightText = Color(0xFF1D2521)
private val LightMuted = Color(0xFF526058)
private val LightBorder = Color(0xFFD5DCD7)
private val LightSoftGreen = Color(0xFFE8EEE3)

/** The only palette the cover, log-in and PIN reset screens use (design doc 3.3.7). */
internal val DealsLightColors = lightColorScheme(
    primary = LightGreen,
    onPrimary = Color.White,
    primaryContainer = LightSoftGreen,
    onPrimaryContainer = LightGreen,
    secondary = LightGreen,
    onSecondary = Color.White,
    tertiary = Color(0xFF765A28),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF7E6),
    onTertiaryContainer = Color(0xFF755B1B),
    background = Color.White,
    onBackground = LightText,
    surface = Color.White,
    onSurface = LightText,
    surfaceVariant = LightSoftGreen,
    onSurfaceVariant = LightMuted,
    surfaceContainerLow = Color(0xFFF7F9F6),
    surfaceContainer = Color(0xFFF3F4F2),
    surfaceContainerHigh = Color(0xFFF1F2F0),
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFFFECE8),
    onErrorContainer = Color(0xFF9D2B22),
)

internal val PrivateLightColors = DealsLightColors.copy(
    primary = Color(0xFF205440),
    primaryContainer = Color(0xFFDCECE0),
    onPrimaryContainer = Color(0xFF123C2B),
    surface = Color(0xFFF8F8F2),
    background = Color(0xFFF8F8F2),
    surfaceContainerLow = Color(0xFFEEF3EB),
    surfaceContainer = Color(0xFFE7EEE6),
    surfaceContainerHigh = Color(0xFFDFE9DF),
    outline = Color(0xFF748279),
)

private val DarkGreen = Color(0xFFBAD8B9)
private val DarkOnGreen = Color(0xFF06382A)
private val DarkText = Color(0xFFE4E9E5)
private val DarkMuted = Color(0xFFB5C0B9)
private val DarkBorder = Color(0xFF4A5750)
private val DarkSoftGreen = Color(0xFF1F3A2F)
private val DarkBackground = Color(0xFF101C17)

/** The real app in dark mode. Every role the screens read is set, so no default purple shows. */
internal val DealsDarkColors = darkColorScheme(
    primary = DarkGreen,
    onPrimary = DarkOnGreen,
    primaryContainer = DarkSoftGreen,
    onPrimaryContainer = Color(0xFFA9EBCB),
    inversePrimary = LightGreen,
    secondary = DarkGreen,
    onSecondary = DarkOnGreen,
    secondaryContainer = DarkSoftGreen,
    onSecondaryContainer = Color(0xFFA9EBCB),
    tertiary = Color(0xFFE3C27E),
    onTertiary = Color(0xFF3D2E05),
    tertiaryContainer = Color(0xFF3B2F14),
    onTertiaryContainer = Color(0xFFF0DBA6),
    background = DarkBackground,
    onBackground = DarkText,
    surface = DarkBackground,
    onSurface = DarkText,
    surfaceVariant = DarkSoftGreen,
    onSurfaceVariant = DarkMuted,
    surfaceTint = DarkGreen,
    surfaceContainerLowest = Color(0xFF0C0F0E),
    surfaceContainerLow = Color(0xFF171C19),
    surfaceContainer = Color(0xFF1C221F),
    surfaceContainerHigh = Color(0xFF242B27),
    surfaceContainerHighest = Color(0xFF2D3531),
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF5C1A14),
    onErrorContainer = Color(0xFFFFDAD5),
)

// Screens read these names, so a colour never needs to be chosen outside this file.
val DealsGreen: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
val DealsText: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
val DealsMuted: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
val DealsBorder: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outline
val DealsSoftGreen: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primaryContainer
val DealsPanel: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow
val DealsBubble: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainer
val DealsChip: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh
val DealsIncident: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary
val DealsWarning: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiaryContainer
val DealsOnWarning: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onTertiaryContainer
val DealsWarningBorder: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)
val DealsDanger: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.error

/** True when the current screen is dark, for things outside Compose colours such as the map style. */
val DealsIsDark: Boolean @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Nearby services (#48): hospital dots match the red map markers, police the azure ones. */
val DealsHospital: Color @Composable @ReadOnlyComposable get() = if (DealsIsDark) Color(0xFFFF8A80) else Color(0xFFC62828)
val DealsPolice: Color @Composable @ReadOnlyComposable get() = if (DealsIsDark) Color(0xFF8AB4F8) else Color(0xFF1A56B8)
val DealsSafePlace: Color @Composable @ReadOnlyComposable get() = if (DealsIsDark) Color(0xFF81C995) else Color(0xFF1E7B3A)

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
fun WeeklyDealsTheme(darkTheme: Boolean = false, privateScreen: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = when { darkTheme -> DealsDarkColors; privateScreen -> PrivateLightColors; else -> DealsLightColors },
        typography = DealsTypography,
        content = content,
    )
}
