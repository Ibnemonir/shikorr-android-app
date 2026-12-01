package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = ShikorrGreen,
    onPrimary = Color.White,
    secondary = ShikorrAmber,
    onSecondary = ShikorrSlateDark,
    primaryContainer = ShikorrSlateContainerDark,
    onPrimaryContainer = Color.White,
    background = ShikorrSlateSurfaceDark,
    onBackground = Color(0xFFF8FAFC),
    surface = ShikorrSlateSurfaceDark,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = ShikorrSlateContainerDark,
    onSurfaceVariant = ShikorrMutedTextDark,
    outline = ShikorrOutlineDark,
    error = ShikorrErrorDark,
)

private val LightColorScheme = lightColorScheme(
    primary = ShikorrGreen,
    onPrimary = Color.White,
    secondary = ShikorrAmber,
    onSecondary = Color.White,
    primaryContainer = ShikorrGreenContainer,
    onPrimaryContainer = ShikorrGreenDark,
    background = ShikorrSurfaceLight,
    onBackground = ShikorrSlateDark,
    surface = ShikorrSurfaceLight,
    onSurface = ShikorrSlateDark,
    surfaceVariant = ShikorrBackgroundLight,
    onSurfaceVariant = ShikorrMutedTextLight,
    outline = ShikorrOutlineLight,
    error = ShikorrErrorLight,
)

@Composable
fun ShikorrTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
