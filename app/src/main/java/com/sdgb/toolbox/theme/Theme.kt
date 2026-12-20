package com.sdgb.toolbox.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/** 把 "#RRGGBB" / "#AARRGGBB" 解析成 Color。 */
fun parseSeed(hex: String): Color = runCatching {
    val clean = hex.trim().removePrefix("#")
    val value = clean.toLong(16)
    when (clean.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> Color(0xFF6750A4)
    }
}.getOrDefault(Color(0xFF6750A4))

private fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f
)

/**
 * 用种子色生成明/暗配色。
 *
 * 之前这里固定用 dynamicLightColorScheme，导致 App 里改配色/深色完全没反应；
 * 现在手机端和电脑端共用同一套「种子色 → M3 角色」算法，改完立即生效。
 */
fun schemeFromSeed(seed: Color, dark: Boolean): ColorScheme {
    val white = Color.White
    val black = Color(0xFF1C1B1F)

    return if (dark) {
        val primary = mix(seed, white, 0.55f)
        val surface = mix(seed, Color(0xFF121016), 0.92f)
        darkColorScheme(
            primary = primary,
            onPrimary = mix(seed, black, 0.85f),
            primaryContainer = mix(seed, black, 0.45f),
            onPrimaryContainer = mix(seed, white, 0.78f),
            secondaryContainer = mix(seed, black, 0.36f),
            onSecondaryContainer = mix(seed, white, 0.80f),
            tertiary = mix(seed, white, 0.40f),
            surface = surface,
            onSurface = mix(seed, white, 0.92f),
            surfaceVariant = mix(seed, black, 0.60f),
            onSurfaceVariant = mix(seed, white, 0.70f),
            outline = mix(seed, white, 0.45f),
            outlineVariant = mix(seed, black, 0.52f),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
            surfaceContainerLowest = mix(surface, black, 0.25f),
            surfaceContainerLow = mix(surface, white, 0.04f),
            surfaceContainer = mix(surface, white, 0.07f),
            surfaceContainerHigh = mix(surface, white, 0.11f),
            surfaceContainerHighest = mix(surface, white, 0.16f)
        )
    } else {
        val primary = mix(seed, black, 0.08f)
        val surface = mix(seed, white, 0.955f)
        lightColorScheme(
            primary = primary,
            onPrimary = white,
            primaryContainer = mix(seed, white, 0.80f),
            onPrimaryContainer = mix(seed, black, 0.72f),
            secondaryContainer = mix(seed, white, 0.84f),
            onSecondaryContainer = mix(seed, black, 0.70f),
            tertiary = mix(seed, black, 0.18f),
            surface = surface,
            onSurface = Color(0xFF1D1B20),
            surfaceVariant = mix(seed, white, 0.88f),
            onSurfaceVariant = mix(seed, black, 0.55f),
            outline = mix(seed, black, 0.30f),
            outlineVariant = mix(seed, white, 0.72f),
            error = Color(0xFFB3261E),
            onError = white,
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B),
            surfaceContainerLowest = white,
            surfaceContainerLow = mix(surface, white, 0.5f),
            surfaceContainer = mix(surface, black, 0.02f),
            surfaceContainerHigh = mix(surface, black, 0.05f),
            surfaceContainerHighest = mix(surface, black, 0.09f)
        )
    }
}

/**
 * @param mode system / light / dark
 * @param seed "#RRGGBB"
 */
@Composable
fun MaiToolboxTheme(
    mode: String = "system",
    seed: String = "#6750A4",
    content: @Composable () -> Unit
) {
    val dark = when (mode.lowercase()) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val scheme = remember(seed, dark) { schemeFromSeed(parseSeed(seed), dark) }
    MaterialTheme(colorScheme = scheme, content = content)
}
