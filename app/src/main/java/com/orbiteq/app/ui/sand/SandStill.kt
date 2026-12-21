package com.orbiteq.app.ui.sand

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import com.orbiteq.app.ui.components.rememberSandPaint

/**
 * Stands in where the phone cannot draw the scene. Only the equalizer needs a picture to be usable:
 * the same curve as flat sand. The other pages simply stay black behind their words.
 */
@Composable
internal fun SandStill(scene: SandScene, modifier: Modifier = Modifier) {
    val paint = rememberSandPaint()
    val shape = remember { Path() }
    Spacer(
        modifier.drawBehind {
            scene.frame
            if (scene.place != SandPlace.GLASS || !scene.visible) return@drawBehind
            // The picture starts above the window by the height of the status bar in the design.
            val unit = scene.shownBottom / SandPlace.GLASS.height
            val head = SandPlace.HEAD * unit
            val window = scene.shownBottom - head
            val left = scene.glassX(-0.97f, size.width)
            val right = scene.glassX(0.97f, size.width)
            val floor = head + scene.glassFloor(window)
            shape.rewind()
            shape.moveTo(left, floor)
            for (i in 0..POINTS) {
                val u = i / POINTS.toFloat()
                shape.lineTo(left + (right - left) * u, head + scene.glassY(scene.surfaceDb(u), window))
            }
            shape.lineTo(right, floor)
            shape.close()
            clipPath(shape) { with(paint) { sand(Offset(left, 0f), Size(right - left, floor)) } }
        },
    )
}

private const val POINTS = 64
