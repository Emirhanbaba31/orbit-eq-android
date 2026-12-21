package com.orbiteq.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.ui.LocalReducedMotion
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.sand.ChladniFigure
import com.orbiteq.app.ui.theme.LocalColorChoice
import com.orbiteq.app.ui.theme.LocalLiveColor
import com.orbiteq.app.ui.theme.LocalOrbitColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val GREY_SAND = Color(0xFFB0ACA3)

/** The five profiles as small plates, each with the figure it makes on the large one. */
@Composable
internal fun ProfilePlates(selected: PleasureMode, live: Boolean, onSelect: (PleasureMode) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
        PleasureMode.entries.forEach { mode ->
            ProfilePlate(mode, mode == selected, live, Modifier.weight(1f)) { onSelect(mode) }
        }
    }
}

@Composable
private fun ProfilePlate(mode: PleasureMode, selected: Boolean, live: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalOrbitColors.current
    val choice = LocalColorChoice.current
    val colour = LocalLiveColor.current
    val reducedMotion = LocalReducedMotion.current
    val density = LocalDensity.current.density
    val figure = remember(mode, density) { PlatePictures.of(mode, density) }
    val lifted by animateFloatAsState(if (selected) 1f else 0f, if (reducedMotion) snap() else spring(0.55f, 420f), label = "plate")
    Column(
        modifier = modifier
            .testTag("profile_${mode.name.lowercase()}")
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(top = 10.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Spacer(
            Modifier
                // Smaller where five of them would not fit.
                .padding(horizontal = 2.dp)
                .widthIn(max = 60.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    translationY = -5.dp.toPx() * lifted
                    scaleX = 1f + 0.09f * lifted
                    scaleY = scaleX
                }
                .drawBehind {
                    slab(10.dp.toPx())
                    val near = if (live) lifted.coerceIn(0f, 1f) else 0f
                    val worn = colour.preview ?: choice
                    val sand = if (near == 0f) GREY_SAND else lerp(GREY_SAND, brighter(colour.at(worn, 0.5f, 0.7f)), near)
                    drawImage(
                        image = figure,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        colorFilter = ColorFilter.tint(sand, BlendMode.Modulate),
                        alpha = 0.66f + 0.34f * near,
                    )
                },
        )
        FittingText(
            text = modeDisplayName(mode),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) colors.textPrimary else colors.textSecondary,
        )
    }
}

/** White sand on nothing, coloured when it is drawn. */
private object PlatePictures {
    private const val SIDE = 60f
    private const val MARGIN = 3.5f
    private const val THROWN = 9_500
    private var density = 0f
    private val made = HashMap<PleasureMode, ImageBitmap>()

    fun of(mode: PleasureMode, density: Float): ImageBitmap {
        if (density != this.density) {
            made.clear()
            this.density = density
        }
        return made.getOrPut(mode) { make(mode, density) }
    }

    private fun make(mode: PleasureMode, density: Float): ImageBitmap {
        val side = (SIDE * density).roundToInt()
        val grain = max(1, (1.05f * density).roundToInt())
        val pixels = IntArray(side * side)
        val random = java.util.Random(11)
        repeat(THROWN) {
            val u = random.nextFloat()
            val v = random.nextFloat()
            val swing = ChladniFigure.swing(mode, u, v)
            val shade = random.nextFloat()
            // Sand stays where the plate does not move, a little of it lies beside the line.
            if (abs(swing) < 0.15f * (random.nextFloat() + 0.15f)) {
                val light = (if (swing < 0f) 1f else 0.58f) * (0.72f + 0.28f * shade)
                val grey = (light * 255f).toInt()
                val argb = (0xFF shl 24) or (grey shl 16) or (grey shl 8) or grey
                val x = ((MARGIN + u * (SIDE - MARGIN * 2)) * density).toInt()
                val y = ((MARGIN + v * (SIDE - MARGIN * 2)) * density).toInt()
                for (dy in 0 until grain) for (dx in 0 until grain) {
                    // Without its corners a square of a few pixels is round.
                    if (grain > 2 && (dx == 0 || dx == grain - 1) && (dy == 0 || dy == grain - 1)) continue
                    val at = (y + dy) * side + x + dx
                    if (x + dx < side && y + dy < side) pixels[at] = argb
                }
            }
        }
        return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** Round slab with the power sign in the live colour. */
@Composable
internal fun PowerButton(on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalOrbitColors.current
    val accent = rememberLiveAccent()
    val press = remember { MutableInteractionSource() }
    Spacer(
        modifier
            .size(50.dp)
            .toggleable(value = on, interactionSource = press, indication = null, role = Role.Switch, onValueChange = { onToggle() })
            .pressedSlab(25.dp, press)
            .drawBehind {
                drawCircle(Color.White, size.minDimension / 2 - 5.dp.toPx(), alpha = 0.10f, style = Stroke(1.5.dp.toPx()))
                val ink = if (on) accent() else colors.textMuted
                val r = 7.dp.toPx()
                val line = 2.dp.toPx()
                val middle = Offset(center.x, center.y + 0.8.dp.toPx())
                drawLine(ink, middle - Offset(0f, 8.5.dp.toPx()), middle - Offset(0f, 0.6.dp.toPx()), line, StrokeCap.Round)
                drawArc(ink, -48f, 276f, false, middle - Offset(r, r), Size(r * 2, r * 2), style = Stroke(line, cap = StrokeCap.Round))
            },
    )
}
