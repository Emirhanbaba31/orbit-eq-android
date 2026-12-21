package com.orbiteq.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.ui.sand.GrainTile
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import kotlin.math.min

/** The metal everything is made of. */
internal object Metal {
    val High = Color(0xFF35342F)
    val Middle = Color(0xFF262522)
    val Low = Color(0xFF1D1C1A)
    val Cut = Color(0xFF0B0B0A)
    val Hub = Color(0xFF141312)

    val Slab = arrayOf(0f to High, 0.46f to Middle, 1f to Low)
    val SlabRim = arrayOf(0f to Color.White.copy(alpha = 0.22f), 0.30f to Color.White.copy(alpha = 0.05f), 1f to Color.Black.copy(alpha = 0.5f))
    val CutRim = arrayOf(0f to Color.Black, 0.6f to Color.White.copy(alpha = 0.03f), 1f to Color.White.copy(alpha = 0.16f))
    val CutShade = arrayOf(0f to Color.Black.copy(alpha = 0.85f), 1f to Color.Transparent)

    /** Light on a surface turned on a lathe, once around. */
    val Turned: Array<Pair<Float, Color>> = arrayOf(
        0f to Color(0xFFF6F3EC), 0.12f to Color(0xFF87847D), 0.25f to Color(0xFFDCD9D1), 0.38f to Color(0xFF716E68), 0.52f to Color(0xFFF1EEE7),
        0.64f to Color(0xFF85827B), 0.78f to Color(0xFFD2CFC7), 0.90f to Color(0xFF75726C), 1f to Color(0xFFF6F3EC),
    )
}

/** Raised metal part. */
internal fun DrawScope.slab(corner: Float, topLeft: Offset = Offset.Zero, size: Size = this.size) {
    val radius = CornerRadius(corner)
    drawRoundRect(Brush.verticalGradient(*Metal.Slab, startY = topLeft.y, endY = topLeft.y + size.height), topLeft, size, radius)
    val line = 1.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(*Metal.SlabRim, startY = topLeft.y, endY = topLeft.y + size.height),
        topLeft = topLeft + Offset(line / 2, line / 2),
        size = Size(size.width - line, size.height - line),
        cornerRadius = CornerRadius((corner - line / 2).coerceAtLeast(0f)),
        style = Stroke(line),
    )
}

/** Groove milled into the metal. What lies in it is drawn between [cut] and [cutEdge]. */
internal fun DrawScope.cut(corner: Float, topLeft: Offset = Offset.Zero, size: Size = this.size) =
    drawRoundRect(Metal.Cut, topLeft, size, CornerRadius(corner))

/** Shadow of the upper edge and the light on the lower one. */
internal fun DrawScope.cutEdge(corner: Float, topLeft: Offset = Offset.Zero, size: Size = this.size) {
    val deep = 6.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(*Metal.CutShade, startY = topLeft.y, endY = topLeft.y + deep),
        topLeft = topLeft,
        size = size,
        cornerRadius = CornerRadius(corner),
    )
    val line = 1.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(*Metal.CutRim, startY = topLeft.y, endY = topLeft.y + size.height),
        topLeft = topLeft + Offset(line / 2, line / 2),
        size = Size(size.width - line, size.height - line),
        cornerRadius = CornerRadius((corner - line / 2).coerceAtLeast(0f)),
        style = Stroke(line),
    )
}

/** Knob turned on a lathe. [angle] in degrees makes the light run around it while it rolls. */
internal fun DrawScope.knob(centre: Offset, radius: Float, angle: Float, hub: Boolean = true) {
    val drop = Offset(centre.x, centre.y + 3.dp.toPx())
    val wide = radius + 7.dp.toPx()
    drawCircle(
        brush = Brush.radialGradient(0.55f to Color.Black.copy(alpha = 0.8f), 1f to Color.Transparent, center = drop, radius = wide),
        radius = wide,
        center = drop,
    )
    translate(centre.x, centre.y) {
        rotate(angle, Offset.Zero) { drawCircle(Brush.sweepGradient(*Metal.Turned, center = Offset.Zero), radius, Offset.Zero) }
        val line = Stroke(0.6.dp.toPx())
        var r = radius - 2.5.dp.toPx()
        while (r > 4.dp.toPx()) {
            drawCircle(Color.Black, r, Offset.Zero, 0.26f, line)
            r -= 2.2.dp.toPx()
        }
        val edge = radius - 0.7.dp.toPx()
        drawArc(Color.White, 200f, 120f, false, Offset(-edge, -edge), Size(edge * 2, edge * 2), 0.55f, Stroke(1.dp.toPx()))
        drawCircle(Color.Black, radius, Offset.Zero, 0.45f, Stroke(0.8.dp.toPx()))
        if (hub) drawCircle(Metal.Hub, 3.dp.toPx(), Offset.Zero)
    }
}

/** Sand in the colours of the moment. The grains are one grey tile that is multiplied with the colour under it. */
internal class SandPaint(private val grains: Brush, private val colour: (from: Float, to: Float) -> Brush) {

    /** Fills what the caller has clipped to. [slide] moves the grains along with a part that moves. */
    fun DrawScope.sand(topLeft: Offset, size: Size, slide: Float = 0f, bed: Brush = colour(topLeft.x, topLeft.x + size.width)) {
        drawRect(bed, topLeft, size)
        translate(left = slide) {
            drawRect(grains, Offset(topLeft.x - slide, topLeft.y), size, blendMode = BlendMode.Modulate)
        }
    }
}

@Composable
internal fun rememberSandPaint(): SandPaint {
    val choice = LocalColorChoice.current
    val live = LocalLiveColor.current
    val grains = rememberGrains()
    return remember(choice, live, grains) {
        SandPaint(grains) { from, to ->
            val worn = live.preview ?: choice
            // The tile darkens, so the colour under it starts brighter.
            if (worn.mode == ColorMode.SOLID) {
                SolidColor(brighter(live.control(worn)))
            } else {
                Brush.horizontalGradient(List(7) { brighter(live.at(worn, it / 6f, 0.8f)) }, from, to)
            }
        }
    }
}

@Composable
internal fun rememberGrains(): Brush {
    val density = LocalDensity.current.density
    return remember(density) { ShaderBrush(ImageShader(greyTile(density).asImageBitmap(), TileMode.Repeated, TileMode.Repeated)) }
}

/** The same hue as bright as it gets and then a little paler, because the grains on top of it only darken. */
internal fun brighter(c: Color, by: Float = 1.3f): Color {
    val peak = maxOf(c.red, c.green, c.blue).coerceAtLeast(0.01f)
    val reach = min(by, 1f / peak)
    val missing = by / reach - 1f
    return lerp(Color(c.red * reach, c.green * reach, c.blue * reach), Color.White, (missing * 0.4f).coerceIn(0f, 0.2f))
}

private const val GRAIN_DP = 1.3f

private fun greyTile(density: Float): Bitmap {
    val tile = GrainTile.of(GRAIN_DP * density)
    val pixels = IntArray(tile.width * tile.height) {
        val grey = (tile.light[it] * 255f).toInt()
        (0xFF shl 24) or (grey shl 16) or (grey shl 8) or grey
    }
    return Bitmap.createBitmap(pixels, tile.width, tile.height, Bitmap.Config.ARGB_8888)
}

/** A slab that gives way under the finger. */
@Composable
internal fun Modifier.pressedSlab(corner: Dp, press: InteractionSource, enabled: Boolean = true): Modifier {
    val pressed by press.collectIsPressedAsState()
    return this
        .graphicsLayer {
            val down = if (pressed && enabled) 1f else 0f
            translationY = down * 1.5.dp.toPx()
            scaleX = 1f - 0.015f * down
            scaleY = 1f - 0.015f * down
            alpha = if (enabled) 1f else 0.45f
        }
        .drawBehind { slab(corner.toPx()) }
        .drawWithContent {
            drawContent()
            if (pressed && enabled) drawRoundRect(Color.Black, cornerRadius = CornerRadius(corner.toPx()), alpha = 0.18f)
        }
}
