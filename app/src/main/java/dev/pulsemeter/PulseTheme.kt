package dev.pulsemeter

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    val colors = if (androidx.compose.foundation.isSystemInDarkTheme()) {
        androidx.compose.material3.darkColorScheme(
            primary = Color(0xFFBDE76A), onPrimary = Color(0xFF1E321F),
            secondary = Color(0xFF9DCBB1), background = Color(0xFF000000),
            surface = Color(0xFF111713), surfaceVariant = Color(0xFF242D27),
            onBackground = Color(0xFFE5EEE7), onSurface = Color(0xFFE5EEE7),
            onSurfaceVariant = Color(0xFFAFBDB4)
        )
    } else {
        androidx.compose.material3.lightColorScheme(
            primary = Color(0xFF477A65), onPrimary = Color.White, secondary = Color(0xFF769B48),
            background = Color(0xFFF4F7F1), surface = Color.White,
            surfaceVariant = Color(0xFFE9EFE8), onBackground = Color(0xFF10221D),
            onSurface = Color(0xFF10221D), onSurfaceVariant = Color(0xFF7C8D85)
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
