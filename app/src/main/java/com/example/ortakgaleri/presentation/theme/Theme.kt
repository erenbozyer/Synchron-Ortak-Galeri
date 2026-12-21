package com.example.ortakgaleri.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E6B34),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB4F0B4),
    onPrimaryContainer = Color(0xFF00210A),
    secondary = Color(0xFF55624C),
    surface = Color(0xFFF7FBF1),
    background = Color(0xFFF7FBF1),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF99D399),
    onPrimary = Color(0xFF00391A),
    primaryContainer = Color(0xFF15521F),
    onPrimaryContainer = Color(0xFFB4F0B4),
    secondary = Color(0xFFBCCBB1),
    surface = Color(0xFF11140F),
    background = Color(0xFF11140F),
)

/** Minimal Material 3 theme; grows into the full palette when screens are added. */
@Composable
fun OrtakGaleriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
