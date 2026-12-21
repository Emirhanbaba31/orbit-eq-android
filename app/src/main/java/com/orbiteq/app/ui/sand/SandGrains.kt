package com.orbiteq.app.ui.sand

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Packs static and initial dynamic sand grain buffers without per-grain allocations.
 *
 * Static stride (64 bytes):
 *   0  home: 4 x float32
 *   16 fx:   4 x float16 (w = kind: 0 body, 1 tail, 2 record, 3 plate)
 *   24 fn:   4 x int8 normalized (w = body tone 0..1)
 *   28 bi:   4 x uint8
 *   32 bw:   4 x uint8 normalized
 *   36 hp:   4 x float16 (w = headphone tone up to 1.7)
 *   44 hn:   4 x int8 normalized (w = body glow 0..1)
 *   48 fa:   4 x float16 (w = mask tone 0..1 or -1)
 *   56 fb:   4 x int8 normalized (w = mask glow 0..1)
 *   60 pad:  4 bytes
 */
internal object SandGrains {
    const val STRIDE = 64
    const val DYNAMIC_FLOATS = 12
    const val DYNAMIC_STRIDE = DYNAMIC_FLOATS * 4

    private const val RECORD_BYTES = SandAssets.RECORD_BYTES
    private const val INV_POS = 1f / 30000f
    private const val INV_NORM = 1f / 127f
    private const val INV_BYTE = 1f / 255f
    private const val INV_RAND24 = 1f / 16777216f
    private const val PI_F = PI.toFloat()
    private const val TWO_PI_APPROX = 6.2832f

    fun build(assets: SandAssets, count: Int = SandFrame.GRAINS): ByteBuffer {
        require(count >= 0) { "Grain count must be non-negative: $count" }

        val pts = assets.points.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val nb = assets.pointCount

        var headCount = 0
        for (k in 0 until nb) {
            val q = k * RECORD_BYTES
            val y = pts.getShort(q + 2) * INV_POS
            val nz = pts.get(q + 8) * INV_NORM
            if (y > 0.52f && nz > -0.05f) {
                headCount++
            }
        }
        val headIndices = IntArray(headCount)
        var hw = 0
        for (k in 0 until nb) {
            val q = k * RECORD_BYTES
            val y = pts.getShort(q + 2) * INV_POS
            val nz = pts.get(q + 8) * INV_NORM
            if (y > 0.52f && nz > -0.05f) {
                headIndices[hw++] = k
            }
        }

        val out = ByteBuffer.allocateDirect(count * STRIDE).order(ByteOrder.nativeOrder())
        var seed = 7

        fun next(): Float {
            seed = seed * 1664525 + 1013904223
            return (seed ushr 8) * INV_RAND24
        }

        for (i in 0 until count) {
            val base = i * STRIDE

            val hx = next() * 1.94f - 0.97f
            val hz = next() * 1.94f - 0.97f
            val ho = next() + next() - 1f
            val hs = next()
            out.putFloat(base, hx)
            out.putFloat(base + 4, hz)
            out.putFloat(base + 8, ho)
            out.putFloat(base + 12, hs)

            // Mask point sampled from upper forward-facing fox points.
            if (headCount > 0 && next() < 0.52f) {
                val q = headIndices[i % headCount] * RECORD_BYTES
                val w = 0.006f
                val mx = pts.getShort(q) * INV_POS + (next() - 0.5f) * w
                val my = pts.getShort(q + 2) * INV_POS + (next() - 0.5f) * w
                val mz = pts.getShort(q + 4) * INV_POS
                val tone = (pts.get(q + 9).toInt() and 0xFF) * INV_BYTE
                val glow = (pts.get(q + 10).toInt() and 0xFF) * INV_BYTE
                var mnx = pts.get(q + 6) * INV_NORM
                var mny = pts.get(q + 7) * INV_NORM
                var mnz = pts.get(q + 8) * INV_NORM
                val ml = sqrt(mnx * mnx + mny * mny + mnz * mnz)
                if (ml > 1e-6f) {
                    val inv = 1f / ml
                    mnx *= inv
                    mny *= inv
                    mnz *= inv
                } else {
                    mnx = 0f
                    mny = 1f
                    mnz = 0f
                }
                out.putShort(base + 48, floatToHalf(mx))
                out.putShort(base + 50, floatToHalf(my))
                out.putShort(base + 52, floatToHalf(mz))
                out.putShort(base + 54, floatToHalf(tone))
                out.put(base + 56, toSignedByte(mnx))
                out.put(base + 57, toSignedByte(mny))
                out.put(base + 58, toSignedByte(mnz))
                out.put(base + 59, toSignedByte(glow))
            } else {
                out.putShort(base + 48, 0)
                out.putShort(base + 50, 0)
                out.putShort(base + 52, 0)
                out.putShort(base + 54, HALF_NEG_ONE)
                out.put(base + 56, 0)
                out.put(base + 57, 0)
                out.put(base + 58, 0)
                out.put(base + 59, 0)
            }

            // Same proportion modulo 100 so any prefix of the buffer is a fair sample.
            val c = i % 100
            var bodyGlow = 0f
            if (c < 46 && nb > 0) {
                val k = ((i / 100) * 46 + c) % nb
                val q = k * RECORD_BYTES
                val bx = pts.getShort(q) * INV_POS
                val by = pts.getShort(q + 2) * INV_POS
                val bz = pts.getShort(q + 4) * INV_POS
                val tone = (pts.get(q + 9).toInt() and 0xFF) * INV_BYTE
                bodyGlow = (pts.get(q + 10).toInt() and 0xFF) * INV_BYTE
                var bnx = pts.get(q + 6) * INV_NORM
                var bny = pts.get(q + 7) * INV_NORM
                var bnz = pts.get(q + 8) * INV_NORM
                val bl = sqrt(bnx * bnx + bny * bny + bnz * bnz)
                if (bl > 1e-6f) {
                    val inv = 1f / bl
                    bnx *= inv
                    bny *= inv
                    bnz *= inv
                } else {
                    bnx = 0f
                    bny = 1f
                    bnz = 0f
                }
                out.putShort(base + 16, floatToHalf(bx))
                out.putShort(base + 18, floatToHalf(by))
                out.putShort(base + 20, floatToHalf(bz))
                out.putShort(base + 22, HALF_ZERO)
                out.put(base + 24, toSignedByte(bnx))
                out.put(base + 25, toSignedByte(bny))
                out.put(base + 26, toSignedByte(bnz))
                out.put(base + 27, toSignedByte(tone))
                out.put(base + 28, pts.get(q + 11))
                out.put(base + 29, pts.get(q + 12))
                out.put(base + 30, pts.get(q + 13))
                out.put(base + 31, pts.get(q + 14))
                out.put(base + 32, pts.get(q + 15))
                out.put(base + 33, pts.get(q + 16))
                out.put(base + 34, pts.get(q + 17))
                out.put(base + 35, pts.get(q + 18))
            } else if (c < 80) {
                val tailIdx = (i % 9).toFloat()
                val along = next().toDouble().pow(0.92).toFloat()
                val around = next()
                out.putShort(base + 16, floatToHalf(tailIdx))
                out.putShort(base + 18, floatToHalf(along))
                out.putShort(base + 20, floatToHalf(around))
                out.putShort(base + 22, HALF_ONE)
            } else if (c < 89) {
                val deckIdx = (i % 2).toFloat()
                val radius = if (next() < 0.17f) next() * 0.3f else sqrt(0.12f + 0.88f * next())
                val angle = next()
                out.putShort(base + 16, floatToHalf(deckIdx))
                out.putShort(base + 18, floatToHalf(radius))
                out.putShort(base + 20, floatToHalf(angle))
                out.putShort(base + 22, HALF_TWO)
            } else {
                out.putShort(base + 16, HALF_ZERO)
                out.putShort(base + 18, HALF_ZERO)
                out.putShort(base + 20, HALF_ZERO)
                out.putShort(base + 22, HALF_THREE)
            }

            // Headphones: headband, two cushions, two cups, and arms.
            val g = next()
            val sg = if (next() < 0.5f) -1f else 1f
            val a = next() * TWO_PI_APPROX
            val b = next() * TWO_PI_APPROX
            val px: Float
            val py: Float
            val pz: Float
            var nx: Float
            var ny: Float
            var nz: Float
            val tn: Float
            if (g < 0.30f) {
                val th = (next() * 1.06f - 0.03f) * PI_F
                val w = (next() * 2f - 1f) * 0.115f
                val sq = if (next() < 0.5f) 1f else -1f
                val rr = 0.70f + sq * 0.024f
                val pd = abs(th - PI_F * 0.5f) < 0.62f
                val cth = cos(th)
                val sth = sin(th)
                px = cth * rr * 0.93f
                py = sth * rr * 1.02f + 0.03f
                pz = w
                nx = cth * sq
                ny = sth * sq
                nz = w * 3f
                tn = when {
                    sq < 0f -> if (pd) 0.42f else 0.6f
                    abs(w) > 0.095f -> 1.25f
                    else -> 0.86f
                }
            } else if (g < 0.60f) {
                val r1 = 0.235f
                val r2 = 0.075f
                val cx = cos(b)
                val sx = sin(b)
                val ca = cos(a)
                val sa = sin(a)
                val y = ca * (r1 + r2 * cx)
                val z = sa * (r1 * 0.86f + r2 * cx)
                px = sg * (0.575f - r2 * 0.95f * sx - 0.02f)
                py = y * 1.12f - 0.10f
                pz = z
                nx = -sg * sx
                ny = ca * cx
                nz = sa * cx
                tn = 0.42f
            } else if (g < 0.92f) {
                val r = sqrt(next())
                val ca = cos(a)
                val sa = sin(a)
                val y = ca * r * 0.285f
                val z = sa * r * 0.245f
                val dm = 0.085f * sqrt(max(0f, 1f - r.toDouble().pow(3.2).toFloat()))
                val r4 = r * r * r * r
                px = sg * (0.625f + dm)
                py = y * 1.12f - 0.10f
                pz = z
                nx = sg
                ny = ca * r4 * 1.5f
                nz = sa * r4 * 1.5f
                tn = when {
                    r > 0.60f && r < 0.645f -> 1.7f
                    r > 0.9f -> 1.15f
                    r < 0.6f -> 0.78f + 0.12f * sin(r * 90f)
                    else -> 0.86f
                }
            } else {
                val h = next()
                val z = (next() * 2f - 1f) * 0.05f
                px = sg * (0.66f + 0.012f * cos(a))
                py = -0.02f + h * 0.30f
                pz = z
                nx = sg
                ny = 0f
                nz = z * 8f
                tn = 1.3f
            }

            val hl = sqrt(nx * nx + ny * ny + nz * nz)
            if (hl > 1e-6f) {
                val inv = 1f / hl
                nx *= inv
                ny *= inv
                nz *= inv
            } else {
                nx = 0f
                ny = 1f
                nz = 0f
            }

            out.putShort(base + 36, floatToHalf(px))
            out.putShort(base + 38, floatToHalf(py - 0.10f))
            out.putShort(base + 40, floatToHalf(pz))
            out.putShort(base + 42, floatToHalf(tn))
            out.put(base + 44, toSignedByte(nx))
            out.put(base + 45, toSignedByte(ny))
            out.put(base + 46, toSignedByte(nz))
            out.put(base + 47, toSignedByte(bodyGlow))
        }

        out.position(0)
        out.limit(count * STRIDE)
        return out
    }

    fun start(static: ByteBuffer, count: Int): ByteBuffer {
        require(count >= 0) { "Grain count must be non-negative: $count" }
        require(static.capacity() >= count * STRIDE) { "Static buffer too small for $count grains" }

        val src = static.duplicate().order(ByteOrder.nativeOrder())
        val out = ByteBuffer.allocateDirect(count * DYNAMIC_STRIDE).order(ByteOrder.nativeOrder())
        var seed = 7

        fun next(): Float {
            seed = seed * 1664525 + 1013904223
            return (seed ushr 8) * INV_RAND24
        }

        for (i in 0 until count) {
            val s = i * STRIDE
            val d = i * DYNAMIC_STRIDE
            val hx = src.getFloat(s)
            val hz = src.getFloat(s + 4)
            out.putFloat(d, hx)
            out.putFloat(d + 4, 0.9f + next() * 2.4f)
            out.putFloat(d + 8, hz)
            out.putFloat(d + 12, 1f)
            out.putFloat(d + 16, 0f)
            out.putFloat(d + 20, 0f)
            out.putFloat(d + 24, 0f)
            out.putFloat(d + 28, 0f)
            out.putFloat(d + 32, 0f)
            out.putFloat(d + 36, 1f)
            out.putFloat(d + 40, 0f)
            out.putFloat(d + 44, 1f)
        }

        out.position(0)
        out.limit(count * DYNAMIC_STRIDE)
        return out
    }

    private fun toSignedByte(v: Float): Byte = (v.coerceIn(-1f, 1f) * 127f).roundToInt().toByte()

    // IEEE 754 binary32 to binary16 with round-to-nearest-even.
    private fun floatToHalf(value: Float): Short {
        val bits = value.toRawBits()
        val sign = (bits ushr 16) and 0x8000
        val absBits = bits and 0x7FFFFFFF
        if (absBits >= 0x47800000) {
            return if (absBits > 0x7F800000) {
                (sign or 0x7E00).toShort()
            } else {
                (sign or 0x7C00).toShort()
            }
        }
        if (absBits < 0x38800000) {
            val exp = absBits ushr 23
            if (exp < 103) {
                return sign.toShort()
            }
            val mant = (absBits and 0x007FFFFF) or 0x00800000
            val shift = 126 - exp
            val roundBit = 1 shl (shift - 1)
            val subnormal = (mant + roundBit - 1 + ((mant ushr shift) and 1)) ushr shift
            return (sign or subnormal).toShort()
        }
        val shifted = absBits - 0x38000000
        val half = (shifted + 0x00000FFF + ((shifted ushr 13) and 1)) ushr 13
        return (sign or half).toShort()
    }

    private const val HALF_ZERO: Short = 0x0000
    private const val HALF_ONE: Short = 0x3C00
    private const val HALF_TWO: Short = 0x4000
    private const val HALF_THREE: Short = 0x4200
    private const val HALF_NEG_ONE: Short = 0xBC00.toShort()
}
