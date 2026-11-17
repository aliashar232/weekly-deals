package ca.weeklydeals.app.ui.cover

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val ShopCanvas = Color(0xFF111E19)
internal val ShopPanel = Color(0xFF1D3027)
internal val ShopBorder = Color(0xFF395044)
internal val ShopCream = Color(0xFFF7F2E8)
internal val ShopInk = Color(0xFF203C2E)
internal val ShopSage = Color(0xFFDCE7D2)
internal val ShopMuted = Color(0xFFAEC0B2)
internal val ShopCardMuted = Color(0xFF5D6E60)
internal val ShopGold = Color(0xFFE8CD9A)

private val shoppingColors = darkColorScheme(
    primary = ShopSage, onPrimary = ShopInk,
    primaryContainer = Color(0xFF2B4838), onPrimaryContainer = ShopCream,
    secondary = ShopGold, onSecondary = ShopInk,
    background = ShopCanvas, onBackground = ShopCream,
    surface = ShopPanel, onSurface = ShopCream,
    surfaceVariant = ShopPanel, onSurfaceVariant = ShopMuted,
    surfaceContainerLow = Color(0xFF182A21),
    surfaceContainer = ShopPanel, surfaceContainerHigh = Color(0xFF263D31),
    outline = ShopBorder, outlineVariant = ShopBorder,
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)

@Composable
internal fun ShoppingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = shoppingColors, typography = MaterialTheme.typography, content = content)
}
