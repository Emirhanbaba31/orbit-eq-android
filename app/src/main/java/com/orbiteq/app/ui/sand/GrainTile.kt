package com.orbiteq.app.ui.sand

import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * How bright each pixel of a heap of loose sand is, 0..1, in a tile that continues over its edges.
 * The controls, the notification and the widget all take their grains from here. Plain numbers, so it also works in the service.
 */
internal class GrainTile private constructor(val width: Int, val height: Int, val light: FloatArray) {

    fun at(x: Int, y: Int): Float = light[y % height * width + x % width]

    companion object {
        private const val WIDE = 88
        private const val HIGH = 28
        private const val KEPT = 4

        private val made = object : LinkedHashMap<Int, GrainTile>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Int, GrainTile>) = size > KEPT
        }

        /** [grain] is the usual size of a grain in pixels. */
        fun of(grain: Float): GrainTile = synchronized(made) {
            val size = grain.coerceIn(1.5f, 12f)
            made.getOrPut((size * 16f).roundToInt()) { make(size) }
        }

        private fun make(grain: Float): GrainTile {
            val width = (WIDE * grain).roundToInt()
            val height = (HIGH * grain).roundToInt()
            val cellX = width / WIDE.toFloat()
            val cellY = height / HIGH.toFloat()
            val light = FloatArray(width * height)
            for (y in 0 until height) for (x in 0 until width) {
                val cx = floor(x / cellX).toInt()
                val cy = floor(y / cellY).toInt()
                var nearest = 9f
                var shade = 0f
                for (dy in -1..1) for (dx in -1..1) {
                    val row = Math.floorMod(cy + dy, HIGH)
                    val seed = hash(Math.floorMod(cx + dx, WIDE), row)
                    // Every other row is shifted, and no two grains have the same size, so no grid can be seen.
                    val gx = (x + 0.5f) / cellX - (cx + dx + (if (row % 2 == 0) 0f else 0.5f) + part(seed, 0) * 0.8f - 0.15f)
                    val gy = (y + 0.5f) / cellY - (cy + dy + 0.1f + part(seed, 8) * 0.8f)
                    val away = sqrt(gx * gx + gy * gy) / (0.72f + 0.56f * part(seed, 24))
                    if (away < nearest) {
                        nearest = away
                        val kind = part(seed, 16)
                        val own = if (kind > 0.92f) 1f else if (kind < 0.13f) 0.40f else 0.60f + 0.32f * part(seed, 4)
                        // Each grain is lit from the upper left.
                        shade = own * (1f - 0.24f * (gx + gy))
                    }
                }
                light[y * width + x] = (shade * (1.06f - 0.62f * (nearest * nearest).coerceAtMost(1f))).coerceIn(0f, 1f)
            }
            return GrainTile(width, height, light)
        }

        private fun hash(x: Int, y: Int): Int {
            var h = x * 374761393 + y * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return h xor (h ushr 16)
        }

        private fun part(seed: Int, shift: Int): Float = ((seed ushr shift) and 0xFF) / 255f
    }
}
