package org.qosp.notes.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Single source of truth for the Compose surface: the Miele tokens from
// values/themes.xml (light) and values-night/themes.xml (dark). No dynamic
// color: the app identity is static Miele (spec m3-theme).
private val HoneyLight = lightColorScheme(
    primary = Color(0xFF8A5A00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE1A8),
    onPrimaryContainer = Color(0xFF3A2A00),
    secondary = Color(0xFFC2410C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9C2),
    onSecondaryContainer = Color(0xFF4B2000),
    tertiary = Color(0xFF4D7C6F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC7EBDD),
    onTertiaryContainer = Color(0xFF16362C),
    error = Color(0xFF991B1B),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF8D7D7),
    onErrorContainer = Color(0xFF4C0D0D),
    background = Color(0xFFFBF6EC),
    onBackground = Color(0xFF201A12),
    surface = Color(0xFFFBF6EC),
    onSurface = Color(0xFF201A12),
    surfaceVariant = Color(0xFFEAE0CB),
    onSurfaceVariant = Color(0xFF5C5546),
    outline = Color(0xFFA89F8D),
    outlineVariant = Color(0xFFE3D6BC),
    scrim = Color(0xFF000000),
)

private val HoneyDark = darkColorScheme(
    primary = Color(0xFFFABD2F),
    onPrimary = Color(0xFF1D2021),
    primaryContainer = Color(0xFF4A3808),
    onPrimaryContainer = Color(0xFFFFDFA4),
    secondary = Color(0xFFFE8019),
    onSecondary = Color(0xFF1D2021),
    secondaryContainer = Color(0xFF5C2E08),
    onSecondaryContainer = Color(0xFFFFDBC8),
    tertiary = Color(0xFF83A598),
    onTertiary = Color(0xFF10201B),
    tertiaryContainer = Color(0xFF2C3F38),
    onTertiaryContainer = Color(0xFFC7EBDD),
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0A0A),
    errorContainer = Color(0xFF5C1712),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF1D2021),
    onBackground = Color(0xFFFBF1C7),
    surface = Color(0xFF1D2021),
    onSurface = Color(0xFFFBF1C7),
    surfaceVariant = Color(0xFF353535),
    onSurfaceVariant = Color(0xFFEBDBB2),
    outline = Color(0xFF6B6257),
    outlineVariant = Color(0xFF3C3836),
    scrim = Color(0xFF000000),
)

@Composable
fun QuillpadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) HoneyDark else HoneyLight,
        typography = AppTypography,
        content = content
    )
}
