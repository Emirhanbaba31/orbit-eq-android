package com.orbiteq.app.ui.sand

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class SandRenderer(
    private val source: (String) -> String,
    private val assets: SandAssets,
) {
    private var created = false
    private var firstDrawChecked = false
    private var pingPong = 0
    private var simFrame = 1

    private var simProgram = 0
    private var grainProgram = 0
    private var plateProgram = 0

    private var staticVbo = 0
    private val dynamicVbo = IntArray(2)
    private var plateVbo = 0
    private var plateEbo = 0
    private var plateIndexCount = 0

    private val simVao = IntArray(2)
    private val renderVao = IntArray(2)
    private var plateVao = 0
    private var tfId = 0

    // Simulation uniforms
    private var simLocDt = -1
    private var simLocE = -1
    private var simLocBeat = -1
    private var simLocHype = -1
    private var simLocSince = -1
    private var simLocJolt = -1
    private var simLocTm = -1
    private var simLocM0 = -1
    private var simLocM1 = -1
    private var simLocFrame = -1
    private var simLocB = -1
    private var simLocTl = -1
    private var simLocDk = -1
    private var simLocSpin = -1
    private var simLocEq = -1
    private var simLocLv = -1
    private var simLocFing = -1
    private var simLocHr = -1
    private var simLocFace = -1
    private var simLocM = -1
    private var simLocSg = -1

    // Grain uniforms
    private var grainLocVp = -1
    private var grainLocEye = -1
    private var grainLocPal = -1
    private var grainLocWild = -1
    private var grainLocHeat = -1
    private var grainLocReach = -1
    private var grainLocL = -1
    private var grainLocPx = -1
    private var grainLocSh = -1
    private var grainLocOn = -1
    private var grainLocExp = -1

    // Plate uniforms
    private var plateLocVp = -1
    private var plateLocY = -1
    private var plateLocE = -1
    private var plateLocPh = -1
    private var plateLocM = -1
    private var plateLocSg = -1
    private var plateLocEye = -1
    private var plateLocL = -1
    private var plateLocAl = -1

    private val plateSlices = floatArrayOf(-0.05f, -0.04f, -0.03f, -0.02f, -0.01f, 0f)
    private val tmpId = IntArray(1)

    fun create() {
        if (created) return
        try {
            simProgram = buildProgram(
                name = "sand-sim",
                vertPath = "sand/sim.vert",
                fragPath = "sand/sim.frag",
                varyings = arrayOf("oP", "oV", "oN"),
            )
            grainProgram = buildProgram(
                name = "sand-grain",
                vertPath = "sand/grain.vert",
                fragPath = "sand/grain.frag",
                varyings = null,
            )
            plateProgram = buildProgram(
                name = "sand-plate",
                vertPath = "sand/plate.vert",
                fragPath = "sand/plate.frag",
                varyings = null,
            )

            cacheUniformLocations()
            createGrainBuffers()
            createPlateBuffers()

            GLES30.glGenTransformFeedbacks(1, tmpId, 0)
            tfId = tmpId[0]
            if (tfId == 0) throw IllegalStateException("glGenTransformFeedbacks failed")

            pingPong = 0
            simFrame = 1
            firstDrawChecked = false

            GLES30.glBindVertexArray(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
            GLES30.glBindTransformFeedback(GLES30.GL_TRANSFORM_FEEDBACK, 0)

            checkGlError("create")
            created = true
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun draw(frame: SandFrame, width: Int, height: Int, grains: Int) {
        if (!created || width <= 0 || height <= 0) return
        val count = grains.coerceIn(1, SandFrame.GRAINS)

        // 1. Simulation pass(es) with transform feedback.
        GLES30.glUseProgram(simProgram)
        GLES30.glUniform1f(simLocE, frame.energy)
        GLES30.glUniform1f(simLocBeat, frame.beat)
        GLES30.glUniform1f(simLocHype, frame.hype)
        GLES30.glUniform1f(simLocSince, frame.since)
        GLES30.glUniform1f(simLocJolt, frame.jolt)
        GLES30.glUniform1f(simLocTm, frame.time % 1000f)
        GLES30.glUniform1i(simLocM0, frame.from)
        GLES30.glUniform1i(simLocM1, frame.to)
        GLES30.glUniform3fv(simLocM, 4, frame.waves, 0)
        GLES30.glUniform2fv(simLocSg, 1, frame.signs, 0)
        GLES30.glUniform4fv(simLocB, 66, frame.bones, 0)
        GLES30.glUniform3fv(simLocTl, 108, frame.tails, 0)
        GLES30.glUniform3fv(simLocDk, 6, frame.records, 0)
        GLES30.glUniform2fv(simLocSpin, 1, frame.spin, 0)
        GLES30.glUniform4fv(simLocEq, 9, frame.surface, 0)
        GLES30.glUniform4fv(simLocLv, 3, frame.levels, 0)
        GLES30.glUniform3fv(simLocFing, 1, frame.finger, 0)
        GLES30.glUniform3fv(simLocFace, 1, frame.face, 0)
        GLES30.glUniformMatrix3fv(simLocHr, 1, false, frame.turn, 0)

        val extra = frame.settle.coerceAtLeast(0)
        GLES30.glBindTransformFeedback(GLES30.GL_TRANSFORM_FEEDBACK, tfId)
        GLES30.glEnable(GLES30.GL_RASTERIZER_DISCARD)
        if (extra > 0) {
            GLES30.glUniform1f(simLocDt, 1f / 60f)
            for (step in 1..extra) {
                runSimPass(count)
                // One long job could look like a hang to the driver of a slow phone.
                if (step % STEPS_AT_ONCE == 0) GLES30.glFlush()
            }
        }
        GLES30.glUniform1f(simLocDt, frame.dt)
        runSimPass(count)
        GLES30.glDisable(GLES30.GL_RASTERIZER_DISCARD)
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, 0)
        GLES30.glBindTransformFeedback(GLES30.GL_TRANSFORM_FEEDBACK, 0)

        // 2. Clear opaque frame.
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_BLEND)

        // 3. Layered metal plate pass.
        val pa = frame.plate
        if (pa > 0.02f) {
            GLES30.glDepthMask(pa > 0.93f)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glUseProgram(plateProgram)
            GLES30.glUniformMatrix4fv(plateLocVp, 1, false, frame.viewProjection, 0)
            GLES30.glUniform3fv(plateLocEye, 1, frame.eye, 0)
            GLES30.glUniform3fv(plateLocL, 1, frame.light, 0)
            GLES30.glUniform1f(plateLocE, frame.plateEnergy)
            GLES30.glUniform1f(plateLocPh, frame.platePhase)
            GLES30.glUniform1f(plateLocAl, pa * pa)
            GLES30.glUniform3fv(plateLocM, 4, frame.waves, 0)
            GLES30.glUniform2fv(plateLocSg, 1, frame.signs, 0)
            GLES30.glBindVertexArray(plateVao)
            for (i in plateSlices.indices) {
                GLES30.glUniform1f(plateLocY, plateSlices[i])
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, plateIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)
            }
        }

        // 4. Grain uniforms.
        GLES30.glDepthMask(true)
        GLES30.glUseProgram(grainProgram)
        GLES30.glUniformMatrix4fv(grainLocVp, 1, false, frame.viewProjection, 0)
        GLES30.glUniform3fv(grainLocEye, 1, frame.eye, 0)
        GLES30.glUniform3fv(grainLocL, 1, frame.light, 0)
        GLES30.glUniform3fv(grainLocPal, 9, frame.palette, 0)
        GLES30.glUniform3fv(grainLocWild, 9, frame.wild, 0)
        GLES30.glUniform1f(grainLocHeat, frame.heat)
        GLES30.glUniform1f(grainLocReach, frame.reach)
        GLES30.glUniform1f(grainLocPx, frame.grain * height)
        GLES30.glUniform1f(grainLocOn, frame.power)
        GLES30.glUniform1f(grainLocExp, frame.exposure)
        GLES30.glBindVertexArray(renderVao[pingPong])

        // 5. Shadow pass keeps destination alpha opaque.
        if (pa > 0.93f) {
            GLES30.glUniform1f(grainLocSh, 1f)
            GLES30.glBlendFuncSeparate(
                GLES30.GL_ZERO,
                GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ZERO,
                GLES30.GL_ONE,
            )
            GLES30.glDepthMask(false)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
            GLES30.glDepthMask(true)
        }

        // 6. Opaque grains pass.
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUniform1f(grainLocSh, 0f)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)

        GLES30.glBindVertexArray(0)
        GLES30.glUseProgram(0)

        if (!firstDrawChecked) {
            firstDrawChecked = true
            checkGlError("first draw")
        }
    }

    fun release() {
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, 0)
        GLES30.glBindTransformFeedback(GLES30.GL_TRANSFORM_FEEDBACK, 0)
        GLES30.glUseProgram(0)

        deleteVao(simVao[0])
        deleteVao(simVao[1])
        simVao[0] = 0
        simVao[1] = 0

        deleteVao(renderVao[0])
        deleteVao(renderVao[1])
        renderVao[0] = 0
        renderVao[1] = 0

        deleteVao(plateVao)
        plateVao = 0

        deleteBuffer(staticVbo)
        staticVbo = 0
        deleteBuffer(dynamicVbo[0])
        deleteBuffer(dynamicVbo[1])
        dynamicVbo[0] = 0
        dynamicVbo[1] = 0
        deleteBuffer(plateVbo)
        plateVbo = 0
        deleteBuffer(plateEbo)
        plateEbo = 0

        if (tfId != 0) {
            tmpId[0] = tfId
            GLES30.glDeleteTransformFeedbacks(1, tmpId, 0)
            tfId = 0
        }

        deleteProgram(simProgram)
        simProgram = 0
        deleteProgram(grainProgram)
        grainProgram = 0
        deleteProgram(plateProgram)
        plateProgram = 0

        created = false
        firstDrawChecked = false
        pingPong = 0
        simFrame = 1
    }

    private fun runSimPass(count: Int) {
        val current = pingPong
        val next = 1 - current
        GLES30.glBindVertexArray(simVao[current])
        // Never leave the transform feedback output buffer bound to GL_ARRAY_BUFFER.
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glUniform1i(simLocFrame, simFrame++)
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, dynamicVbo[next])
        GLES30.glBeginTransformFeedback(GLES30.GL_POINTS)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
        GLES30.glEndTransformFeedback()
        pingPong = next
    }

    private fun createGrainBuffers() {
        val count = SandFrame.GRAINS
        val staticBuf = SandGrains.build(assets, count)
        val startBuf = SandGrains.start(staticBuf, count)

        staticVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, staticVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, staticBuf.remaining(), staticBuf, GLES30.GL_STATIC_DRAW)

        val dyBytes = count * SandGrains.DYNAMIC_STRIDE
        for (i in 0..1) {
            startBuf.position(0)
            startBuf.limit(dyBytes)
            val vbo = genBuffer()
            dynamicVbo[i] = vbo
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, dyBytes, startBuf, GLES30.GL_DYNAMIC_COPY)
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        val sStride = SandGrains.STRIDE
        val dStride = SandGrains.DYNAMIC_STRIDE

        for (i in 0..1) {
            val vao = genVertexArray()
            simVao[i] = vao
            GLES30.glBindVertexArray(vao)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynamicVbo[i])
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, dStride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, dStride, 16)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, staticVbo)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, sStride, 0)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 4, GLES30.GL_HALF_FLOAT, false, sStride, 16)
            GLES30.glEnableVertexAttribArray(4)
            GLES30.glVertexAttribPointer(4, 4, GLES30.GL_BYTE, true, sStride, 24)
            GLES30.glEnableVertexAttribArray(5)
            GLES30.glVertexAttribIPointer(5, 4, GLES30.GL_UNSIGNED_BYTE, sStride, 28)
            GLES30.glEnableVertexAttribArray(6)
            GLES30.glVertexAttribPointer(6, 4, GLES30.GL_UNSIGNED_BYTE, true, sStride, 32)
            GLES30.glEnableVertexAttribArray(7)
            GLES30.glVertexAttribPointer(7, 4, GLES30.GL_HALF_FLOAT, false, sStride, 36)
            GLES30.glEnableVertexAttribArray(8)
            GLES30.glVertexAttribPointer(8, 4, GLES30.GL_BYTE, true, sStride, 44)
            GLES30.glEnableVertexAttribArray(9)
            GLES30.glVertexAttribPointer(9, 4, GLES30.GL_HALF_FLOAT, false, sStride, 48)
            GLES30.glEnableVertexAttribArray(10)
            GLES30.glVertexAttribPointer(10, 4, GLES30.GL_BYTE, true, sStride, 56)
        }

        for (i in 0..1) {
            val vao = genVertexArray()
            renderVao[i] = vao
            GLES30.glBindVertexArray(vao)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dynamicVbo[i])
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, dStride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, dStride, 16)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, dStride, 32)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, staticVbo)
            GLES30.glEnableVertexAttribArray(3)
            GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, sStride, 0)
        }

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun createPlateBuffers() {
        val grid = PLATE_GRID
        val vertCount = (grid + 1) * (grid + 1)
        val idxCount = grid * grid * 6
        plateIndexCount = idxCount

        val verts = ByteBuffer.allocateDirect(vertCount * 2 * 4).order(ByteOrder.nativeOrder())
        for (y in 0..grid) {
            val py = (y.toFloat() / grid * 2f - 1f) * 1.02f
            for (x in 0..grid) {
                val px = (x.toFloat() / grid * 2f - 1f) * 1.02f
                verts.putFloat(px)
                verts.putFloat(py)
            }
        }
        verts.flip()

        val indices = ByteBuffer.allocateDirect(idxCount * 2).order(ByteOrder.nativeOrder())
        for (y in 0 until grid) {
            for (x in 0 until grid) {
                val a = y * (grid + 1) + x
                val b = a + 1
                val c = a + grid + 1
                val d = c + 1
                indices.putShort(a.toShort())
                indices.putShort(b.toShort())
                indices.putShort(c.toShort())
                indices.putShort(b.toShort())
                indices.putShort(d.toShort())
                indices.putShort(c.toShort())
            }
        }
        indices.flip()

        plateVao = genVertexArray()
        GLES30.glBindVertexArray(plateVao)

        plateVbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, plateVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.remaining(), verts, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

        plateEbo = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, plateEbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.remaining(), indices, GLES30.GL_STATIC_DRAW)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun cacheUniformLocations() {
        simLocDt = uniformLoc(simProgram, "dt")
        simLocE = uniformLoc(simProgram, "E")
        simLocBeat = uniformLoc(simProgram, "beat")
        simLocHype = uniformLoc(simProgram, "hype")
        simLocSince = uniformLoc(simProgram, "since")
        simLocJolt = uniformLoc(simProgram, "jolt")
        simLocTm = uniformLoc(simProgram, "tm")
        simLocM0 = uniformLoc(simProgram, "m0")
        simLocM1 = uniformLoc(simProgram, "m1")
        simLocFrame = uniformLoc(simProgram, "frame")
        simLocB = uniformLoc(simProgram, "B", "B[0]")
        simLocTl = uniformLoc(simProgram, "TL", "TL[0]")
        simLocDk = uniformLoc(simProgram, "DK", "DK[0]")
        simLocSpin = uniformLoc(simProgram, "spin")
        simLocEq = uniformLoc(simProgram, "eq", "eq[0]")
        simLocLv = uniformLoc(simProgram, "lv", "lv[0]")
        simLocFing = uniformLoc(simProgram, "fing")
        simLocHr = uniformLoc(simProgram, "HR")
        simLocFace = uniformLoc(simProgram, "face")
        simLocM = uniformLoc(simProgram, "M", "M[0]")
        simLocSg = uniformLoc(simProgram, "sg")

        grainLocVp = uniformLoc(grainProgram, "VP")
        grainLocEye = uniformLoc(grainProgram, "eye")
        grainLocPal = uniformLoc(grainProgram, "pal", "pal[0]")
        grainLocWild = uniformLoc(grainProgram, "wild", "wild[0]")
        grainLocHeat = uniformLoc(grainProgram, "heat")
        grainLocReach = uniformLoc(grainProgram, "reach")
        grainLocL = uniformLoc(grainProgram, "L")
        grainLocPx = uniformLoc(grainProgram, "px")
        grainLocSh = uniformLoc(grainProgram, "sh")
        grainLocOn = uniformLoc(grainProgram, "on")
        grainLocExp = uniformLoc(grainProgram, "exp_")

        plateLocVp = uniformLoc(plateProgram, "VP")
        plateLocY = uniformLoc(plateProgram, "y")
        plateLocE = uniformLoc(plateProgram, "E")
        plateLocPh = uniformLoc(plateProgram, "ph")
        plateLocM = uniformLoc(plateProgram, "M", "M[0]")
        plateLocSg = uniformLoc(plateProgram, "sg")
        plateLocEye = uniformLoc(plateProgram, "eye")
        plateLocL = uniformLoc(plateProgram, "L")
        plateLocAl = uniformLoc(plateProgram, "al")
    }

    private fun buildProgram(
        name: String,
        vertPath: String,
        fragPath: String,
        varyings: Array<String>?,
    ): Int {
        val vert = compileShader(GLES30.GL_VERTEX_SHADER, vertPath, source(vertPath))
        val frag = try {
            compileShader(GLES30.GL_FRAGMENT_SHADER, fragPath, source(fragPath))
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
        if (varyings != null) {
            GLES30.glTransformFeedbackVaryings(program, varyings, GLES30.GL_INTERLEAVED_ATTRIBS)
        }
        GLES30.glLinkProgram(program)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, tmpId, 0)
        GLES30.glDetachShader(program, vert)
        GLES30.glDetachShader(program, frag)
        GLES30.glDeleteShader(vert)
        GLES30.glDeleteShader(frag)
        if (tmpId[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw IllegalStateException("Program link failed ($name): $log")
        }
        return program
    }

    private fun compileShader(type: Int, path: String, text: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) {
            throw IllegalStateException("glCreateShader failed for $path")
        }
        GLES30.glShaderSource(shader, text)
        GLES30.glCompileShader(shader)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, tmpId, 0)
        if (tmpId[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw IllegalStateException("Shader compile failed ($path): $log")
        }
        return shader
    }

    private fun uniformLoc(program: Int, name: String, fallback: String? = null): Int {
        val loc = GLES30.glGetUniformLocation(program, name)
        if (loc >= 0 || fallback == null) return loc
        return GLES30.glGetUniformLocation(program, fallback)
    }

    private fun genVertexArray(): Int {
        GLES30.glGenVertexArrays(1, tmpId, 0)
        if (tmpId[0] == 0) throw IllegalStateException("glGenVertexArrays failed")
        return tmpId[0]
    }

    private fun genBuffer(): Int {
        GLES30.glGenBuffers(1, tmpId, 0)
        if (tmpId[0] == 0) throw IllegalStateException("glGenBuffers failed")
        return tmpId[0]
    }

    private fun deleteVao(id: Int) {
        if (id != 0) {
            tmpId[0] = id
            GLES30.glDeleteVertexArrays(1, tmpId, 0)
        }
    }

    private fun deleteBuffer(id: Int) {
        if (id != 0) {
            tmpId[0] = id
            GLES30.glDeleteBuffers(1, tmpId, 0)
        }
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

    private companion object {
        const val PLATE_GRID = 64
        const val STEPS_AT_ONCE = 16
    }
}
