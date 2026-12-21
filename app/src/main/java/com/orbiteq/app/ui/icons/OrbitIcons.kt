package com.orbiteq.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object OrbitIcons {

    private const val STROKE_WIDTH = 1.8f
    private val DefaultBrush = SolidColor(Color.White)

    /** The plate with its figure. */
    val Plate: ImageVector by lazy {
        drawn(
            "Plate",
            "M6.5 3h11a3.5 3.5 0 0 1 3.5 3.5v11a3.5 3.5 0 0 1 -3.5 3.5h-11a3.5 3.5 0 0 1 -3.5 -3.5v-11a3.5 3.5 0 0 1 3.5 -3.5z",
            "M3.5 9C8 9 9 8 9 3.5M20.5 9C16 9 15 8 15 3.5M3.5 15C8 15 9 16 9 20.5M20.5 15C16 15 15 16 15 20.5",
        )
    }

    /** Sand behind the glass. */
    val SandHill: ImageVector by lazy {
        drawn("SandHill", "M3 14c3.5 0 4 -7 8 -7s4.5 5 10 5v8H3z", "M7 17h.01M12 14h.01M16 17h.01")
    }

    val Fox: ImageVector by lazy {
        drawn("Fox", "M4 3l4.5 4h7L20 3v9l-3.5 5L12 21l-4.5 -4L4 12z", "M7.8 11.5l2.7 1.5M16.2 11.5L13.5 13")
    }

    val Headphones: ImageVector by lazy {
        drawn(
            "Headphones",
            "M4 15v-3a8 8 0 0 1 16 0v3",
            "M5 14h.5a2 2 0 0 1 2 2v2.5a2 2 0 0 1 -2 2h-.5a2 2 0 0 1 -2 -2v-2.500a2 2 0 0 1 2 -2z",
            "M18.5 14h.5a2 2 0 0 1 2 2v2.5a2 2 0 0 1 -2 2h-.5a2 2 0 0 1 -2 -2v-2.500a2 2 0 0 1 2 -2z",
        )
    }

    private fun drawn(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    stroke = DefaultBrush,
                    strokeLineWidth = 1.6f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Bluetooth: ImageVector by lazy {
        hudIcon("Bluetooth") {
            strokePath {
                moveTo(7f, 7.5f)
                lineTo(16.5f, 16.5f)
                lineTo(12f, 20.5f)
                lineTo(12f, 3.5f)
                lineTo(16.5f, 7.5f)
                lineTo(7f, 16.5f)
            }
        }
    }

    val Speaker: ImageVector by lazy {
        hudIcon("Speaker") {
            strokePath {
                moveTo(4f, 9.5f)
                horizontalLineTo(8f)
                lineTo(13f, 5.5f)
                verticalLineTo(18.5f)
                lineTo(8f, 14.5f)
                horizontalLineTo(4f)
                close()
                moveTo(15.68f, 9.75f)
                arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 15.68f, 14.25f)
                moveTo(17.6f, 7.4f)
                arcTo(6.5f, 6.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 17.6f, 16.6f)
            }
        }
    }

    val PinFilled: ImageVector by lazy {
        hudIcon("PinFilled") {
            strokePath(fill = DefaultBrush) {
                moveTo(14.5f, 4f)
                lineTo(20f, 9.5f)
                lineTo(18.5f, 11f)
                lineTo(17.2f, 10.4f)
                lineTo(13.6f, 14f)
                lineTo(14.5f, 16.2f)
                lineTo(13.3f, 17.4f)
                lineTo(6.6f, 10.7f)
                lineTo(7.8f, 9.5f)
                lineTo(10f, 10.4f)
                lineTo(13.6f, 6.8f)
                lineTo(13f, 5.5f)
                close()
            }
            strokePath {
                moveTo(9.9f, 14.1f)
                lineTo(4.5f, 19.5f)
            }
        }
    }

    val PinOutline: ImageVector by lazy {
        hudIcon("PinOutline") {
            strokePath {
                moveTo(14.5f, 4f)
                lineTo(20f, 9.5f)
                lineTo(18.5f, 11f)
                lineTo(17.2f, 10.4f)
                lineTo(13.6f, 14f)
                lineTo(14.5f, 16.2f)
                lineTo(13.3f, 17.4f)
                lineTo(6.6f, 10.7f)
                lineTo(7.8f, 9.5f)
                lineTo(10f, 10.4f)
                lineTo(13.6f, 6.8f)
                lineTo(13f, 5.5f)
                close()
                moveTo(9.9f, 14.1f)
                lineTo(4.5f, 19.5f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        hudIcon("Delete") {
            strokePath {
                moveTo(4.5f, 6.5f)
                horizontalLineTo(19.5f)
                moveTo(9.5f, 6.5f)
                verticalLineTo(4.5f)
                horizontalLineTo(14.5f)
                verticalLineTo(6.5f)
                moveTo(6.5f, 6.5f)
                lineTo(7.4f, 19f)
                arcTo(1.2f, 1.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 8.6f, 20f)
                horizontalLineTo(15.4f)
                arcTo(1.2f, 1.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 16.6f, 19f)
                lineTo(17.5f, 6.5f)
                moveTo(10.2f, 10.5f)
                verticalLineTo(16.2f)
                moveTo(13.8f, 10.5f)
                verticalLineTo(16.2f)
            }
        }
    }

    val Close: ImageVector by lazy {
        hudIcon("Close") {
            strokePath {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }
    }

    private fun hudIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    private fun ImageVector.Builder.strokePath(
        fill: SolidColor? = null,
        strokeAlpha: Float = 1f,
        pathBuilder: PathBuilder.() -> Unit,
    ) {
        path(
            fill = fill,
            stroke = DefaultBrush,
            strokeAlpha = strokeAlpha,
            strokeLineWidth = STROKE_WIDTH,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = pathBuilder,
        )
    }
}
