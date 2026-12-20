package com.sdgb.toolbox.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 液态玻璃背景：用几团柔和的径向光晕铺底，避免真正的高斯模糊带来的性能与
 * Android 12 以下的兼容问题，同时保留玻璃后面“有东西在流动”的观感。
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().background(cs.surfaceContainerLow)) {
        Canvas(Modifier.fillMaxSize()) {
            fun glow(cx: Float, cy: Float, r: Float, color: Color) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = Offset(cx, cy),
                        radius = r
                    ),
                    radius = r,
                    center = Offset(cx, cy)
                )
            }
            glow(
                size.width * 0.05f, size.height * 0.02f, size.width * 1.10f,
                cs.primaryContainer.copy(alpha = 0.95f)
            )
            glow(
                size.width * 1.02f, size.height * 0.26f, size.width * 0.90f,
                cs.tertiaryContainer.copy(alpha = 0.80f)
            )
            glow(
                size.width * 0.10f, size.height * 0.72f, size.width * 1.00f,
                cs.secondaryContainer.copy(alpha = 0.85f)
            )
            glow(
                size.width * 0.88f, size.height * 1.04f, size.width * 0.75f,
                cs.primaryContainer.copy(alpha = 0.60f)
            )
        }
        content()
    }
}

/** 玻璃表面的填充色，叠在背景光晕之上。 */
fun glassFill(alpha: Float = 0.50f): Color = Color.White.copy(alpha = alpha)

/** 玻璃表面的高光边框：上亮下暗，模拟折射。 */
fun glassBorderBrush(strength: Float = 1f): Brush = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.95f * strength),
        Color.White.copy(alpha = 0.30f * strength)
    )
)

/** 玻璃表面的渐变，上更亮、下更透。 */
fun glassGradient(top: Float = 0.66f, bottom: Float = 0.28f): Brush =
    Brush.verticalGradient(
        listOf(Color.White.copy(alpha = top), Color.White.copy(alpha = bottom))
    )

/**
 * 通用玻璃容器。所有卡片、面板、输入区都基于它，保证风格统一。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    corner: Dp = 20.dp,
    fillAlpha: Float = 0.50f,
    tint: Color? = null,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(corner)
    val brush = if (tint != null) {
        Brush.verticalGradient(
            listOf(tint.copy(alpha = fillAlpha + 0.06f), tint.copy(alpha = fillAlpha - 0.14f))
        )
    } else {
        glassGradient(fillAlpha + 0.14f, fillAlpha - 0.20f)
    }
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color(0x2E000000),
                spotColor = Color(0x33000000)
            )
            .clip(shape)
            .background(brush)
            .border(borderWidth, glassBorderBrush(), shape),
        content = content
    )
}
