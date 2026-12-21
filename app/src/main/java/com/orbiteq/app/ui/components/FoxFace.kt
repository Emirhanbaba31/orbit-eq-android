package com.orbiteq.app.ui.components

/**
 * The DJ's mask as a relief, made from the same model: [WIDTH] x [HEIGHT] heights from chin to ears,
 * then as many brightness values of the painted eyes, ears and marks.
 */
internal class FoxFace(private val bytes: ByteArray) {

    /** Ends of short lines along the glowing parts: position across, depth and height. */
    val glow: FloatArray
    val glowCount: Int

    /** Room for the same points on screen. */
    val drawn: FloatArray

    init {
        require(bytes.size == WIDTH * HEIGHT * 2) { "Face map has ${bytes.size} bytes" }
        val points = ArrayList<Float>()
        for (row in 0..ROWS) {
            val v = row / ROWS.toFloat()
            for (i in 0 until STEPS) {
                val a = i / STEPS.toFloat()
                val b = (i + 1) / STEPS.toFloat()
                if (at(WIDTH * HEIGHT, a, v) < BRIGHT || at(WIDTH * HEIGHT, b, v) < BRIGHT) continue
                for (x in floatArrayOf(a, b)) {
                    points += (x - 0.5f) * ACROSS + 0.5f
                    points += NEAR + v * DEEP
                    points += at(0, x, v)
                }
            }
        }
        glow = points.toFloatArray()
        glowCount = glow.size / 3
        drawn = FloatArray(glowCount * 2)
    }

    /** Height 0..1 of the ground at [u] across and [d] deep. */
    fun height(u: Float, d: Float): Float = at(0, (u - 0.5f) / ACROSS + 0.5f, (d - NEAR) / DEEP)

    private fun at(from: Int, u: Float, v: Float): Float {
        if (u <= 0f || u >= 1f || v <= 0f || v >= 1f) return 0f
        val x = u * (WIDTH - 1)
        val y = v * (HEIGHT - 1)
        val i = x.toInt()
        val j = y.toInt()
        val a = x - i
        val b = y - j
        fun value(dx: Int, dy: Int) = (bytes[from + (j + dy) * WIDTH + i + dx].toInt() and 0xFF) / 255f
        return (value(0, 0) * (1f - a) + value(1, 0) * a) * (1f - b) + (value(0, 1) * (1f - a) + value(1, 1) * a) * b
    }

    companion object {
        const val PATH = "kitsune/face.bin"
        const val WIDTH = 72
        const val HEIGHT = 64
        private const val ROWS = 110
        private const val STEPS = 96
        private const val BRIGHT = 0.5f
        private const val ACROSS = 0.86f
        private const val NEAR = 0.03f
        private const val DEEP = 0.74f
    }
}
