package com.orbiteq.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.orbiteq.app.model.OrbitThemeMode
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.theme.DeepSpaceOrbitColors
import com.orbiteq.app.ui.theme.LunarMonochromeOrbitColors
import kotlin.math.max

@Immutable
private data class AmbientDustPoint(
    val xNorm: Float,
    val yNorm: Float,
    val radiusDp: Float,
    val alpha: Float,
)

/**
 * Modern OLED ambient audio aurora backdrop:
 * clean obsidian base with soft mode-reactive atmospheric mesh light and minimal micro-grain,
 * keeping foreground typography and live spectrum telemetry effortlessly legible.
 */
@Composable
fun CosmicBackdrop(
    activeMode: PleasureMode,
    powerEnabled: Boolean,
    themeMode: OrbitThemeMode,
    modifier: Modifier = Modifier,
) {
    val colors = when (themeMode) {
        OrbitThemeMode.DEEP_SPACE_HUD -> DeepSpaceOrbitColors
        OrbitThemeMode.LUNAR_MONOCHROME -> LunarMonochromeOrbitColors
    }
    val reducedMotion = LocalReducedMotion.current

    val targetAura = colors.modeTint(activeMode)
    val animatedAuraState = animateColorAsState(
        targetValue = targetAura,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 600),
        label = "ambientAuraTint",
    )
    val powerFactorState = animateFloatAsState(
        targetValue = if (powerEnabled) 1f else 0.30f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 480),
        label = "ambientPowerFactor",
    )

    // Subtle slow breathing aura when powered on; paused cleanly under reduced motion.
    val breathState: State<Float>? = if (powerEnabled && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "ambientAuroraBreath")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "auroraBreath",
        )
    } else {
        null
    }

    val colorsState = rememberUpdatedState(colors)
    val themeModeState = rememberUpdatedState(themeMode)
    val dust = remember { generateMinimalDust(count = 22) }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val width = size.width
                val height = size.height
                val currentColors = colorsState.value
                val currentTheme = themeModeState.value
                val aura = animatedAuraState.value
                val pFactor = powerFactorState.value
                val maxDim = max(width, height).coerceAtLeast(1f)

                val topGlowCenter = Offset(width * 0.25f, height * 0.08f)
                val topGlowRadius = maxDim * 0.68f
                val midGlowCenter = Offset(width * 0.88f, height * 0.38f)
                val midGlowRadius = maxDim * 0.52f
                val bottomGlowCenter = Offset(width * 0.45f, height * 0.94f)
                val bottomGlowRadius = maxDim * 0.56f

                val topMeshBrush = Brush.radialGradient(
                    colors = listOf(
                        aura.copy(alpha = 0.20f * pFactor),
                        currentColors.deepAccent.copy(alpha = 0.08f * pFactor),
                        Color.Transparent,
                    ),
                    center = topGlowCenter,
                    radius = topGlowRadius,
                )
                val midMeshBrush = Brush.radialGradient(
                    colors = listOf(
                        currentColors.ionAccent.copy(alpha = 0.09f * pFactor),
                        Color.Transparent,
                    ),
                    center = midGlowCenter,
                    radius = midGlowRadius,
                )
                val bottomMeshBrush = Brush.radialGradient(
                    colors = listOf(
                        aura.copy(alpha = 0.08f * pFactor),
                        Color.Transparent,
                    ),
                    center = bottomGlowCenter,
                    radius = bottomGlowRadius,
                )
                val lunarWashBrush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.055f * pFactor),
                        Color.Transparent,
                    ),
                    center = Offset(width * 0.5f, height * 0.12f),
                    radius = maxDim * 0.58f,
                )
                val dustRadiiPx = FloatArray(dust.size) { idx -> dust[idx].radiusDp.dp.toPx() }

                onDrawBehind {
                    if (width <= 0f || height <= 0f) return@onDrawBehind
                    val breath = breathState?.value ?: 0.5f
                    val breathScale = 0.92f + breath * 0.14f

                    drawRect(color = currentColors.background)

                    if (currentTheme == OrbitThemeMode.DEEP_SPACE_HUD) {
                        drawCircle(
                            brush = topMeshBrush,
                            center = topGlowCenter,
                            radius = topGlowRadius * breathScale,
                        )
                        drawCircle(
                            brush = midMeshBrush,
                            center = midGlowCenter,
                            radius = midGlowRadius,
                        )
                        drawCircle(
                            brush = bottomMeshBrush,
                            center = bottomGlowCenter,
                            radius = bottomGlowRadius,
                        )
                    } else {
                        drawCircle(
                            brush = lunarWashBrush,
                            center = Offset(width * 0.5f, height * 0.12f),
                            radius = maxDim * 0.58f * breathScale,
                        )
                    }

                    // Minimal restrained atmospheric micro-points (keeps OLED depth without clutter)
                    val dustOpacityScale = 0.55f + 0.45f * pFactor
                    for (i in dust.indices) {
                        val pt = dust[i]
                        drawCircle(
                            color = currentColors.textPrimary.copy(alpha = pt.alpha * dustOpacityScale),
                            radius = dustRadiiPx[i],
                            center = Offset(pt.xNorm * width, pt.yNorm * height),
                        )
                    }
                }
            },
    )
}

private fun generateMinimalDust(count: Int): List<AmbientDustPoint> {
    var seed = 0x5A17_9C3B
    fun nextUnit(): Float {
        seed = seed * 1664525 + 1013904223
        val bits = (seed ushr 8) and 0x00FF_FFFF
        return bits / 16777216f
    }
    return List(count) {
        AmbientDustPoint(
            xNorm = nextUnit(),
            yNorm = nextUnit(),
            radiusDp = 0.65f + nextUnit() * 0.6f,
            alpha = 0.08f + nextUnit() * 0.16f,
        )
    }
}
