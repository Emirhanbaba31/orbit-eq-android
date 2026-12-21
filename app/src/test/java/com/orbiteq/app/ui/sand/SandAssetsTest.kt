package com.orbiteq.app.ui.sand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SandAssetsTest {

    private fun readRealAsset(): ByteArray {
        val candidates = listOf(
            File("src/main/assets/${SandAssets.BIN_PATH}"),
            File("app/src/main/assets/${SandAssets.BIN_PATH}"),
        )
        return candidates.firstOrNull { it.isFile }?.readBytes()
            ?: error("Could not locate ${SandAssets.BIN_PATH} from ${File(".").absolutePath}")
    }

    private fun buildHeaderOffset(bytes: ByteArray): Int {
        val headerLen = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
        return 4 + headerLen
    }

    @Test
    fun parsesRealAssetWithValidCountsIndicesAndRig() {
        val bytes = readRealAsset()
        val assets = SandAssets.parse(bytes)

        assertTrue(assets.pointCount > 0)
        assertTrue(assets.points.isDirect)
        assertEquals(ByteOrder.LITTLE_ENDIAN, assets.points.order())
        assertEquals(0, assets.points.position())
        assertEquals(assets.pointCount * SandAssets.RECORD_BYTES, assets.points.remaining())

        val rig = assets.rig
        val bc = rig.names.size
        assertTrue("bone count $bc out of range", bc in 1..SandAssets.MAX_BONES)
        assertEquals(bc, rig.parent.size)
        assertEquals(bc * 3, rig.joint.size)
        assertEquals(bc * 3, rig.end.size)
        for (i in 0 until bc) {
            assertTrue(rig.names[i].isNotEmpty())
            assertTrue(rig.parent[i] == -1 || (rig.parent[i] in 0 until bc && rig.parent[i] != i))
        }
        for (i in 0 until bc * 3) {
            assertTrue(rig.joint[i].isFinite())
            assertTrue(rig.end[i].isFinite())
        }

        for (i in 0 until assets.pointCount) {
            val base = i * SandAssets.RECORD_BYTES + 11
            for (k in 0 until 4) {
                val bi = assets.points.get(base + k).toInt() and 0xFF
                assertTrue("boneIndex $bi at point $i out of range", bi in 0 until bc)
            }
        }
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsEmptyInput() {
        SandAssets.parse(ByteArray(0))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsHeaderLengthBeyondBuffer() {
        val bytes = readRealAsset().copyOf(8)
        ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(99999)
        SandAssets.parse(bytes)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsInvalidJsonHeader() {
        val bad = "{not-json".toByteArray(Charsets.UTF_8)
        val out = ByteArray(4 + bad.size)
        ByteBuffer.wrap(out, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(bad.size)
        System.arraycopy(bad, 0, out, 4, bad.size)
        SandAssets.parse(out)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsTruncatedPayload() {
        val bytes = readRealAsset()
        SandAssets.parse(bytes.copyOf(bytes.size - 2))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsTrailingBytes() {
        val bytes = readRealAsset()
        SandAssets.parse(bytes.copyOf(bytes.size + 4))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsOutOfRangeBoneIndex() {
        val bytes = readRealAsset().copyOf()
        val biOffset = buildHeaderOffset(bytes) + 11
        bytes[biOffset] = SandAssets.MAX_BONES.toByte()
        SandAssets.parse(bytes)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsZeroPointCount() {
        val header = """{"n":0,"bones":[{"name":"root","parent":null,"j":[0,0,0],"e":[0,1,0]}]}"""
            .toByteArray(Charsets.UTF_8)
        val out = ByteArray(4 + header.size)
        ByteBuffer.wrap(out, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(header.size)
        System.arraycopy(header, 0, out, 4, header.size)
        SandAssets.parse(out)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsEmptyBoneList() {
        val header = """{"n":1,"bones":[]}""".toByteArray(Charsets.UTF_8)
        val out = ByteArray(4 + header.size + SandAssets.RECORD_BYTES)
        ByteBuffer.wrap(out, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(header.size)
        System.arraycopy(header, 0, out, 4, header.size)
        SandAssets.parse(out)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsSelfParentingBone() {
        val header = """{"n":1,"bones":[{"name":"root","parent":0,"j":[0,0,0],"e":[0,1,0]}]}"""
            .toByteArray(Charsets.UTF_8)
        val out = ByteArray(4 + header.size + SandAssets.RECORD_BYTES)
        ByteBuffer.wrap(out, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(header.size)
        System.arraycopy(header, 0, out, 4, header.size)
        SandAssets.parse(out)
    }
}
