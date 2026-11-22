package ca.weeklydeals.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA body text needs 4.5:1 (design doc 3.2.9, backlog #51). */
class ThemePaletteTest {
    private fun contrast(a: Color, b: Color): Double {
        val lighter = maxOf(a.luminance(), b.luminance()) + 0.05
        val darker = minOf(a.luminance(), b.luminance()) + 0.05
        return lighter / darker
    }

    /** Every text-on-fill pair the screens use, named after what reads them. */
    private fun textPairs(scheme: ColorScheme) = with(scheme) {
        mapOf(
            "DealsText on page" to (onSurface to surface),
            "DealsMuted on page" to (onSurfaceVariant to surface),
            "DealsGreen text on page" to (primary to surface),
            "DealsDanger on page" to (error to surface),
            "DealsIncident on page" to (tertiary to surface),
            "button label" to (onPrimary to primary),
            "emergency button label" to (onError to error),
            "text on outgoing bubble" to (onSurface to primaryContainer),
            "time on outgoing bubble" to (onSurfaceVariant to primaryContainer),
            "green text on soft green" to (primary to primaryContainer),
            "text on incoming bubble" to (onSurface to surfaceContainer),
            "time on incoming bubble" to (onSurfaceVariant to surfaceContainer),
            "text on panel" to (onSurface to surfaceContainerLow),
            "muted text on panel" to (onSurfaceVariant to surfaceContainerLow),
            "danger text on panel" to (error to surfaceContainerLow),
            "green text on panel" to (primary to surfaceContainerLow),
            "muted text on chip" to (onSurfaceVariant to surfaceContainerHigh),
            "warning text" to (onTertiaryContainer to tertiaryContainer),
            "incident text on warning" to (tertiary to tertiaryContainer),
            "countdown digits" to (onErrorContainer to errorContainer),
        )
    }

    private fun assertBodyTextReadable(scheme: ColorScheme) {
        val failures = textPairs(scheme)
            .mapValues { (_, pair) -> contrast(pair.first, pair.second.compositeOver(scheme.surface)) }
            .filterValues { it < 4.5 }
        assertTrue("Below 4.5:1: $failures", failures.isEmpty())
    }

    @Test fun `light palette meets AA for body text`() = assertBodyTextReadable(DealsLightColors)

    @Test fun `private light palette meets AA for body text`() = assertBodyTextReadable(PrivateLightColors)

    @Test fun `dark palette meets AA for body text`() = assertBodyTextReadable(DealsDarkColors)

    @Test fun `the cover palette keeps the design doc's white and green`() {
        assertEquals(Color.White, DealsLightColors.background)
        assertEquals(Color.White, DealsLightColors.surface)
        assertEquals(Color(0xFF23664C), DealsLightColors.primary)
    }

    @Test fun `dark palette really is dark`() {
        assertTrue(DealsDarkColors.background.luminance() < 0.05f)
        assertTrue(DealsDarkColors.onBackground.luminance() > 0.5f)
    }
}
