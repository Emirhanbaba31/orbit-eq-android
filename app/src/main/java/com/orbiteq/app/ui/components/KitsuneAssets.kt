package com.orbiteq.app.ui.components

import android.content.Context
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

internal class KitsuneRig(
    val names: List<String>,
    val parent: IntArray,
    val joint: FloatArray,
    val end: FloatArray,
)

/**
 * Holds parsed kitsune geometry buffers and rig metadata. Never retains the texture bitmap.
 */
internal class KitsuneAssets private constructor(
    val vertexCount: Int,
    val faceCount: Int,
    val pxPerUnit: Float,
    val top: Float,
    val mid: Float,
    val boneCount: Int,
    val positions: FloatBuffer,
    val normals: ByteBuffer,
    val boneIndices: ByteBuffer,
    val boneWeights: ByteBuffer,
    val indices: ShortBuffer,
    private val boneNames: List<String>,
    private val boneParent: IntArray,
    private val boneJoint: FloatArray,
    private val boneEnd: FloatArray,
) {
    val indexCount: Int
        get() = faceCount * 3

    fun rig(): KitsuneRig = KitsuneRig(
        names = boneNames,
        parent = boneParent.copyOf(),
        joint = boneJoint.copyOf(),
        end = boneEnd.copyOf(),
    )

    companion object {
        const val BIN_PATH = "kitsune/kitsune.bin"
        const val TEX_PATH = "kitsune/kitsune.png"
        private const val POSITION_SCALE = 1f / 30000f
        private const val MAX_VERTICES = 65536

        @Volatile
        private var cached: KitsuneAssets? = null

        fun load(context: Context): KitsuneAssets {
            cached?.let { return it }
            synchronized(this) {
                cached?.let { return it }
                val bytes = context.assets.open(BIN_PATH).use { it.readBytes() }
                return parse(bytes).also { cached = it }
            }
        }

        fun parse(bytes: ByteArray): KitsuneAssets {
            if (bytes.size < 4) {
                throw IllegalStateException("Kitsune asset too short: ${bytes.size} bytes")
            }

            val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val headerLenLong = input.getInt().toLong() and 0xFFFFFFFFL
            val remainingAfterLen = bytes.size.toLong() - 4L
            if (headerLenLong <= 0L || headerLenLong > remainingAfterLen || headerLenLong > Int.MAX_VALUE) {
                throw IllegalStateException("Invalid kitsune header length: $headerLenLong")
            }
            val headerLen = headerLenLong.toInt()

            val headerJson = try {
                JSONObject(String(bytes, 4, headerLen, Charsets.UTF_8))
            } catch (e: JSONException) {
                throw IllegalStateException("Invalid kitsune header JSON", e)
            }

            val nv: Int
            val nf: Int
            val pxPerUnit: Float
            val top: Float
            val mid: Float
            val boneNames: List<String>
            val boneParent: IntArray
            val boneJoint: FloatArray
            val boneEnd: FloatArray
            try {
                nv = headerJson.getInt("nv")
                nf = headerJson.getInt("nf")
                pxPerUnit = headerJson.getDouble("pxPerUnit").toFloat()
                top = headerJson.getDouble("top").toFloat()
                mid = headerJson.getDouble("mid").toFloat()

                if (nv <= 0 || nv > MAX_VERTICES) {
                    throw IllegalStateException("Invalid vertex count: $nv")
                }
                if (nf <= 0) {
                    throw IllegalStateException("Invalid face count: $nf")
                }
                if (!pxPerUnit.isFinite() || pxPerUnit <= 0f || !top.isFinite() || !mid.isFinite()) {
                    throw IllegalStateException("Invalid texture projection constants")
                }

                val bones = headerJson.getJSONArray("bones")
                val bc = bones.length()
                if (bc <= 0 || bc > KitsuneFrame.BONES) {
                    throw IllegalStateException("Invalid bone count: $bc")
                }

                val names = ArrayList<String>(bc)
                boneParent = IntArray(bc)
                boneJoint = FloatArray(bc * 3)
                boneEnd = FloatArray(bc * 3)
                for (i in 0 until bc) {
                    val bone = bones.getJSONObject(i)
                    val name = bone.getString("name")
                    if (name.isEmpty()) {
                        throw IllegalStateException("Empty bone name at index $i")
                    }
                    names.add(name)

                    val parent = if (bone.isNull("parent")) -1 else bone.getInt("parent")
                    if (parent < -1 || parent >= bc || parent == i) {
                        throw IllegalStateException("Invalid parent $parent for bone $i")
                    }
                    boneParent[i] = parent

                    val j = bone.getJSONArray("j")
                    val e = bone.getJSONArray("e")
                    if (j.length() != 3 || e.length() != 3) {
                        throw IllegalStateException("Bone $i joint/end must have 3 floats")
                    }
                    val o = i * 3
                    for (c in 0 until 3) {
                        val jv = j.getDouble(c).toFloat()
                        val ev = e.getDouble(c).toFloat()
                        if (!jv.isFinite() || !ev.isFinite()) {
                            throw IllegalStateException("Non-finite bone coordinate at bone $i")
                        }
                        boneJoint[o + c] = jv
                        boneEnd[o + c] = ev
                    }
                }
                boneNames = names
            } catch (e: JSONException) {
                throw IllegalStateException("Missing or invalid kitsune header field", e)
            }

            val boneCount = boneNames.size
            val posBytes = nv.toLong() * 8L
            val normBytes = nv.toLong() * 4L
            val biBytes = nv.toLong() * 4L
            val bwBytes = nv.toLong() * 4L
            val idxBytes = nf.toLong() * 6L
            val expectedTotal = 4L + headerLenLong + posBytes + normBytes + biBytes + bwBytes + idxBytes
            if (bytes.size.toLong() != expectedTotal) {
                throw IllegalStateException(
                    "Kitsune asset size mismatch: got ${bytes.size}, expected $expectedTotal",
                )
            }

            input.position(4 + headerLen)

            // Normalized GL_SHORT divides by 32767, not 30000, so unpack positions to float here.
            val positions = ByteBuffer.allocateDirect(nv * 4 * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            for (i in 0 until nv * 4) {
                positions.put(input.getShort() * POSITION_SCALE)
            }
            positions.flip()

            val normals = ByteBuffer.allocateDirect(normBytes.toInt())
                .order(ByteOrder.nativeOrder())
            normals.put(bytes, input.position(), normBytes.toInt())
            normals.flip()
            input.position(input.position() + normBytes.toInt())

            val boneIndices = ByteBuffer.allocateDirect(biBytes.toInt())
                .order(ByteOrder.nativeOrder())
            val biOffset = input.position()
            for (i in 0 until nv * 4) {
                val bi = bytes[biOffset + i].toInt() and 0xFF
                if (bi >= boneCount) {
                    throw IllegalStateException("Bone index $bi out of range 0..${boneCount - 1}")
                }
            }
            boneIndices.put(bytes, biOffset, biBytes.toInt())
            boneIndices.flip()
            input.position(biOffset + biBytes.toInt())

            val boneWeights = ByteBuffer.allocateDirect(bwBytes.toInt())
                .order(ByteOrder.nativeOrder())
            val bwOffset = input.position()
            for (v in 0 until nv) {
                val base = bwOffset + v * 4
                val sum = (bytes[base].toInt() and 0xFF) +
                    (bytes[base + 1].toInt() and 0xFF) +
                    (bytes[base + 2].toInt() and 0xFF) +
                    (bytes[base + 3].toInt() and 0xFF)
                if (sum != 255) {
                    throw IllegalStateException("Bone weights for vertex $v sum to $sum, expected 255")
                }
            }
            boneWeights.put(bytes, bwOffset, bwBytes.toInt())
            boneWeights.flip()
            input.position(bwOffset + bwBytes.toInt())

            val indexCount = nf * 3
            val indices = ByteBuffer.allocateDirect(idxBytes.toInt())
                .order(ByteOrder.nativeOrder())
                .asShortBuffer()
            for (i in 0 until indexCount) {
                val raw = input.getShort()
                val idx = raw.toInt() and 0xFFFF
                if (idx >= nv) {
                    throw IllegalStateException("Triangle index $idx out of range 0..${nv - 1}")
                }
                indices.put(raw)
            }
            indices.flip()

            return KitsuneAssets(
                vertexCount = nv,
                faceCount = nf,
                pxPerUnit = pxPerUnit,
                top = top,
                mid = mid,
                boneCount = boneCount,
                positions = positions,
                normals = normals,
                boneIndices = boneIndices,
                boneWeights = boneWeights,
                indices = indices,
                boneNames = boneNames,
                boneParent = boneParent,
                boneJoint = boneJoint,
                boneEnd = boneEnd,
            )
        }
    }
}
