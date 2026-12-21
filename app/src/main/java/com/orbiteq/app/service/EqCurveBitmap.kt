package com.orbiteq.app.service

import android.graphics.Bitmap
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.ui.sand.GrainTile
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders the 31-band EQ response curve as layered sand inside a rounded cut channel onto a
 * compact ARGB_8888 Bitmap for RemoteViews. Independent of Compose/ui so it runs safely inside
 * the foreground service and AppWidgetProvider.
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
    private const val POSTS_MIN_WIDTH_DP: Float = 150f
    private const val GRAIN_SIZE_DP: Float = 1.3f

    private const val CHANNEL_R: Int = 0x0B
    private const val CHANNEL_G: Int = 0x0B
    private const val CHANNEL_B: Int = 0x0A
    private const val CHANNEL_ARGB: Int = 0xFF0B0B0A.toInt()
    private const val BOTTOM_LIP_ARGB: Int = 0x1FFFFFFF

    private val LOG_SPAN_20_TO_20K: Float = log2(20_000f / 20f)
    private val LAYER_TONES: FloatArray = floatArrayOf(0.98f, 0.72f, 0.92f, 0.64f, 0.85f, 0.58f)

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
        val pixels = IntArray(widthPx * heightPx)

        val hasPosts = widthDp > POSTS_MIN_WIDTH_DP && widthPx >= 12
        val postW = if (hasPosts) (3.5f * effectiveScale).roundToInt().coerceIn(2, widthPx / 8) else 0
        val postGap = if (hasPosts) (2f * effectiveScale).roundToInt().coerceAtLeast(1) else 0

        val cLeft = if (hasPosts) (postW + postGap).coerceAtMost(widthPx / 4) else 0
        val cRight = if (hasPosts) (widthPx - postW - postGap).coerceAtLeast(cLeft + 1) else widthPx
        val cTop = 0
        val lipPx = if (heightPx >= 8) (1f * effectiveScale).roundToInt().coerceIn(1, 2) else 0
        val cBottom = (heightPx - lipPx).coerceAtLeast(cTop + 1)
        val cWidth = (cRight - cLeft).coerceAtLeast(1)
        val cHeight = (cBottom - cTop).coerceAtLeast(1)

        val radius = ((if (hasPosts) 6f else 5f) * effectiveScale).coerceAtMost(minOf(cWidth, cHeight) * 0.45f)
        val topMargin = (2.5f * effectiveScale).coerceAtLeast(1f).coerceAtMost(cHeight * 0.30f)
        val minSand = (3.5f * effectiveScale).coerceAtLeast(1.5f).coerceAtMost(cHeight * 0.25f)
        val curveTop = cTop + topMargin
        val curveBottom = (cBottom - minSand).coerceAtLeast(curveTop)
        val zeroY = (curveTop + curveBottom) * 0.5f
        val zeroHalf = (0.45f * effectiveScale).coerceAtLeast(0.5f)
        val topShadowPx = (3.5f * effectiveScale).coerceAtLeast(2f)

        val grainPx = (GRAIN_SIZE_DP * effectiveScale).coerceAtLeast(1f)
        val invGrainPx = 1f / grainPx
        val tile = GrainTile.of(grainPx)
        val glowSpan = (12f * effectiveScale).coerceAtLeast(3f)
        val invGlowSpan = 1f / glowSpan

        val sanitizedDb = FloatArray(BAND_COUNT) { i ->
            val v = curve31Db.getOrElse(i) { 0f }
            if (v.isFinite()) v.coerceIn(-GRAPH_RANGE_DB, GRAPH_RANGE_DB) else 0f
        }

        val surfaceY = FloatArray(cWidth)
        val waveOffset = FloatArray(cWidth)
        val colR = IntArray(cWidth)
        val colG = IntArray(cWidth)
        val colB = IntArray(cWidth)
        val specBoost = FloatArray(cWidth)

        val readableSolid = if (!useHueGradient) {
            NotificationColorUtils.readableOnDark(
                accentArgb = NotificationColorUtils.withFullAlpha(accentColor),
                darkBgArgb = CHANNEL_ARGB,
                minContrast = 4.5,
            )
        } else {
            0
        }
        val solidR = (readableSolid shr 16) and 0xFF
        val solidG = (readableSolid shr 8) and 0xFF
        val solidB = readableSolid and 0xFF
        val gradColors = if (useHueGradient) {
            hueGradientColors(alpha = 0xFF, saturation = 0.72f, value = 1.0f)
        } else {
            null
        }
        val specCount = if (showSpectrumBars) spectrumBins36.size else 0
        val denom = if (cWidth > 1) (cWidth - 1).toFloat() else 1f
        var seg = 0

        for (i in 0 until cWidth) {
            val u = i / denom
            while (seg < BAND_COUNT - 2 && ISO_31_LOG_FRACTIONS[seg + 1] < u) {
                seg++
            }
            val f1 = ISO_31_LOG_FRACTIONS[seg]
            val f2 = ISO_31_LOG_FRACTIONS[seg + 1]
            val t = if (f2 > f1) ((u - f1) / (f2 - f1)).coerceIn(0f, 1f) else 0f
            val p0 = sanitizedDb[(seg - 1).coerceAtLeast(0)]
            val p1 = sanitizedDb[seg]
            val p2 = sanitizedDb[seg + 1]
            val p3 = sanitizedDb[(seg + 2).coerceAtMost(BAND_COUNT - 1)]
            val t2 = t * t
            val t3 = t2 * t
            val db = p1 + 0.5f * (
                (p2 - p0) * t +
                    (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                    (3f * (p1 - p2) + p3 - p0) * t3
                )
            surfaceY[i] = curveY(db.coerceIn(-GRAPH_RANGE_DB, GRAPH_RANGE_DB), curveTop, curveBottom)
            waveOffset[i] = 0.24f * sin(u * 5.2f + 1f) + 0.10f * sin(u * 14f)

            if (gradColors != null) {
                val gPos = u * (gradColors.size - 1)
                val gIdx = gPos.toInt().coerceIn(0, gradColors.size - 2)
                val gFrac = gPos - gIdx
                val c0 = gradColors[gIdx]
                val c1 = gradColors[gIdx + 1]
                val r0 = (c0 shr 16) and 0xFF
                val g0 = (c0 shr 8) and 0xFF
                val b0 = c0 and 0xFF
                colR[i] = (r0 + (((c1 shr 16) and 0xFF) - r0) * gFrac).toInt()
                colG[i] = (g0 + (((c1 shr 8) and 0xFF) - g0) * gFrac).toInt()
                colB[i] = (b0 + ((c1 and 0xFF) - b0) * gFrac).toInt()
            } else {
                colR[i] = solidR
                colG[i] = solidG
                colB[i] = solidB
            }

            if (specCount > 0) {
                val amp = if (specCount == 1) {
                    val v = spectrumBins36[0]
                    if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
                } else {
                    val sPos = u * (specCount - 1)
                    val sIdx = sPos.toInt().coerceIn(0, specCount - 2)
                    val sFrac = sPos - sIdx
                    val v0 = spectrumBins36[sIdx].let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                    val v1 = spectrumBins36[sIdx + 1].let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                    v0 + (v1 - v0) * sFrac
                }
                specBoost[i] = amp * 0.35f
            }
        }

        val midY = cTop + cHeight * 0.5f
        val leftCornerLimit = cLeft + radius
        val rightCornerLimit = cRight - radius
        val topCornerLimit = cTop + radius
        val bottomCornerLimit = cBottom - radius

        // Single pass over the channel bounding box.
        for (y in 0 until heightPx) {
            val rowOffset = y * widthPx
            val cy = y + 0.5f
            val inChannelY = y in cTop until cBottom
            val topShade = if (cy - cTop < topShadowPx) {
                0.35f + 0.65f * ((cy - cTop) / topShadowPx).coerceIn(0f, 1f)
            } else {
                1f
            }
            val zeroMask = (zeroHalf - abs(cy - zeroY) + 0.5f).coerceIn(0f, 1f)
            val cornerY = when {
                cy < topCornerLimit -> topCornerLimit - cy
                cy > bottomCornerLimit -> cy - bottomCornerLimit
                else -> 0f
            }
            val yDistEdge = minOf(cy - cTop, cBottom - cy)

            for (x in cLeft until cRight) {
                val cx = x + 0.5f
                val cornerX = when {
                    cx < leftCornerLimit -> leftCornerLimit - cx
                    cx > rightCornerLimit -> cx - rightCornerLimit
                    else -> 0f
                }
                val sdf = if (cornerX > 0f && cornerY > 0f) {
                    sqrt(cornerX * cornerX + cornerY * cornerY) - radius
                } else {
                    maxOf(cLeft - cx, cx - cRight, cTop - cy, cy - cBottom)
                }

                val shapeCov = (0.5f - sdf).coerceIn(0f, 1f)
                if (shapeCov <= 0f) {
                    // Subtle 12% white bottom lip right under the cut channel.
                    if (lipPx > 0 && cy >= midY && y >= cBottom) {
                        val lipCy = cy - lipPx
                        val lipCornerY = if (lipCy > bottomCornerLimit) lipCy - bottomCornerLimit else 0f
                        val lipSdf = if (cornerX > 0f && lipCornerY > 0f) {
                            sqrt(cornerX * cornerX + lipCornerY * lipCornerY) - radius
                        } else {
                            maxOf(cLeft - cx, cx - cRight, lipCy - cBottom)
                        }
                        if (lipSdf < 0.5f) {
                            pixels[rowOffset + x] = BOTTOM_LIP_ARGB
                        }
                    }
                    continue
                }
                if (!inChannelY) continue

                val colIdx = x - cLeft
                val sy = surfaceY[colIdx]
                val edgeShade = if (sdf > -1.2f || yDistEdge < 1.2f) 0.35f else 1f
                val cavityFactor = minOf(topShade, edgeShade)

                var r = (CHANNEL_R * cavityFactor).toInt()
                var g = (CHANNEL_G * cavityFactor).toInt()
                var b = (CHANNEL_B * cavityFactor).toInt()

                val sandCov = (cy + 0.5f - sy).coerceIn(0f, 1f)
                if (sandCov > 0f) {
                    val depthPx = (cy - sy).coerceAtLeast(0f)
                    val sandThickness = (cBottom - sy).coerceAtLeast(1f)
                    val depthNorm = (depthPx / sandThickness).coerceIn(0f, 1f)
                    val depthGrains = depthPx * invGrainPx

                    // The tile is made for controls that are drawn on; a small picture needs a little more light.
                    val grain = tile.at(x, y) * 1.32f

                    val layerShade = if (depthGrains < 1.5f) {
                        1.14f
                    } else {
                        val layerPos = (sqrt(depthNorm) * 4.5f + waveOffset[colIdx]).coerceAtLeast(0f)
                        val layerIdx = layerPos.toInt().coerceIn(0, LAYER_TONES.lastIndex)
                        val layerFrac = (layerPos - layerIdx).coerceIn(0f, 1f)
                        val strata = LAYER_TONES[layerIdx] * (0.86f + 0.14f * layerFrac)
                        strata * (1f - 0.40f * depthNorm)
                    }

                    val boost = specBoost[colIdx]
                    val musicFactor = if (boost > 0f) {
                        val near = (1f - depthPx * invGlowSpan).coerceIn(0f, 1f)
                        1f + boost * near * near
                    } else {
                        1f
                    }

                    val sandLight = grain * layerShade * musicFactor * (0.70f + 0.30f * cavityFactor)
                    val sr = (colR[colIdx] * sandLight).toInt().coerceIn(0, 255)
                    val sg = (colG[colIdx] * sandLight).toInt().coerceIn(0, 255)
                    val sb = (colB[colIdx] * sandLight).toInt().coerceIn(0, 255)

                    if (sandCov >= 1f) {
                        r = sr
                        g = sg
                        b = sb
                    } else {
                        r = (r + (sr - r) * sandCov).toInt()
                        g = (g + (sg - g) * sandCov).toInt()
                        b = (b + (sb - b) * sandCov).toInt()
                    }
                }

                // 0 dB line: 30% white outside the sand (100%), 25% of that over the sand (7.5%).
                if (zeroMask > 0f) {
                    val zeroAlpha = if (sandCov >= 0.5f) 0.075f * zeroMask else 0.30f * zeroMask
                    r = (r + (255 - r) * zeroAlpha).toInt()
                    g = (g + (255 - g) * zeroAlpha).toInt()
                    b = (b + (255 - b) * zeroAlpha).toInt()
                }

                val outA = (shapeCov * 255f).toInt().coerceIn(0, 255)
                pixels[rowOffset + x] = (outA shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        // Two thin brushed metal posts at the ends for wider pictures (> 150 dp).
        if (hasPosts) {
            drawMetalPost(pixels, widthPx, postW, 0, cTop, cBottom)
            drawMetalPost(pixels, widthPx, postW, widthPx - postW, cTop, cBottom)
        }

        bitmap.setPixels(pixels, 0, widthPx, 0, 0, widthPx, heightPx)
        return bitmap
    }

    private fun drawMetalPost(
        pixels: IntArray,
        stride: Int,
        postW: Int,
        startX: Int,
        topY: Int,
        bottomY: Int,
    ) {
        val h = (bottomY - topY).coerceAtLeast(1)
        val capR = (postW * 0.5f).coerceAtLeast(1f)
        val denomW = if (postW > 1) (postW - 1).toFloat() else 1f
        val denomH = if (h > 1) (h - 1).toFloat() else 1f

        val pR = IntArray(postW)
        val pG = IntArray(postW)
        val pB = IntArray(postW)
        for (lx in 0 until postW) {
            val t = lx / denomW
            if (t <= 0.4f) {
                val f = t / 0.4f
                pR[lx] = (0x4B + (0xA2 - 0x4B) * f).toInt()
                pG[lx] = (0x49 + (0x9E - 0x49) * f).toInt()
                pB[lx] = (0x43 + (0x95 - 0x43) * f).toInt()
            } else {
                val f = (t - 0.4f) / 0.6f
                pR[lx] = (0xA2 + (0x2A - 0xA2) * f).toInt()
                pG[lx] = (0x9E + (0x29 - 0x9E) * f).toInt()
                pB[lx] = (0x95 + (0x26 - 0x95) * f).toInt()
            }
        }

        for (y in topY until bottomY) {
            val rowOffset = y * stride
            val cy = y + 0.5f
            val vertShade = 1f - 0.14f * ((y - topY) / denomH)
            val endDy = when {
                cy < topY + capR -> (topY + capR) - cy
                cy > bottomY - capR -> cy - (bottomY - capR)
                else -> 0f
            }
            for (lx in 0 until postW) {
                val alpha = if (endDy > 0f) {
                    val dx = abs((lx + 0.5f) - capR)
                    (0.5f + capR - sqrt(dx * dx + endDy * endDy)).coerceIn(0f, 1f)
                } else {
                    1f
                }
                if (alpha <= 0f) continue
                val a = (alpha * 255f).toInt().coerceIn(0, 255)
                val r = (pR[lx] * vertShade).toInt().coerceIn(0, 255)
                val g = (pG[lx] * vertShade).toInt().coerceIn(0, 255)
                val b = (pB[lx] * vertShade).toInt().coerceIn(0, 255)
                pixels[rowOffset + startX + lx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
