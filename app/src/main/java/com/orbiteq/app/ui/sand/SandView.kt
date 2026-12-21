package com.orbiteq.app.ui.sand

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.TextureView
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal class SandView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    @Volatile
    var onPrepare: ((SandFrame, fresh: Boolean) -> Boolean)? = null

    @Volatile
    var pixelScale = 1f

    @Volatile
    var pace = SandPace()

    @Volatile
    var onFailed: ((Throwable) -> Unit)? = null

    @Volatile
    var onReady: (() -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val motionLock = Any()
    private val framePending = AtomicBoolean(false)
    private val failedReported = AtomicBoolean(false)
    private val readyReported = AtomicBoolean(false)

    @Volatile
    private var released = false

    @Volatile
    private var failed = false

    @Volatile
    private var surfaceActive = false

    @Volatile
    private var bufferWidth = 1

    @Volatile
    private var bufferHeight = 1
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var currentSurfaceTexture: SurfaceTexture? = null
    private var currentSession: RenderSession? = null
    private var renderThread: HandlerThread? = null
    private var renderHandler: Handler? = null

    /** Thread of the session that failed. */
    @Volatile
    private var failedOn: Handler? = null

    val hasSurface: Boolean
        get() = surfaceActive && !released && !failed

    init {
        isOpaque = true
        surfaceTextureListener = this
    }

    fun requestFrame() {
        val handler: Handler
        val session: RenderSession
        synchronized(lock) {
            if (released || failed || !surfaceActive) return
            handler = renderHandler ?: return
            session = currentSession ?: return
        }
        if (!framePending.compareAndSet(false, true)) return
        val posted = handler.post {
            framePending.set(false)
            session.drawFrame()
        }
        if (!posted) {
            framePending.set(false)
        }
    }

    fun release() {
        val handler: Handler?
        val thread: HandlerThread?
        val session: RenderSession?
        val st: SurfaceTexture?
        synchronized(lock) {
            if (released) return
            released = true
            surfaceActive = false
            framePending.set(false)
            handler = renderHandler
            thread = renderThread
            session = currentSession
            st = currentSurfaceTexture
            renderHandler = null
            renderThread = null
            currentSession = null
            currentSurfaceTexture = null
            session?.markStopped()
        }
        onPrepare = null
        onReady = null
        onFailed = null
        if (handler != null && thread != null) {
            handler.removeCallbacksAndMessages(null)
            val posted = handler.post {
                session?.destroy(st)
                thread.quitSafely()
            }
            if (!posted) {
                st?.release()
                thread.quitSafely()
            }
        } else {
            st?.release()
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        applyBufferSize(surface, width, height)
        synchronized(lock) {
            if (released || failed) return
            val oldHandler = renderHandler
            val oldThread = renderThread
            val oldSession = currentSession
            val oldSt = currentSurfaceTexture
            oldSession?.markStopped()
            if (oldHandler != null && oldThread != null) {
                oldHandler.removeCallbacksAndMessages(null)
                val posted = oldHandler.post {
                    oldSession?.destroy(oldSt)
                    oldThread.quitSafely()
                }
                if (!posted) {
                    oldSt?.release()
                    oldThread.quitSafely()
                }
            }

            val thread = HandlerThread("SandRender")
            thread.start()
            val handler = Handler(thread.looper)
            val session = RenderSession(surface, thread)

            surfaceWidth = width
            surfaceHeight = height
            currentSurfaceTexture = surface
            currentSession = session
            renderThread = thread
            renderHandler = handler
            surfaceActive = true
            framePending.set(false)

            handler.post {
                session.initAndFirstFrame()
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        // TextureView resets the buffer size back to view size here.
        applyBufferSize(surface, width, height)
        synchronized(lock) {
            if (currentSurfaceTexture === surface) {
                surfaceWidth = width
                surfaceHeight = height
            }
        }
        requestFrame()
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val handler: Handler?
        val thread: HandlerThread?
        val session: RenderSession?
        val matched: Boolean
        synchronized(lock) {
            matched = currentSurfaceTexture === surface
            if (matched) {
                surfaceActive = false
                framePending.set(false)
                handler = renderHandler
                thread = renderThread
                session = currentSession
                renderHandler = null
                renderThread = null
                currentSession = null
                currentSurfaceTexture = null
                session?.markStopped()
            } else {
                handler = null
                thread = null
                session = null
            }
        }
        if (matched && handler != null && thread != null) {
            handler.removeCallbacksAndMessages(null)
            val posted = handler.post {
                session?.destroy(surface)
                thread.quitSafely()
            }
            if (!posted) {
                surface.release()
                thread.quitSafely()
            }
        } else if (!matched && failed) {
            // The failed session may still be taking its EGL surface apart; after that its thread takes no more work.
            if (failedOn?.post { surface.release() } != true) surface.release()
        }
        return false
    }

    private fun applyBufferSize(surface: SurfaceTexture, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val scale = pixelScale.let { if (it.isFinite() && it > 0f) it else 1f }
        bufferWidth = (width * scale).roundToInt().coerceAtLeast(1)
        bufferHeight = (height * scale).roundToInt().coerceAtLeast(1)
        surface.setDefaultBufferSize(bufferWidth, bufferHeight)
    }

    private fun reportFailure(error: Throwable, failingSession: RenderSession) {
        val handler: Handler?
        val thread: HandlerThread?
        synchronized(lock) {
            failed = true
            surfaceActive = false
            framePending.set(false)
            if (currentSession === failingSession) {
                handler = renderHandler
                thread = renderThread
                renderHandler = null
                renderThread = null
                currentSession = null
                currentSurfaceTexture = null
            } else {
                handler = null
                thread = null
            }
            failedOn = handler ?: Handler(failingSession.thread.looper)
        }
        failingSession.markStopped()
        handler?.removeCallbacksAndMessages(null)
        failingSession.destroy(null)
        (thread ?: failingSession.thread).quitSafely()

        if (failedReported.compareAndSet(false, true)) {
            mainHandler.post {
                if (!released) {
                    onFailed?.invoke(error)
                }
            }
        }
    }

    private fun reportReady() {
        if (readyReported.compareAndSet(false, true)) {
            mainHandler.post {
                if (!released && !failed) {
                    onReady?.invoke()
                }
            }
        }
    }

    private class EglLostException(val errorCode: Int, stage: String) :
        IllegalStateException("$stage failed with EGL error 0x${Integer.toHexString(errorCode)}")

    private inner class RenderSession(
        private val surfaceTexture: SurfaceTexture,
        val thread: HandlerThread,
    ) {
        @Volatile
        private var stopped = false
        private var destroyed = false
        private var recreateAttempted = false
        private var fresh = true

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var renderer: SandRenderer? = null

        private val frame = SandFrame()
        private val queryBuf = IntArray(1)

        fun markStopped() {
            stopped = true
        }

        fun initAndFirstFrame() {
            if (stopped || released || failed) return
            try {
                initEglAndRenderer()
            } catch (e: EglLostException) {
                handleEglLossOrFail(e.errorCode, "initEglAndRenderer", redraw = false)
                if (stopped || released || failed) return
            } catch (t: Throwable) {
                reportFailure(t, this)
                return
            }
            drawFrame()
        }

        fun drawFrame() {
            if (stopped || released || failed || eglSurface === EGL14.EGL_NO_SURFACE) return
            val activeRenderer = renderer ?: return
            val activePace = pace

            try {
                val prepare = onPrepare ?: return
                val startNanos = System.nanoTime()
                val hasUpdate = synchronized(motionLock) {
                    if (stopped || released || failed) return
                    prepare(frame, fresh)
                }
                if (!hasUpdate || stopped || released || failed) return

                val (w, h) = resolveSurfaceSize()
                if (w <= 0 || h <= 0) return
                // Back from the background TextureView has quietly gone back to full size.
                if (w != bufferWidth || h != bufferHeight) surfaceTexture.setDefaultBufferSize(bufferWidth, bufferHeight)

                activeRenderer.draw(frame, w, h, activePace.grains)

                if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                    val err = EGL14.eglGetError()
                    handleEglLossOrFail(err, "eglSwapBuffers")
                    return
                }
                // A settled picture is hundreds of steps at once and says nothing about the pace.
                if (frame.settle == 0) activePace.busy(System.nanoTime() - startNanos)
                fresh = false
                reportReady()
            } catch (t: Throwable) {
                if (!stopped && !released && !failed) {
                    reportFailure(t, this)
                }
            }
        }

        fun destroy(textureToRelease: SurfaceTexture?) {
            if (destroyed) {
                textureToRelease?.release()
                return
            }
            destroyed = true
            stopped = true
            destroyEglAndRenderer()
            textureToRelease?.release()
        }

        private fun handleEglLossOrFail(errorCode: Int, stage: String, redraw: Boolean = true) {
            val isLost = isLostEglError(errorCode)
            val msg = "$stage failed with EGL error 0x${Integer.toHexString(errorCode)}"
            if (!isLost || recreateAttempted || stopped || released || failed) {
                reportFailure(IllegalStateException(msg), this)
                return
            }
            recreateAttempted = true
            try {
                destroyEglAndRenderer()
                if (stopped || released || failed) return
                initEglAndRenderer()
                if (!redraw) return
                val prepare = onPrepare ?: return
                val hasUpdate = synchronized(motionLock) {
                    if (stopped || released || failed) return
                    prepare(frame, fresh)
                }
                if (!hasUpdate || stopped || released || failed) return
                val (w, h) = resolveSurfaceSize()
                if (w > 0 && h > 0) {
                    renderer?.draw(frame, w, h, pace.grains)
                    if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                        val retryErr = EGL14.eglGetError()
                        val errMsg = "eglSwapBuffers failed after recreate: 0x${Integer.toHexString(retryErr)}"
                        reportFailure(IllegalStateException(errMsg), this)
                        return
                    }
                    fresh = false
                    reportReady()
                }
            } catch (t: Throwable) {
                reportFailure(t, this)
            }
        }

        private fun isLostEglError(errorCode: Int): Boolean =
            errorCode == EGL14.EGL_BAD_SURFACE ||
                errorCode == EGL14.EGL_BAD_NATIVE_WINDOW ||
                errorCode == EGL14.EGL_CONTEXT_LOST

        private fun resolveSurfaceSize(): Pair<Int, Int> {
            val wOk = EGL14.eglQuerySurface(eglDisplay, eglSurface, EGL14.EGL_WIDTH, queryBuf, 0)
            val qw = if (wOk) queryBuf[0] else 0
            val hOk = EGL14.eglQuerySurface(eglDisplay, eglSurface, EGL14.EGL_HEIGHT, queryBuf, 0)
            val qh = if (hOk) queryBuf[0] else 0
            if (qw > 0 && qh > 0) return qw to qh
            synchronized(lock) {
                return surfaceWidth to surfaceHeight
            }
        }

        private fun initEglAndRenderer() {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display === EGL14.EGL_NO_DISPLAY) {
                throw IllegalStateException("eglGetDisplay failed")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                throw IllegalStateException("eglInitialize failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
            eglDisplay = display

            val config = chooseConfig(display)
            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE,
            )
            val ctx = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (ctx === EGL14.EGL_NO_CONTEXT) {
                throw IllegalStateException("eglCreateContext failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
            eglContext = ctx

            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            val surface = EGL14.eglCreateWindowSurface(display, config, surfaceTexture, surfAttribs, 0)
            if (surface === EGL14.EGL_NO_SURFACE) {
                val err = EGL14.eglGetError()
                if (isLostEglError(err)) throw EglLostException(err, "eglCreateWindowSurface")
                throw IllegalStateException("eglCreateWindowSurface failed: 0x${Integer.toHexString(err)}")
            }
            eglSurface = surface

            if (!EGL14.eglMakeCurrent(display, surface, surface, ctx)) {
                val err = EGL14.eglGetError()
                if (isLostEglError(err)) throw EglLostException(err, "eglMakeCurrent")
                throw IllegalStateException("eglMakeCurrent failed: 0x${Integer.toHexString(err)}")
            }

            val appContext = context.applicationContext
            val assets = SandAssets.load(appContext)
            val r = SandRenderer(
                source = { path -> appContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() } },
                assets = assets,
            )
            r.create()
            renderer = r
            fresh = true
            pace.restart()
        }

        private fun destroyEglAndRenderer() {
            val d = eglDisplay
            if (d !== EGL14.EGL_NO_DISPLAY) {
                try {
                    if (eglContext !== EGL14.EGL_NO_CONTEXT && eglSurface !== EGL14.EGL_NO_SURFACE) {
                        EGL14.eglMakeCurrent(d, eglSurface, eglSurface, eglContext)
                    }
                    renderer?.release()
                } catch (_: Throwable) {
                    // Best-effort cleanup on teardown.
                }
                renderer = null
                EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(d, eglSurface)
                    eglSurface = EGL14.EGL_NO_SURFACE
                }
                if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(d, eglContext)
                    eglContext = EGL14.EGL_NO_CONTEXT
                }
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(d)
                eglDisplay = EGL14.EGL_NO_DISPLAY
            } else {
                renderer = null
            }
        }

        private fun chooseConfig(display: EGLDisplay): EGLConfig {
            val attempts = listOf(
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_SAMPLE_BUFFERS, 1,
                    EGL14.EGL_SAMPLES, 4,
                    EGL14.EGL_NONE,
                ),
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_NONE,
                ),
            )
            val configs = arrayOfNulls<EGLConfig>(16)
            val numConfig = IntArray(1)
            val valBuf = IntArray(1)
            for (attribs in attempts) {
                if (EGL14.eglChooseConfig(display, attribs, 0, configs, 0, configs.size, numConfig, 0) &&
                    numConfig[0] > 0
                ) {
                    var fallback: EGLConfig? = null
                    for (i in 0 until numConfig[0]) {
                        val cfg = configs[i] ?: continue
                        if (fallback == null) fallback = cfg
                        val r = configAttr(display, cfg, EGL14.EGL_RED_SIZE, valBuf)
                        val g = configAttr(display, cfg, EGL14.EGL_GREEN_SIZE, valBuf)
                        val b = configAttr(display, cfg, EGL14.EGL_BLUE_SIZE, valBuf)
                        val a = configAttr(display, cfg, EGL14.EGL_ALPHA_SIZE, valBuf)
                        val d = configAttr(display, cfg, EGL14.EGL_DEPTH_SIZE, valBuf)
                        if (r == 8 && g == 8 && b == 8 && a == 8 && d >= 16) {
                            return cfg
                        }
                    }
                    if (fallback != null) return fallback
                }
            }
            throw IllegalStateException("No matching EGL ES3 config (RGBA8, depth>=16)")
        }

        private fun configAttr(display: EGLDisplay, config: EGLConfig, attr: Int, out: IntArray): Int {
            out[0] = 0
            return if (EGL14.eglGetConfigAttrib(display, config, attr, out, 0)) out[0] else -1
        }
    }
}
