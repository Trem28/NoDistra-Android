package com.example.nodistra.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.nodistra.domain.model.AppThemeMode

private val NoDistraBlackColorScheme = darkColorScheme(
    primary = Color(0xFF7BD9AA),
    onPrimary = Color(0xFF0B2116),
    primaryContainer = Color(0xFF244D3B),
    onPrimaryContainer = Color(0xFFEAF4EE),
    secondary = Color(0xFFA6D0BA),
    onSecondary = Color(0xFF0B2116),
    tertiary = Color(0xFFE8BD78),
    background = Color(0xFF0B1514),
    onBackground = Color(0xFFEAF4EE),
    surface = Color(0xFF172522),
    onSurface = Color(0xFFEAF4EE),
    surfaceVariant = Color(0xFF20352F),
    onSurfaceVariant = Color(0xFFB2C7BC),
    outline = Color(0xFF536B60),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF0B2116),
    errorContainer = Color(0xFF52231F),
    onErrorContainer = Color(0xFFEAF4EE)
)

private val WhiteColorScheme = lightColorScheme(
    primary = Color(0xFF286747),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9EBCB),
    onPrimaryContainer = Color(0xFF082114),
    secondary = Color(0xFF49685A),
    onSecondary = Color.White,
    tertiary = Color(0xFF806020),
    background = Color(0xFFF3F7F3),
    onBackground = Color(0xFF17231C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17231C),
    surfaceVariant = Color(0xFFE0EAE2),
    onSurfaceVariant = Color(0xFF3D5146),
    outline = Color(0xFF6D8074),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

@Composable
fun NoDistraTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
) {
    val darkTheme = themeMode.isDark(isSystemInDarkTheme())
    val colorScheme = if (darkTheme) NoDistraBlackColorScheme else WhiteColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
