package com.daemonlogic.spotton.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Background = Color(0xFF0E1713)
val Surface = Color(0xFF14201B)
val Mint = Color(0xFF5FD39E)
val Amber = Color(0xFFF2B84B)
val Coral = Color(0xFFFF6B6B)

private val SpottonColors = darkColorScheme(
    primary = Mint,
    onPrimary = Background,
    secondary = Amber,
    error = Coral,
    background = Background,
    onBackground = Color(0xFFE6F0EA),
    surface = Surface,
    onSurface = Color(0xFFE6F0EA),
)

@Composable
fun SpottonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SpottonColors,
        content = content,
    )
}
