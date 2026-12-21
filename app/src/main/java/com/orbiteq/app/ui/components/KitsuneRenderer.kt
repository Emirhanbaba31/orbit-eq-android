package com.orbiteq.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt

internal class KitsuneRenderer(
    private val assets: KitsuneAssets,
    private val context: Context,
) {
    private var created = false

    private var bodyProgram = 0
    private var tailProgram = 0
    private var discProgram = 0
    private var barProgram = 0
    private var floorProgram = 0
    private var spiritProgram = 0
    private var fireProgram = 0

    private var textureId = 0

    private var bodyVao = 0
    private var bodyPosVbo = 0
    private var bodyNormVbo = 0
    private var bodyBoneIdxVbo = 0
    private var bodyBoneWeightVbo = 0
    private var bodyEbo = 0

    private var quadVao = 0
    private var quadVbo = 0

    private var tailVao = 0
    private var tailVbo = 0

    // Uniform locations: body
    private var bodyLocCam = -1
    private var bodyLocView = -1
    private var bodyLocBones = -1
    private var bodyLocTx = -1
    private var bodyLocAcc = -1
    private var bodyLocBeat = -1
    private var bodyLocLit = -1
    private var bodyLocEye = -1
    private var bodyLocTex = -1

    // Uniform locations: disc
    private var discLocCam = -1
    private var discLocView = -1
    private var discLocC = -1
    private var discLocX = -1
    private var discLocY = -1
    private var discLocAcc = -1
    private var discLocSpin = -1
    private var discLocLv = -1
    private var discLocLit = -1
    private var discLocGlow = -1

    // Uniform locations: bar
    private var barLocCam = -1
    private var barLocView = -1
    private var barLocC = -1
    private var barLocX = -1
    private var barLocY = -1
    private var barLocCol = -1
    private var barLocAl = -1
    private var barLocAsp = -1
    private var barLocRd = -1

    // Uniform locations: tail
    private var tailLocCam = -1
    private var tailLocView = -1
    private var tailLocC = -1
    private var tailLocBone = -1
    private var tailLocT = -1
    private var tailLocLit = -1
    private var tailLocHot = -1

    // Uniform locations: floor
    private var floorLocCam = -1
    private var floorLocView = -1
    private var floorLocC = -1
    private var floorLocR = -1
    private var floorLocAcc = -1
    private var floorLocBone = -1
    private var floorLocLv = -1
    private var floorLocAm = -1
    private var floorLocHot = -1
    private var floorLocBeat = -1
    private var floorLocSh = -1

    // Uniform locations: spirit
    private var spiritLocCam = -1
    private var spiritLocView = -1
    private var spiritLocBones = -1
    private var spiritLocTx = -1
    private var spiritLocPiv = -1
    private var spiritLocOff = -1
    private var spiritLocSc = -1
    private var spiritLocAcc = -1
    private var spiritLocBone = -1
    private var spiritLocAm = -1
    private var spiritLocT = -1
    private var spiritLocBeat = -1
    private var spiritLocTex = -1

    // Uniform locations: fire
    private var fireLocCam = -1
    private var fireLocView = -1
    private var fireLocC = -1
    private var fireLocSz = -1
    private var fireLocAcc = -1
    private var fireLocBone = -1
    private var fireLocT = -1
    private var fireLocK = -1
    private var fireLocLit = -1
    private var fireLocHot = -1

    private val tailVertsPerTail = KitsuneFrame.TAIL_POINTS * 2
    private val tailTotalFloats = KitsuneFrame.TAILS * tailVertsPerTail * KitsuneFrame.TAIL_FLOATS

    // Single reused direct buffer shared across all uploads in draw() to avoid per-frame allocations.
    private val uploadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(tailTotalFloats * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    fun create() {
        if (created) return
        try {
            bodyProgram = buildProgram("body", "kitsune/body.vert", "kitsune/body.frag")
            tailProgram = buildProgram("tail", "kitsune/tail.vert", "kitsune/tail.frag")
            discProgram = buildProgram("disc", "kitsune/disc.vert", "kitsune/disc.frag")
            barProgram = buildProgram("bar", "kitsune/bar.vert", "kitsune/bar.frag")
            floorProgram = buildProgram("floor", "kitsune/floor.vert", "kitsune/floor.frag")
            spiritProgram = buildProgram("spirit", "kitsune/spirit.vert", "kitsune/spirit.frag")
            fireProgram = buildProgram("fire", "kitsune/fire.vert", "kitsune/fire.frag")

            cacheUniformLocations()
            textureId = loadTexture(KitsuneAssets.TEX_PATH)
            createBodyBuffers()
            createQuadBuffers()
            createTailBuffers()

            checkGlError("create")
            created = true
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun draw(frame: KitsuneFrame, width: Int, height: Int, headroom: Int = 0) {
        if (!created || width <= 0 || height <= 0) return

        // The real shape of the view, with optional top headroom reserved for the aura.
        val share = ((height - headroom).toFloat() / height).coerceIn(0.2f, 1f)
        val camW = KitsuneFrame.CAMERA[3] * share
        val viewX = height.toFloat() / width
        val viewW = share - 1f + share * frame.lift
        val bone = KitsuneFrame.BONE

        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        // Must enable depth writes before clearing or the previous frame's depth buffer persists.
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LESS)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // b) Floor ring and landing shockwave (depth write off)
        if (frame.floor > 0.004f || frame.shock < 1f) {
            GLES30.glDepthMask(false)
            GLES30.glUseProgram(floorProgram)
            setCamera(floorLocCam, floorLocView, camW, viewX, viewW)
            GLES30.glUniform3f(floorLocC, frame.floorX, -0.945f, 0.02f)
            GLES30.glUniform1f(floorLocR, 1.95f)
            GLES30.glUniform3f(floorLocAcc, frame.accent[0], frame.accent[1], frame.accent[2])
            GLES30.glUniform3f(floorLocBone, bone[0], bone[1], bone[2])
            GLES30.glUniform1fv(floorLocLv, 12, frame.grooves, 0)
            GLES30.glUniform1f(floorLocAm, frame.floor)
            GLES30.glUniform1f(floorLocHot, frame.hot)
            GLES30.glUniform1f(floorLocBeat, frame.beat)
            GLES30.glUniform1f(floorLocSh, frame.shock)
            GLES30.glBindVertexArray(quadVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glDepthMask(true)
        }

        // c) Spirit mask behind the DJ
        if (frame.spirit > 0.01f) {
            GLES30.glUseProgram(spiritProgram)
            setCamera(spiritLocCam, spiritLocView, camW, viewX, viewW)
            GLES30.glUniform4fv(spiritLocBones, 66, frame.bones, 0)
            GLES30.glUniform3f(spiritLocTx, assets.pxPerUnit, assets.top, assets.mid)
            GLES30.glUniform3f(spiritLocPiv, frame.spiritPivot[0], frame.spiritPivot[1], frame.spiritPivot[2])
            GLES30.glUniform3f(spiritLocOff, frame.spiritShift[0], frame.spiritShift[1], frame.spiritShift[2])
            GLES30.glUniform1f(spiritLocSc, frame.spiritScale)
            GLES30.glUniform3f(spiritLocAcc, frame.accent[0], frame.accent[1], frame.accent[2])
            GLES30.glUniform3f(spiritLocBone, bone[0], bone[1], bone[2])
            GLES30.glUniform1f(spiritLocAm, frame.spirit)
            GLES30.glUniform1f(spiritLocT, frame.time % 100f)
            GLES30.glUniform1f(spiritLocBeat, frame.beat)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
            GLES30.glUniform1i(spiritLocTex, 0)
            GLES30.glBindVertexArray(bodyVao)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, assets.indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
            // Keep the spirit mask behind the DJ and props.
            GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        }

        // d) Body
        GLES30.glUseProgram(bodyProgram)
        setCamera(bodyLocCam, bodyLocView, camW, viewX, viewW)
        GLES30.glUniform4fv(bodyLocBones, 66, frame.bones, 0)
        GLES30.glUniform3f(bodyLocTx, assets.pxPerUnit, assets.top, assets.mid)
        GLES30.glUniform3f(bodyLocAcc, frame.accent[0], frame.accent[1], frame.accent[2])
        GLES30.glUniform1f(bodyLocBeat, frame.beat)
        GLES30.glUniform1f(bodyLocLit, frame.light)
        GLES30.glUniform1f(bodyLocEye, frame.eyes)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(bodyLocTex, 0)
        GLES30.glBindVertexArray(bodyVao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, assets.indexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        // e) Records (decks plus flying small discs)
        val discCount = frame.discCount.coerceIn(0, KitsuneFrame.MAX_DISCS)
        if (discCount > 0) {
            GLES30.glUseProgram(discProgram)
            setCamera(discLocCam, discLocView, camW, viewX, viewW)
            GLES30.glUniform1fv(discLocLv, 12, frame.grooves, 0)
            GLES30.glUniform1f(discLocLit, frame.light)
            GLES30.glUniform1f(discLocGlow, frame.beat * frame.light * 0.7f)
            GLES30.glBindVertexArray(quadVao)
            for (i in 0 until discCount) {
                val d = i * 9
                val c = i * 3
                GLES30.glUniform3f(discLocC, frame.discs[d], frame.discs[d + 1], frame.discs[d + 2])
                GLES30.glUniform3f(discLocX, frame.discs[d + 3], frame.discs[d + 4], frame.discs[d + 5])
                GLES30.glUniform3f(discLocY, frame.discs[d + 6], frame.discs[d + 7], frame.discs[d + 8])
                GLES30.glUniform3f(discLocAcc, frame.discColors[c], frame.discColors[c + 1], frame.discColors[c + 2])
                GLES30.glUniform1f(discLocSpin, -frame.discSpin[i])
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
        }

        // f) Bars (depth write off)
        GLES30.glDepthMask(false)
        val barCount = frame.barCount.coerceIn(0, KitsuneFrame.MAX_BARS)
        if (barCount > 0) {
            GLES30.glUseProgram(barProgram)
            setCamera(barLocCam, barLocView, camW, viewX, viewW)
            GLES30.glBindVertexArray(quadVao)
            for (i in 0 until barCount) {
                val o = i * KitsuneFrame.BAR_FLOATS
                val hx = frame.bars[o + 3]
                val hy = frame.bars[o + 4]
                val hz = frame.bars[o + 5]
                val halfHeight = frame.bars[o + 6]
                val alpha = frame.bars[o + 10] * frame.light
                val axisLen = sqrt(hx * hx + hy * hy + hz * hz)
                if (axisLen <= 1e-6f || halfHeight <= 0f || alpha <= 0f) continue
                val asp = halfHeight / axisLen
                val rd = if (halfHeight < axisLen) asp else 1f
                GLES30.glUniform3f(barLocC, frame.bars[o], frame.bars[o + 1], frame.bars[o + 2])
                GLES30.glUniform3f(barLocX, hx, hy, hz)
                GLES30.glUniform3f(barLocY, 0f, halfHeight, 0f)
                GLES30.glUniform3f(barLocCol, frame.bars[o + 7], frame.bars[o + 8], frame.bars[o + 9])
                GLES30.glUniform1f(barLocAl, alpha)
                GLES30.glUniform1f(barLocAsp, asp)
                GLES30.glUniform1f(barLocRd, rd)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
        }

        // g) Tails in back-to-front order (depth write off)
        GLES30.glUseProgram(tailProgram)
        setCamera(tailLocCam, tailLocView, camW, viewX, viewW)
        GLES30.glUniform3f(tailLocBone, bone[0], bone[1], bone[2])
        GLES30.glUniform1f(tailLocT, frame.time)
        GLES30.glUniform1f(tailLocLit, 0.30f + 0.70f * frame.light)
        GLES30.glUniform1f(tailLocHot, frame.hot)

        uploadBuffer.clear()
        uploadBuffer.put(frame.tails, 0, tailTotalFloats)
        uploadBuffer.flip()

        GLES30.glBindVertexArray(tailVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, tailVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, tailTotalFloats * 4, uploadBuffer, GLES30.GL_DYNAMIC_DRAW)

        for (idx in frame.tailOrder) {
            if (idx !in 0 until KitsuneFrame.TAILS) continue
            val c = idx * 3
            GLES30.glUniform3f(tailLocC, frame.tailColors[c], frame.tailColors[c + 1], frame.tailColors[c + 2])
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, idx * tailVertsPerTail, tailVertsPerTail)
        }

        // h) Tail-tip flames (depth write still off)
        if (frame.light > 0.02f) {
            GLES30.glUseProgram(fireProgram)
            setCamera(fireLocCam, fireLocView, camW, viewX, viewW)
            GLES30.glUniform3f(fireLocBone, bone[0], bone[1], bone[2])
            GLES30.glUniform1f(fireLocT, frame.time)
            GLES30.glUniform1f(fireLocHot, frame.hot)
            GLES30.glBindVertexArray(quadVao)
            for (k in 0 until KitsuneFrame.TAILS) {
                val o = k * KitsuneFrame.FLAME_FLOATS
                val hw = frame.flames[o + 3]
                if (hw <= 0f) continue
                val c = k * 3
                GLES30.glUniform3f(fireLocC, frame.flames[o], frame.flames[o + 1], frame.flames[o + 2])
                GLES30.glUniform2f(fireLocSz, hw, frame.flames[o + 4])
                GLES30.glUniform3f(fireLocAcc, frame.flameColors[c], frame.flameColors[c + 1], frame.flameColors[c + 2])
                GLES30.glUniform1f(fireLocK, k.toFloat())
                GLES30.glUniform1f(fireLocLit, frame.flames[o + 5])
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
        }

        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
    }

    private fun setCamera(locCam: Int, locView: Int, camW: Float, viewX: Float, viewW: Float) {
        val cam = KitsuneFrame.CAMERA
        GLES30.glUniform4f(locCam, cam[0], cam[1], cam[2], camW)
        GLES30.glUniform4f(locView, viewX, 1f, KitsuneFrame.SHIFT_X, viewW)
    }

    fun release() {
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glUseProgram(0)

        deleteVao(bodyVao).also { bodyVao = 0 }
        deleteVao(quadVao).also { quadVao = 0 }
        deleteVao(tailVao).also { tailVao = 0 }

        deleteBuffer(bodyPosVbo).also { bodyPosVbo = 0 }
        deleteBuffer(bodyNormVbo).also { bodyNormVbo = 0 }
        deleteBuffer(bodyBoneIdxVbo).also { bodyBoneIdxVbo = 0 }
        deleteBuffer(bodyBoneWeightVbo).also { bodyBoneWeightVbo = 0 }
        deleteBuffer(bodyEbo).also { bodyEbo = 0 }
        deleteBuffer(quadVbo).also { quadVbo = 0 }
        deleteBuffer(tailVbo).also { tailVbo = 0 }

        if (textureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(textureId), 0)
            textureId = 0
        }

        deleteProgram(bodyProgram).also { bodyProgram = 0 }
        deleteProgram(tailProgram).also { tailProgram = 0 }
        deleteProgram(discProgram).also { discProgram = 0 }
        deleteProgram(barProgram).also { barProgram = 0 }
        deleteProgram(floorProgram).also { floorProgram = 0 }
        deleteProgram(spiritProgram).also { spiritProgram = 0 }
        deleteProgram(fireProgram).also { fireProgram = 0 }

        created = false
    }

    private fun cacheUniformLocations() {
        bodyLocCam = uniformLoc(bodyProgram, "cam")
        bodyLocView = uniformLoc(bodyProgram, "view")
        bodyLocBones = uniformLoc(bodyProgram, "B", "B[0]")
        bodyLocTx = uniformLoc(bodyProgram, "tx")
        bodyLocAcc = uniformLoc(bodyProgram, "acc")
        bodyLocBeat = uniformLoc(bodyProgram, "beat")
        bodyLocLit = uniformLoc(bodyProgram, "lit")
        bodyLocEye = uniformLoc(bodyProgram, "eye")
        bodyLocTex = uniformLoc(bodyProgram, "tex")

        discLocCam = uniformLoc(discProgram, "cam")
        discLocView = uniformLoc(discProgram, "view")
        discLocC = uniformLoc(discProgram, "c")
        discLocX = uniformLoc(discProgram, "x")
        discLocY = uniformLoc(discProgram, "y")
        discLocAcc = uniformLoc(discProgram, "acc")
        discLocSpin = uniformLoc(discProgram, "spin")
        discLocLv = uniformLoc(discProgram, "lv", "lv[0]")
        discLocLit = uniformLoc(discProgram, "lit")
        discLocGlow = uniformLoc(discProgram, "glow")

        barLocCam = uniformLoc(barProgram, "cam")
        barLocView = uniformLoc(barProgram, "view")
        barLocC = uniformLoc(barProgram, "c")
        barLocX = uniformLoc(barProgram, "x")
        barLocY = uniformLoc(barProgram, "y")
        barLocCol = uniformLoc(barProgram, "col")
        barLocAl = uniformLoc(barProgram, "al")
        barLocAsp = uniformLoc(barProgram, "asp")
        barLocRd = uniformLoc(barProgram, "rd")

        tailLocCam = uniformLoc(tailProgram, "cam")
        tailLocView = uniformLoc(tailProgram, "view")
        tailLocC = uniformLoc(tailProgram, "C")
        tailLocBone = uniformLoc(tailProgram, "bone")
        tailLocT = uniformLoc(tailProgram, "t")
        tailLocLit = uniformLoc(tailProgram, "lit")
        tailLocHot = uniformLoc(tailProgram, "hot")

        floorLocCam = uniformLoc(floorProgram, "cam")
        floorLocView = uniformLoc(floorProgram, "view")
        floorLocC = uniformLoc(floorProgram, "c")
        floorLocR = uniformLoc(floorProgram, "R")
        floorLocAcc = uniformLoc(floorProgram, "acc")
        floorLocBone = uniformLoc(floorProgram, "bone")
        floorLocLv = uniformLoc(floorProgram, "lv", "lv[0]")
        floorLocAm = uniformLoc(floorProgram, "am")
        floorLocHot = uniformLoc(floorProgram, "hot")
        floorLocBeat = uniformLoc(floorProgram, "beat")
        floorLocSh = uniformLoc(floorProgram, "sh")

        spiritLocCam = uniformLoc(spiritProgram, "cam")
        spiritLocView = uniformLoc(spiritProgram, "view")
        spiritLocBones = uniformLoc(spiritProgram, "B", "B[0]")
        spiritLocTx = uniformLoc(spiritProgram, "tx")
        spiritLocPiv = uniformLoc(spiritProgram, "piv")
        spiritLocOff = uniformLoc(spiritProgram, "off")
        spiritLocSc = uniformLoc(spiritProgram, "sc")
        spiritLocAcc = uniformLoc(spiritProgram, "acc")
        spiritLocBone = uniformLoc(spiritProgram, "bone")
        spiritLocAm = uniformLoc(spiritProgram, "am")
        spiritLocT = uniformLoc(spiritProgram, "t")
        spiritLocBeat = uniformLoc(spiritProgram, "beat")
        spiritLocTex = uniformLoc(spiritProgram, "tex")

        fireLocCam = uniformLoc(fireProgram, "cam")
        fireLocView = uniformLoc(fireProgram, "view")
        fireLocC = uniformLoc(fireProgram, "c")
        fireLocSz = uniformLoc(fireProgram, "sz")
        fireLocAcc = uniformLoc(fireProgram, "acc")
        fireLocBone = uniformLoc(fireProgram, "bone")
        fireLocT = uniformLoc(fireProgram, "t")
        fireLocK = uniformLoc(fireProgram, "k")
        fireLocLit = uniformLoc(fireProgram, "lit")
        fireLocHot = uniformLoc(fireProgram, "hot")
    }

    private fun createBodyBuffers() {
        val vao = genVertexArray()
        bodyVao = vao
        GLES30.glBindVertexArray(vao)

        val posBuf = assets.positions.duplicate().apply { rewind() }
        bodyPosVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bodyPosVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, posBuf.remaining() * 4, posBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, 0, 0)

        val normBuf = assets.normals.duplicate().apply { rewind() }
        bodyNormVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bodyNormVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, normBuf.remaining(), normBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(1)
        // Signed normalized GL_BYTE divides by 127; stride 4 skips the padding byte.
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_BYTE, true, 4, 0)

        val biBuf = assets.boneIndices.duplicate().apply { rewind() }
        bodyBoneIdxVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bodyBoneIdxVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, biBuf.remaining(), biBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(2)
        // uvec4 attribute requires integer pointer.
        GLES30.glVertexAttribIPointer(2, 4, GLES30.GL_UNSIGNED_BYTE, 0, 0)

        val bwBuf = assets.boneWeights.duplicate().apply { rewind() }
        bodyBoneWeightVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bodyBoneWeightVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, bwBuf.remaining(), bwBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_UNSIGNED_BYTE, true, 0, 0)

        val idxBuf = assets.indices.duplicate().apply { rewind() }
        bodyEbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, bodyEbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idxBuf.remaining() * 2, idxBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun createQuadBuffers() {
        val quad = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )
        uploadBuffer.clear()
        uploadBuffer.put(quad)
        uploadBuffer.flip()

        quadVao = genVertexArray()
        GLES30.glBindVertexArray(quadVao)
        quadVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, uploadBuffer, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun createTailBuffers() {
        val stride = KitsuneFrame.TAIL_FLOATS * 4
        tailVao = genVertexArray()
        GLES30.glBindVertexArray(tailVao)
        tailVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, tailVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, tailTotalFloats * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, stride, 3 * 4)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun loadTexture(path: String): Int {
        val opts = BitmapFactory.Options().apply {
            inPremultiplied = false
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = context.assets.open(path).use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: throw IllegalStateException("Failed to decode texture: $path")

        try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = ByteBuffer.allocateDirect(bitmap.byteCount)
                .order(ByteOrder.nativeOrder())
            bitmap.copyPixelsToBuffer(pixels)
            pixels.flip()

            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            val id = ids[0]
            if (id == 0) throw IllegalStateException("glGenTextures failed")

            val rowBytes = bitmap.rowBytes
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            if (rowBytes != width * 4) {
                GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, rowBytes / 4)
            }
            // Direct pixel upload avoids GLUtils premultiplication differences across drivers.
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA,
                width,
                height,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_UNSIGNED_BYTE,
                pixels,
            )
            if (rowBytes != width * 4) {
                GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
            }
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            return id
        } finally {
            bitmap.recycle()
        }
    }

    private fun buildProgram(name: String, vertPath: String, fragPath: String): Int {
        val vertSrc = readAssetText(vertPath)
        val fragSrc = readAssetText(fragPath)
        val vert = compileShader(GLES30.GL_VERTEX_SHADER, vertPath, vertSrc)
        val frag = try {
            compileShader(GLES30.GL_FRAGMENT_SHADER, fragPath, fragSrc)
        } catch (t: Throwable) {
            GLES30.glDeleteShader(vert)
            throw t
        }
        val program = GLES30.glCreateProgram()
        if (program == 0) {
            GLES30.glDeleteShader(vert)
            GLES30.glDeleteShader(frag)
            throw IllegalStateException("glCreateProgram failed for $name")
        }
        GLES30.glAttachShader(program, vert)
        GLES30.glAttachShader(program, frag)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDetachShader(program, vert)
        GLES30.glDetachShader(program, frag)
        GLES30.glDeleteShader(vert)
        GLES30.glDeleteShader(frag)
        if (status[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw IllegalStateException("Program link failed ($name): $log")
        }
        return program
    }

    private fun compileShader(type: Int, path: String, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) {
            throw IllegalStateException("glCreateShader failed for $path")
        }
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw IllegalStateException("Shader compile failed ($path): $log")
        }
        return shader
    }

    private fun readAssetText(path: String): String =
        context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun uniformLoc(program: Int, name: String, fallback: String? = null): Int {
        val loc = GLES30.glGetUniformLocation(program, name)
        if (loc >= 0 || fallback == null) return loc
        return GLES30.glGetUniformLocation(program, fallback)
    }

    private fun genVertexArray(): Int {
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        if (ids[0] == 0) throw IllegalStateException("glGenVertexArrays failed")
        return ids[0]
    }

    private fun genBuffer(): Int {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        if (ids[0] == 0) throw IllegalStateException("glGenBuffers failed")
        return ids[0]
    }

    private fun deleteVao(id: Int) {
        if (id != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(id), 0)
    }

    private fun deleteBuffer(id: Int) {
        if (id != 0) GLES30.glDeleteBuffers(1, intArrayOf(id), 0)
    }

    private fun deleteProgram(id: Int) {
        if (id != 0) GLES30.glDeleteProgram(id)
    }

    private fun checkGlError(stage: String) {
        var err = GLES30.glGetError()
        if (err == GLES30.GL_NO_ERROR) return
        val codes = StringBuilder()
        while (err != GLES30.GL_NO_ERROR) {
            if (codes.isNotEmpty()) codes.append(", ")
            codes.append("0x").append(Integer.toHexString(err))
            err = GLES30.glGetError()
        }
        throw IllegalStateException("GL error after $stage: $codes")
    }
}
