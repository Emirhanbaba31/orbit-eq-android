package com.orbiteq.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class KitsuneAssetsTest {

    private fun readRealAsset(): ByteArray {
        val candidates = listOf(
            File("src/main/assets/kitsune/kitsune.bin"),
            File("app/src/main/assets/kitsune/kitsune.bin"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate kitsune.bin from ${File(".").absolutePath}")
        return file.readBytes()
    }

    private fun buildHeaderOffset(bytes: ByteArray): Int {
        val headerLen = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
        return 4 + headerLen
    }

    @Test
    fun parsesRealAssetWithValidCountsWeightsIndicesAndRig() {
        val bytes = readRealAsset()
        val assets = KitsuneAssets.parse(bytes)

        assertTrue(assets.vertexCount > 0)
        assertTrue(assets.faceCount > 0)
        assertEquals(assets.faceCount * 3, assets.indexCount)
        assertEquals(KitsuneFrame.BONES, assets.boneCount)
        assertTrue(assets.pxPerUnit.isFinite() && assets.pxPerUnit > 0f)
        assertTrue(assets.top.isFinite())
        assertTrue(assets.mid.isFinite())

        assertEquals(assets.vertexCount * 4, assets.positions.capacity())
        assertEquals(assets.vertexCount * 4, assets.normals.capacity())
        assertEquals(assets.vertexCount * 4, assets.boneIndices.capacity())
        assertEquals(assets.vertexCount * 4, assets.boneWeights.capacity())
        assertEquals(assets.indexCount, assets.indices.capacity())

        for (i in 0 until assets.positions.capacity()) {
            assertTrue(assets.positions.get(i).isFinite())
        }

        for (v in 0 until assets.vertexCount) {
            val base = v * 4
            var sum = 0
            for (k in 0 until 4) {
                val bi = assets.boneIndices.get(base + k).toInt() and 0xFF
                assertTrue("boneIndex $bi out of range", bi in 0 until KitsuneFrame.BONES)
                sum += assets.boneWeights.get(base + k).toInt() and 0xFF
            }
            assertEquals("vertex $v weight sum", 255, sum)
        }

        for (i in 0 until assets.indexCount) {
            val idx = assets.indices.get(i).toInt() and 0xFFFF
            assertTrue("index $idx out of range", idx in 0 until assets.vertexCount)
        }

        val rig = assets.rig()
        assertEquals(22, rig.names.size)
        assertEquals(22, rig.parent.size)
        assertEquals(66, rig.joint.size)
        assertEquals(66, rig.end.size)
        for (i in 0 until 22) {
            assertTrue(rig.names[i].isNotEmpty())
            assertTrue(rig.parent[i] == -1 || (rig.parent[i] in 0 until 22 && rig.parent[i] != i))
        }
        for (i in 0 until 66) {
            assertTrue(rig.joint[i].isFinite())
            assertTrue(rig.end[i].isFinite())
        }

        // Mutating a returned rig must not affect subsequent calls.
        rig.parent[0] = 99
        rig.joint[0] = -999f
        assertTrue(assets.rig().parent[0] != 99)
        assertTrue(assets.rig().joint[0] != -999f)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsEmptyInput() {
        KitsuneAssets.parse(ByteArray(0))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsHeaderLengthBeyondBuffer() {
        val bytes = readRealAsset().copyOf(8)
        ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(99999)
        KitsuneAssets.parse(bytes)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsInvalidJsonHeader() {
        val bad = "{not-json".toByteArray(Charsets.UTF_8)
        val out = ByteArray(4 + bad.size)
        ByteBuffer.wrap(out, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(bad.size)
        System.arraycopy(bad, 0, out, 4, bad.size)
        KitsuneAssets.parse(out)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsTruncatedPayload() {
        val bytes = readRealAsset()
        KitsuneAssets.parse(bytes.copyOf(bytes.size - 2))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsTrailingBytes() {
        val bytes = readRealAsset()
        KitsuneAssets.parse(bytes.copyOf(bytes.size + 4))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsOutOfRangeBoneIndex() {
        val bytes = readRealAsset().copyOf()
        val nv = KitsuneAssets.parse(bytes).vertexCount
        val biOffset = buildHeaderOffset(bytes) + nv * 8 + nv * 4
        bytes[biOffset] = 22.toByte()
        KitsuneAssets.parse(bytes)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsBadWeightSum() {
        val bytes = readRealAsset().copyOf()
        val nv = KitsuneAssets.parse(bytes).vertexCount
        val bwOffset = buildHeaderOffset(bytes) + nv * 8 + nv * 4 + nv * 4
        val old = bytes[bwOffset].toInt() and 0xFF
        bytes[bwOffset] = if (old > 0) (old - 1).toByte() else 1.toByte()
        KitsuneAssets.parse(bytes)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsOutOfRangeTriangleIndex() {
        val bytes = readRealAsset().copyOf()
        val nv = KitsuneAssets.parse(bytes).vertexCount
        val idxOffset = buildHeaderOffset(bytes) + nv * 8 + nv * 4 + nv * 4 + nv * 4
        ByteBuffer.wrap(bytes, idxOffset, 2).order(ByteOrder.LITTLE_ENDIAN).putShort(nv.toShort())
        KitsuneAssets.parse(bytes)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsInvalidBoneCount() {
        val header = """{"nv":1,"nf":1,"pxPerUnit":1.0,"top":1.0,"mid":0.0,"bones":[]}"""
            .toByteArray(Charsets.UTF_8)
        val out = ByteArray(4 + header.size + 8 + 4 + 4 + 4 + 6)
        ByteBuffer.wrap(out, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(header.size)
        System.arraycopy(header, 0, out, 4, header.size)
        KitsuneAssets.parse(out)
    }
}
