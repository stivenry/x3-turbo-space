package com.x3turbospace.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = TurboRed,
    secondary = TurboCyan,
    tertiary = TurboAmber,
    background = TurboBlack,
    surface = TurboSurface,
    onPrimary = TurboBlack,
    onSecondary = TurboBlack,
    onBackground = TurboTextPrimary,
    onSurface = TurboTextPrimary
)

@Composable
fun X3TurboSpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
