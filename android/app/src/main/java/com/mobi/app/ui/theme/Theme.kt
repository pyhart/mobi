package com.mobi.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MobiLight = lightColorScheme(
    primary = WaDeep,
    onPrimary = Color(0xFFFFFFFF),
    secondary = WaGreen,
    onSecondary = Color(0xFFFFFFFF),
    background = Surface,
    onBackground = InkPrimary,
    surface = Surface,
    onSurface = InkPrimary,
    surfaceVariant = MangoSoft,
    onSurfaceVariant = InkSecondary,
    outline = Divider
)

@Composable
fun MobiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MobiLight,
        typography = MobiTypography,
        content = content
    )
}
