package com.orbiteq.app.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import com.orbiteq.app.dsp.PleasureProfiles
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Renders the 31-band EQ response curve onto a compact transparent ARGB_8888 Bitmap for RemoteViews.
 * Independent of Compose/ui so it can run safely inside the foreground service and AppWidgetProvider.
 */
object EqCurveBitmap {

    /** Total ARGB_8888 budget for all bitmaps travelling in one notification (< 300 KB). */
    const val NOTIFICATION_TOTAL_MAX_BYTES: Int = 280 * 1024
    const val NOTIFICATION_COLLAPSED_MAX_BYTES: Int = 60 * 1024
    const val NOTIFICATION_EXPANDED_MAX_BYTES: Int =
        NOTIFICATION_TOTAL_MAX_BYTES - NOTIFICATION_COLLAPSED_MAX_BYTES

    const val COLLAPSED_CURVE_WIDTH_DP: Float = 80f
    const val COLLAPSED_CURVE_HEIGHT_DP: Float = 32f
    const val EXPANDED_CURVE_WIDTH_DP: Float = 320f
    const val EXPANDED_CURVE_HEIGHT_DP: Float = 46f

    const val MAX_BYTES: Int = NOTIFICATION_TOTAL_MAX_BYTES // Default single-bitmap cap (e.g. widget).
    private const val BYTES_PER_PIXEL: Int = 4
    private const val BAND_COUNT: Int = 31
    private const val GRAPH_RANGE_DB: Float = 12f
    private val LOG_SPAN_20_TO_20K: Float = log2(20_000f / 20f)

    internal val ISO_31_LOG_FRACTIONS: FloatArray = FloatArray(BAND_COUNT) { i ->
        val hz = PleasureProfiles.ISO_31_FREQUENCIES_HZ[i]
        (log2(hz / 20f) / LOG_SPAN_20_TO_20K).coerceIn(0f, 1f)
    }

    internal val HUE_GRADIENT_DEGREES: FloatArray = floatArrayOf(0f, 60f, 120f, 180f, 240f, 300f)

    /** Computes pixel dimensions respecting [density] while keeping byteCount <= [maxBytes]. */
    fun computeBoundedPixelSize(
        widthDp: Float,
        heightDp: Float,
        density: Float,
        maxBytes: Int = MAX_BYTES,
    ): Pair<Int, Int> {
        val safeDensity = density.takeIf { it.isFinite() && it > 0f } ?: 1f
        val safeMaxBytes = maxBytes.coerceAtLeast(BYTES_PER_PIXEL)
        val rawW = (widthDp * safeDensity).roundToInt().coerceAtLeast(1)
        val rawH = (heightDp * safeDensity).roundToInt().coerceAtLeast(1)
        val maxPixels = safeMaxBytes / BYTES_PER_PIXEL
        val totalPixels = rawW.toLong() * rawH.toLong()
        if (totalPixels <= maxPixels.toLong()) {
            return rawW to rawH
        }
        val scale = sqrt(maxPixels.toDouble() / totalPixels.toDouble())
        var w = (rawW * scale).toInt().coerceAtLeast(1)
        var h = (rawH * scale).toInt().coerceAtLeast(1)
        while (w.toLong() * h.toLong() > maxPixels.toLong()) {
            if (w >= h && w > 1) w-- else if (h > 1) h-- else break
        }
        return w to h
    }

    /** Maps a dB value in [-12, +12] to a vertical pixel coordinate inside [minY]..[maxY]. */
    fun curveY(db: Float, minY: Float, maxY: Float, rangeDb: Float = GRAPH_RANGE_DB): Float {
        val safeDb = if (db.isFinite()) db else 0f
        val middle = (minY + maxY) * 0.5f
        val half = (maxY - minY) * 0.5f
        val normalized = (safeDb / rangeDb).coerceIn(-1f, 1f)
        return middle - normalized * half
    }

    /** Generates RGB/REACTIVE horizontal hue gradient colours spanning 0..300 degrees. */
    fun hueGradientColors(alpha: Int = 255, saturation: Float = 0.85f, value: Float = 1.0f): IntArray =
        IntArray(HUE_GRADIENT_DEGREES.size) { i ->
            NotificationColorUtils.hsvToArgb(HUE_GRADIENT_DEGREES[i], saturation, value, alpha)
        }

    fun render(
        curve31Db: List<Float>,
        widthDp: Float,
        heightDp: Float,
        density: Float,
        accentColor: Int,
        useHueGradient: Boolean = false,
        spectrumBins36: List<Float> = emptyList(),
        showSpectrumBars: Boolean = false,
        strokeWidthDp: Float = 2.2f,
        maxBytes: Int = MAX_BYTES,
    ): Bitmap {
        val (widthPx, heightPx) = computeBoundedPixelSize(widthDp, heightDp, density, maxBytes = maxBytes)
        val effectiveScale = if (widthDp > 0f) widthPx / widthDp else density.coerceAtLeast(1f)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val padX = (2f * effectiveScale).coerceAtLeast(1f)
        val padY = (3f * effectiveScale).coerceAtLeast(2f)
        val left = padX
        val right = (widthPx - padX).coerceAtLeast(left + 1f)
        val top = padY
        val bottom = (heightPx - padY).coerceAtLeast(top + 1f)
        val middle = (top + bottom) * 0.5f
        val plotWidth = right - left
        val plotHeight = bottom - top

        // Optional quiet live spectrum bars underneath the curve.
        if (showSpectrumBars && spectrumBins36.isNotEmpty()) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0x22FFFFFF
            }
            val count = spectrumBins36.size
            val slot = plotWidth / count.toFloat()
            val gap = (slot * 0.28f).coerceAtLeast(1f)
            val barWidth = (slot - gap).coerceAtLeast(1f)
            for (i in 0 until count) {
                val raw = spectrumBins36[i]
                val amp = if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f
                val barH = amp * plotHeight * 0.85f
                if (barH >= 1f) {
                    val x = left + i * slot + gap * 0.5f
                    canvas.drawRect(x, bottom - barH, x + barWidth, bottom, barPaint)
                }
            }
        }

        // Subtle 0 dB reference line.
        val zeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0x55FFFFFF
            strokeWidth = (1f * effectiveScale).coerceAtLeast(1f)
        }
        canvas.drawLine(left, middle, right, middle, zeroPaint)

        // Prepare 31 curve points.
        val xs = FloatArray(BAND_COUNT) { i -> left + ISO_31_LOG_FRACTIONS[i] * plotWidth }
        val ys = FloatArray(BAND_COUNT) { i ->
            val db = curve31Db.getOrElse(i) { 0f }
            curveY(db, top, bottom)
        }

        val curvePath = Path()
        buildCatmullRomPath(xs, ys, top, bottom, curvePath)

        val areaPath = Path().apply {
            addPath(curvePath)
            lineTo(xs.last(), middle)
            lineTo(xs.first(), middle)
            close()
        }

        val opaqueAccent = NotificationColorUtils.withFullAlpha(accentColor)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            if (useHueGradient) {
                shader = LinearGradient(
                    left, 0f, right, 0f,
                    hueGradientColors(alpha = 0x44, saturation = 0.85f, value = 1.0f),
                    null,
                    Shader.TileMode.CLAMP,
                )
            } else {
                color = (opaqueAccent and 0x00FFFFFF) or 0x38000000
            }
        }
        canvas.drawPath(areaPath, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (strokeWidthDp * effectiveScale).coerceIn(1.5f, 6f)
            if (useHueGradient) {
                shader = LinearGradient(
                    left, 0f, right, 0f,
                    hueGradientColors(alpha = 0xFF, saturation = 0.88f, value = 1.0f),
                    null,
                    Shader.TileMode.CLAMP,
                )
            } else {
                color = opaqueAccent
            }
        }
        canvas.drawPath(curvePath, strokePaint)

        return bitmap
    }

    internal fun buildCatmullRomPath(
        xs: FloatArray,
        ys: FloatArray,
        minY: Float,
        maxY: Float,
        outPath: Path,
    ) {
        outPath.reset()
        val count = minOf(xs.size, ys.size)
        if (count == 0) return
        outPath.moveTo(xs[0], ys[0].coerceIn(minY, maxY))
        if (count == 1) return

        for (i in 0 until count - 1) {
            val p0x = xs[(i - 1).coerceAtLeast(0)]
            val p0y = ys[(i - 1).coerceAtLeast(0)]
            val p1x = xs[i]
            val p1y = ys[i]
            val p2x = xs[i + 1]
            val p2y = ys[i + 1]
            val p3x = xs[(i + 2).coerceAtMost(count - 1)]
            val p3y = ys[(i + 2).coerceAtMost(count - 1)]

            val cp1x = p1x + (p2x - p0x) / 6f
            val cp1y = (p1y + (p2y - p0y) / 6f).coerceIn(minY, maxY)
            val cp2x = p2x - (p3x - p1x) / 6f
            val cp2y = (p2y - (p3y - p1y) / 6f).coerceIn(minY, maxY)
            outPath.cubicTo(cp1x, cp1y, cp2x, cp2y, p2x, p2y.coerceIn(minY, maxY))
        }
    }
}
