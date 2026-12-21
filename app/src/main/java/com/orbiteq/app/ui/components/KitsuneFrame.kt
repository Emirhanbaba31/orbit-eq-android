package com.orbiteq.app.ui.components

/**
 * Everything the renderer needs for one picture. Filled by [KitsuneMotion], read by KitsuneRenderer,
 * both on the render thread, so one instance is reused for ever.
 */
internal class KitsuneFrame {

    /** Three rows of a 3x4 matrix for each bone: rest position to world. */
    val bones = FloatArray(BONES * 12)

    /** Triangle strip for each tail: x, y, z, along 0..1, across -1..1, level 0..1, tail index. */
    val tails = FloatArray(TAILS * TAIL_POINTS * 2 * TAIL_FLOATS)

    /** Order in which the tails are drawn, back to front. */
    val tailOrder = intArrayOf(8, 0, 7, 1, 6, 2, 5, 3, 4)

    /** For each record: centre, half axis x, half axis y. */
    val discs = FloatArray(DISCS * 9)
    val discSpin = FloatArray(DISCS)

    /** Light bars of the faders: centre xyz, half axis xyz, half height, red, green, blue, alpha. */
    val bars = FloatArray(MAX_BARS * BAR_FLOATS)
    var barCount = 0

    val accent = FloatArray(3)
    val tailColors = FloatArray(TAILS * 3)
    val discColors = FloatArray(DISCS * 3)

    /** Live spectrum for the grooves, 0..1. */
    val grooves = FloatArray(12)

    var time = 0f
    var beat = 0f

    /** 0 asleep, 1 fully awake. */
    var light = 0f
    var eyes = 0f

    /** Vertical shift of the picture in clip space, so a jump stays in view. */
    var lift = 0f

    companion object {
        const val WIDTH = 412f
        const val HEIGHT = 240f
        const val BONES = 22
        const val TAILS = 9
        const val TAIL_POINTS = 40
        const val TAIL_FLOATS = 7
        const val DISCS = 2
        const val MAX_BARS = 9
        const val BAR_FLOATS = 11

        /** Camera position and zoom; the figure stands right of the middle. */
        val CAMERA = floatArrayOf(0f, 0.02f, 5.2f, 4.75f)
        const val SHIFT_X = 0.33f
    }
}
