package com.orbiteq.app.ui.sand

import android.content.Context
import com.orbiteq.app.ui.components.KitsuneRig
import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parsed point cloud and rig metadata for the sand fox scene.
 */
internal class SandAssets(
    val rig: KitsuneRig,
    val points: ByteBuffer,
    val pointCount: Int,
) {
    companion object {
        const val BIN_PATH = "sand/fox.bin"
        const val RECORD_BYTES = 19
        const val MAX_BONES = 22

        @Volatile
        private var cached: SandAssets? = null

        fun load(context: Context): SandAssets {
            cached?.let { return it }
            synchronized(this) {
                cached?.let { return it }
                val bytes = context.assets.open(BIN_PATH).use { it.readBytes() }
                return parse(bytes).also { cached = it }
            }
        }

        fun parse(bytes: ByteArray): SandAssets {
            if (bytes.size < 4) {
                throw IllegalStateException("Sand asset too short: ${bytes.size} bytes")
            }

            val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val headerLenLong = input.getInt().toLong() and 0xFFFFFFFFL
            val remaining = bytes.size.toLong() - 4L
            if (headerLenLong <= 0L || headerLenLong > remaining || headerLenLong > Int.MAX_VALUE) {
                throw IllegalStateException("Invalid sand header length: $headerLenLong")
            }
            val headerLen = headerLenLong.toInt()

            val headerJson = try {
                JSONObject(String(bytes, 4, headerLen, Charsets.UTF_8))
            } catch (e: JSONException) {
                throw IllegalStateException("Invalid sand header JSON", e)
            }

            val pointCount: Int
            val boneNames: List<String>
            val boneParent: IntArray
            val boneJoint: FloatArray
            val boneEnd: FloatArray
            try {
                pointCount = headerJson.getInt("n")
                if (pointCount <= 0) {
                    throw IllegalStateException("Invalid sand point count: $pointCount")
                }

                val bones = headerJson.getJSONArray("bones")
                val bc = bones.length()
                if (bc <= 0 || bc > MAX_BONES) {
                    throw IllegalStateException("Invalid sand bone count: $bc")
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
                throw IllegalStateException("Missing or invalid sand header field", e)
            }

            val recordBytesLong = pointCount.toLong() * RECORD_BYTES.toLong()
            val expectedTotal = 4L + headerLenLong + recordBytesLong
            if (bytes.size.toLong() != expectedTotal) {
                throw IllegalStateException(
                    "Sand asset size mismatch: got ${bytes.size}, expected $expectedTotal",
                )
            }

            val dataOffset = 4 + headerLen
            val recordBytes = recordBytesLong.toInt()
            val boneCount = boneNames.size
            for (i in 0 until pointCount) {
                val base = dataOffset + i * RECORD_BYTES + 11
                for (j in 0 until 4) {
                    val bi = bytes[base + j].toInt() and 0xFF
                    if (bi >= MAX_BONES || bi >= boneCount) {
                        throw IllegalStateException(
                            "Bone index $bi at point $i out of range 0..${minOf(MAX_BONES, boneCount) - 1}",
                        )
                    }
                }
            }

            val points = ByteBuffer.allocateDirect(recordBytes).order(ByteOrder.LITTLE_ENDIAN)
            points.put(bytes, dataOffset, recordBytes)
            points.flip()

            val rig = KitsuneRig(
                names = boneNames,
                parent = boneParent,
                joint = boneJoint,
                end = boneEnd,
            )
            return SandAssets(rig = rig, points = points, pointCount = pointCount)
        }
    }
}
