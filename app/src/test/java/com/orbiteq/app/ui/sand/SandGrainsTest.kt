package com.orbiteq.app.ui.sand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SandGrainsTest {

    private val assets: SandAssets by lazy {
        val candidates = listOf(
            File("src/main/assets/${SandAssets.BIN_PATH}"),
            File("app/src/main/assets/${SandAssets.BIN_PATH}"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate ${SandAssets.BIN_PATH} from ${File(".").absolutePath}")
        SandAssets.parse(file.readBytes())
    }

    private fun halfToFloat(raw: Short): Float {
        val bits = raw.toInt() and 0xFFFF
        val sign = (bits and 0x8000) shl 16
        val exp = (bits ushr 10) and 0x1F
        val mant = bits and 0x03FF
        val out = when (exp) {
            0 -> if (mant == 0) {
                sign
            } else {
                var e = -14
                var m = mant
                while ((m and 0x0400) == 0) {
                    m = m shl 1
                    e--
                }
                m = m and 0x03FF
                sign or ((e + 127) shl 23) or (m shl 13)
            }
            31 -> sign or 0x7F800000 or (mant shl 13)
            else -> sign or ((exp - 15 + 127) shl 23) or (mant shl 13)
        }
        return Float.fromBits(out)
    }

    private fun normalLength(buf: java.nio.ByteBuffer, offset: Int): Float {
        val x = buf.get(offset) / 127f
        val y = buf.get(offset + 1) / 127f
        val z = buf.get(offset + 2) / 127f
        return sqrt(x * x + y * y + z * z)
    }

    @Test
    fun twoBuildsAreIdentical() {
        val count = 1_000
        val first = SandGrains.build(assets, count)
        val second = SandGrains.build(assets, count)
        assertEquals(count * SandGrains.STRIDE, first.remaining())
        assertEquals(first.remaining(), second.remaining())
        for (i in 0 until first.remaining()) {
            assertEquals("byte $i differs", first.get(i), second.get(i))
        }
    }

    @Test
    fun kindsHaveExactSharesInEveryPrefixOfOneHundred() {
        val count = 1_000
        val buf = SandGrains.build(assets, count).order(ByteOrder.nativeOrder())
        val shares = IntArray(4)
        for (i in 0 until count) {
            val kind = halfToFloat(buf.getShort(i * SandGrains.STRIDE + 22))
            assertTrue("unexpected kind $kind at $i", kind in listOf(0f, 1f, 2f, 3f))
            shares[kind.toInt()]++
            if ((i + 1) % 100 == 0) {
                val groups = (i + 1) / 100
                assertEquals("prefix ${i + 1} body", 46 * groups, shares[0])
                assertEquals("prefix ${i + 1} tail", 34 * groups, shares[1])
                assertEquals("prefix ${i + 1} record", 9 * groups, shares[2])
                assertEquals("prefix ${i + 1} plate", 11 * groups, shares[3])
            }
        }
    }

    @Test
    fun normalsAreUnitLengthAndHalfFloatsDecodeInExpectedRangesWithoutNaN() {
        val count = 2_000
        val buf = SandGrains.build(assets, count).order(ByteOrder.nativeOrder())
        var maskCount = 0
        for (i in 0 until count) {
            val base = i * SandGrains.STRIDE

            val hx = buf.getFloat(base)
            val hz = buf.getFloat(base + 4)
            val ho = buf.getFloat(base + 8)
            val hs = buf.getFloat(base + 12)
            assertTrue("home finite at $i", hx.isFinite() && hz.isFinite() && ho.isFinite() && hs.isFinite())
            assertTrue("hx $hx at $i", hx in -0.97f..0.97f)
            assertTrue("hz $hz at $i", hz in -0.97f..0.97f)
            assertTrue("ho $ho at $i", ho in -1f..1f)
            assertTrue("hs $hs at $i", hs in 0f..1f)

            val fx = halfToFloat(buf.getShort(base + 16))
            val fy = halfToFloat(buf.getShort(base + 18))
            val fz = halfToFloat(buf.getShort(base + 20))
            val kind = halfToFloat(buf.getShort(base + 22))
            assertTrue("fx finite at $i", fx.isFinite() && fy.isFinite() && fz.isFinite() && kind.isFinite())
            when (kind) {
                0f -> {
                    assertTrue("body pos at $i: $fx $fy $fz", abs(fx) <= 1.15f && abs(fy) <= 1.15f && abs(fz) <= 1.15f)
                    assertEquals("body normal $i", 1f, normalLength(buf, base + 24), 0.02f)
                }
                1f -> assertTrue("tail at $i: $fx $fy $fz", fx in 0f..8f && fy in 0f..1f && fz in 0f..1f)
                2f -> assertTrue("record at $i: $fx $fy $fz", fx in 0f..1f && fy in 0f..1f && fz in 0f..1f)
                3f -> assertTrue("plate at $i: $fx $fy $fz", fx == 0f && fy == 0f && fz == 0f)
                else -> throw AssertionError("unexpected kind $kind at $i")
            }

            val px = halfToFloat(buf.getShort(base + 36))
            val py = halfToFloat(buf.getShort(base + 38))
            val pz = halfToFloat(buf.getShort(base + 40))
            val tn = halfToFloat(buf.getShort(base + 42))
            assertTrue("hp finite at $i", px.isFinite() && py.isFinite() && pz.isFinite() && tn.isFinite())
            assertTrue("hp pos at $i: $px $py $pz", abs(px) <= 1.5f && abs(py) <= 1.5f && abs(pz) <= 1.5f)
            assertTrue("hp tone $tn at $i", tn in 0.4f..1.75f)
            assertEquals("headphone normal $i", 1f, normalLength(buf, base + 44), 0.02f)

            val mx = halfToFloat(buf.getShort(base + 48))
            val my = halfToFloat(buf.getShort(base + 50))
            val mz = halfToFloat(buf.getShort(base + 52))
            val mt = halfToFloat(buf.getShort(base + 54))
            assertTrue("mask finite at $i", mx.isFinite() && my.isFinite() && mz.isFinite() && mt.isFinite())
            if (mt >= 0f) {
                maskCount++
                assertTrue("mask tone $mt at $i", mt in 0f..1f)
                assertTrue("mask pos at $i: $mx $my $mz", abs(mx) <= 2f && abs(my) <= 2f && abs(mz) <= 2f)
                assertEquals("mask normal $i", 1f, normalLength(buf, base + 56), 0.02f)
            } else {
                assertEquals(-1f, mt, 0f)
            }
        }
        assertTrue("expected mask points", maskCount > 0)
    }

    @Test
    fun startBuildsFiniteDynamicBufferWithExpectedSize() {
        val count = 200
        val staticBuf = SandGrains.build(assets, count)
        val dynamicBuf = SandGrains.start(staticBuf, count).order(ByteOrder.nativeOrder())
        assertEquals(count * SandGrains.DYNAMIC_STRIDE, dynamicBuf.remaining())
        for (i in 0 until count * SandGrains.DYNAMIC_FLOATS) {
            assertTrue("dynamic float $i", dynamicBuf.getFloat(i * 4).isFinite())
        }
    }

    @Test
    fun buildingFullCloudFinishesBelowOnePointFiveSeconds() {
        SandGrains.build(assets, 1_000)
        val start = System.nanoTime()
        val full = SandGrains.build(assets, SandFrame.GRAINS)
        val elapsedMs = (System.nanoTime() - start) / 1e6
        assertEquals(SandFrame.GRAINS * SandGrains.STRIDE, full.remaining())
        assertTrue("build took %.1f ms".format(elapsedMs), elapsedMs < 1_500.0)
    }
}
